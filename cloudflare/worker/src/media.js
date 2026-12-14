import { authenticateSupabaseUser } from "./auth.js";
import { getD1 } from "./d1.js";
import { Errors, jsonResponse } from "./errors.js";
import { parseJsonObject, isValidIdentifier } from "./validation.js";

const MAX_FILE_BYTES = 25 * 1024 * 1024;
const URL_EXPIRY_SECONDS = 300;
const RETENTION_DAYS = 30;

const ALLOWED_MIME_PREFIXES = [
  "image/",
  "video/",
  "audio/",
];

const ALLOWED_MIME_TYPES = new Set([
  "application/pdf",
  "text/plain",
  "application/zip",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation",
]);

function getB2Config(env) {
  const values = [
    env.B2_KEY_ID,
    env.B2_APPLICATION_KEY,
    env.B2_BUCKET_NAME,
    env.B2_ENDPOINT,
  ];

  if (values.some((v) => typeof v !== "string" || !v.trim())) {
    return null;
  }

  let endpoint;

  try {
    endpoint = new URL(env.B2_ENDPOINT);
  } catch {
    return null;
  }

  if (
    endpoint.protocol !== "https:" ||
    endpoint.username ||
    endpoint.password ||
    endpoint.pathname !== "/" ||
    endpoint.search ||
    endpoint.hash ||
    !endpoint.hostname.startsWith("s3.") ||
    !endpoint.hostname.endsWith(".backblazeb2.com")
  ) {
    return null;
  }

  const region = endpoint.hostname.slice(
    3,
    -".backblazeb2.com".length
  );

  if (!/^[a-z0-9-]+$/.test(region)) {
    return null;
  }

  return {
    endpoint,
    region,
    keyId: env.B2_KEY_ID,
    applicationKey: env.B2_APPLICATION_KEY,
    bucket: env.B2_BUCKET_NAME,
  };
}

function encodeRFC3986(value) {
  return encodeURIComponent(value).replace(
    /[!'()*]/g,
    (char) =>
      "%" +
      char.charCodeAt(0).toString(16).toUpperCase()
  );
}

function toHex(bytes) {
  return Array.from(
    new Uint8Array(bytes),
    (byte) => byte.toString(16).padStart(2, "0")
  ).join("");
}

async function sha256(value) {
  return toHex(
    await crypto.subtle.digest(
      "SHA-256",
      new TextEncoder().encode(value)
    )
  );
}

async function hmac(key, value) {
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    key,
    {
      name: "HMAC",
      hash: "SHA-256",
    },
    false,
    ["sign"]
  );

  return new Uint8Array(
    await crypto.subtle.sign(
      "HMAC",
      cryptoKey,
      new TextEncoder().encode(value)
    )
  );
}

async function getSigningKey(secret, date, region) {
  const dateKey = await hmac(
    new TextEncoder().encode("AWS4" + secret),
    date
  );

  const regionKey = await hmac(dateKey, region);
  const serviceKey = await hmac(regionKey, "s3");

  return hmac(serviceKey, "aws4_request");
}

function getAmzDate(date) {
  return date.toISOString()
    .replace(/[:-]|\.{1}\d{3}/g, "");
}

function canonicalObjectPath(bucket, objectKey) {
  return (
    "/" +
    encodeRFC3986(bucket) +
    "/" +
    objectKey.split("/").map(encodeRFC3986).join("/")
  );
}

function canonicalQuery(params) {
  return [...params.entries()]
    .map(([key, value]) => [
      encodeRFC3986(key),
      encodeRFC3986(value),
    ])
    .sort((a, b) =>
      a[0].localeCompare(b[0]) ||
      a[1].localeCompare(b[1])
    )
    .map(([key, value]) => key + "=" + value)
    .join("&");
}

async function createPresignedUrl(
  cfg,
  method,
  objectKey
) {
  const now = new Date();
  const amzDate = getAmzDate(now);
  const date = amzDate.slice(0, 8);

  const scope =
    date + "/" + cfg.region + "/s3/aws4_request";

  const uri = canonicalObjectPath(
    cfg.bucket,
    objectKey
  );

  const params = new URLSearchParams();

  params.set("X-Amz-Algorithm", "AWS4-HMAC-SHA256");
  params.set(
    "X-Amz-Credential",
    cfg.keyId + "/" + scope
  );
  params.set("X-Amz-Date", amzDate);
  params.set(
    "X-Amz-Expires",
    String(URL_EXPIRY_SECONDS)
  );
  params.set("X-Amz-SignedHeaders", "host");

  const query = canonicalQuery(params);

  const canonicalRequest = [
    method,
    uri,
    query,
    "host:" + cfg.endpoint.host,
    "",
    "host",
    "UNSIGNED-PAYLOAD",
  ].join("\n");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    scope,
    await sha256(canonicalRequest),
  ].join("\n");

  const key = await getSigningKey(
    cfg.applicationKey,
    date,
    cfg.region
  );

  const signature = toHex(
    await hmac(key, stringToSign)
  );

  return (
    cfg.endpoint.origin +
    uri +
    "?" +
    query +
    "&X-Amz-Signature=" +
    signature
  );
}

function isAllowedMimeType(mimeType) {
  if (
    typeof mimeType !== "string" ||
    mimeType.length > 150
  ) {
    return false;
  }

  const normalized = mimeType
    .toLowerCase()
    .split(";")[0]
    .trim();

  return (
    ALLOWED_MIME_PREFIXES.some(
      (prefix) => normalized.startsWith(prefix)
    ) ||
    ALLOWED_MIME_TYPES.has(normalized)
  );
}

/**
 * Queries Supabase using the authenticated user's
 * access token. Returns null on any failed or
 * invalid response, so authorization fails closed.
 */
async function querySupabaseRows(
  env,
  authorization,
  table,
  filters
) {
  const allowedTables = new Set([
    "attachments",
    "messages",
    "conversation_members",
  ]);

  if (
    !allowedTables.has(table) ||
    typeof env.SUPABASE_URL !== "string" ||
    typeof env.SUPABASE_ANON_KEY !== "string" ||
    !env.SUPABASE_URL.trim() ||
    !env.SUPABASE_ANON_KEY.trim() ||
    typeof authorization !== "string" ||
    !authorization.startsWith("Bearer ")
  ) {
    return null;
  }

  try {
    const supabaseUrl = new URL(env.SUPABASE_URL);

    if (
      supabaseUrl.protocol !== "https:" ||
      supabaseUrl.username ||
      supabaseUrl.password
    ) {
      return null;
    }

    const url = new URL(
      "/rest/v1/" + table,
      supabaseUrl.origin
    );

    url.searchParams.set("select", filters.select);
    url.searchParams.set("limit", "1");

    for (const [column, value] of Object.entries(
      filters.equals
    )) {
      if (
        typeof value !== "string" ||
        !value ||
        value.includes("\u0000")
      ) {
        return null;
      }

      url.searchParams.set(column, "eq." + value);
    }

    const response = await fetch(url.toString(), {
      method: "GET",
      headers: {
        apikey: env.SUPABASE_ANON_KEY,
        Authorization: authorization,
        Accept: "application/json",
      },
    });

    if (!response.ok) {
      return null;
    }

    const rows = await response.json();

    if (!Array.isArray(rows)) {
      return null;
    }

    return rows;
  } catch {
    return null;
  }
}

export async function createMediaUploadUrl(
  request,
  env
) {
  const auth = await authenticateSupabaseUser(
    request,
    env
  );

  if (!auth.ok) return auth.response;

  const cfg = getB2Config(env);

  if (!cfg) {
    return Errors.serviceUnavailable(
      "b2_not_configured"
    );
  }

  const parsed = await parseJsonObject(
    request,
    8 * 1024
  );

  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const { fileName, mimeType, sizeBytes } =
    parsed.value;

  if (
    typeof fileName !== "string" ||
    fileName.trim().length === 0 ||
    fileName.length > 180 ||
    /[\/\\\u0000-\u001F\u007F]/.test(fileName) ||
    !isAllowedMimeType(mimeType) ||
    !Number.isSafeInteger(sizeBytes) ||
    sizeBytes < 1 ||
    sizeBytes > MAX_FILE_BYTES
  ) {
    return sizeBytes > MAX_FILE_BYTES
      ? Errors.payloadTooLarge("file_too_large")
      : Errors.badRequest("invalid_media_metadata");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  const mediaId = crypto.randomUUID();

  const objectKey =
    "zagle/" + auth.user.id + "/" + mediaId;

  const expiresAt = new Date(
    Date.now() + RETENTION_DAYS * 86400000
  ).toISOString();

  try {
    const uploadUrl = await createPresignedUrl(
      cfg,
      "PUT",
      objectKey
    );

    await db.prepare(
      `INSERT INTO media_objects
       (id, owner_id, object_key, mime_type,
        size_bytes, expires_at)
       VALUES (?, ?, ?, ?, ?, ?)`
    ).bind(
      mediaId,
      auth.user.id,
      objectKey,
      mimeType,
      sizeBytes,
      expiresAt
    ).run();

    return jsonResponse(
      {
        mediaId,
        storagePath: mediaId,
        uploadUrl,
        method: "PUT",
        expiresInSeconds: URL_EXPIRY_SECONDS,
        mediaExpiresAt: expiresAt,
        maxFileBytes: MAX_FILE_BYTES,
      },
      201
    );
  } catch {
    return Errors.serviceUnavailable(
      "media_upload_url_failed"
    );
  }
}

export async function createMediaDownloadUrl(
  request,
  env,
  mediaId
) {
  const auth = await authenticateSupabaseUser(
    request,
    env
  );

  if (!auth.ok) return auth.response;

  if (
    typeof mediaId !== "string" ||
    !isValidIdentifier(mediaId)
  ) {
    return Errors.notFound("media_not_found");
  }

  const cfg = getB2Config(env);

  if (!cfg) {
    return Errors.serviceUnavailable(
      "b2_not_configured"
    );
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  const authorization =
    request.headers.get("Authorization");

  try {
    const media = await db.prepare(
      `SELECT id, owner_id, object_key, mime_type,
              size_bytes, expires_at, deleted_at
       FROM media_objects
       WHERE id = ?
       LIMIT 1`
    ).bind(mediaId).first();

    if (
      !media ||
      media.deleted_at ||
      !media.expires_at ||
      !Number.isFinite(Date.parse(media.expires_at)) ||
      Date.parse(media.expires_at) <= Date.now() ||
      typeof media.object_key !== "string" ||
      !media.object_key
    ) {
      return Errors.notFound("media_not_found");
    }

    // The media ID must match a real Supabase attachment.
    const attachments = await querySupabaseRows(
      env,
      authorization,
      "attachments",
      {
        select: "id,message_id,storage_path",
        equals: {
          storage_path: mediaId,
        },
      }
    );

    if (attachments === null) {
      return Errors.serviceUnavailable(
        "media_authorization_unavailable"
      );
    }

    const attachment = attachments[0];

    if (
      !attachment ||
      attachment.storage_path !== mediaId ||
      typeof attachment.message_id !== "string" ||
      !attachment.message_id
    ) {
      return Errors.notFound("media_not_found");
    }

    // Resolve the conversation containing the message.
    const messages = await querySupabaseRows(
      env,
      authorization,
      "messages",
      {
        select: "id,conversation_id",
        equals: {
          id: attachment.message_id,
        },
      }
    );

    if (messages === null) {
      return Errors.serviceUnavailable(
        "media_authorization_unavailable"
      );
    }

    const message = messages[0];

    if (
      !message ||
      message.id !== attachment.message_id ||
      typeof message.conversation_id !== "string" ||
      !message.conversation_id
    ) {
      return Errors.notFound("media_not_found");
    }

    // Only a current member of this conversation may
    // receive a signed download URL.
    const memberships = await querySupabaseRows(
      env,
      authorization,
      "conversation_members",
      {
        select: "user_id,conversation_id",
        equals: {
          user_id: auth.user.id,
          conversation_id: message.conversation_id,
        },
      }
    );

    if (memberships === null) {
      return Errors.serviceUnavailable(
        "media_authorization_unavailable"
      );
    }

    const membership = memberships[0];

    if (
      !membership ||
      membership.user_id !== auth.user.id ||
      membership.conversation_id !== message.conversation_id
    ) {
      return Errors.notFound("media_not_found");
    }

    // Issue the signed URL only after all authorization
    // checks succeed. Do not restrict access to the
    // uploader alone: authorized conversation members
    // may also need to download the attachment.
    const downloadUrl = await createPresignedUrl(
      cfg,
      "GET",
      media.object_key
    );

    return jsonResponse({
      mediaId: media.id,
      downloadUrl,
      expiresInSeconds: URL_EXPIRY_SECONDS,
      mimeType: media.mime_type,
      sizeBytes: media.size_bytes,
      mediaExpiresAt: media.expires_at,
    });
  } catch {
    return Errors.serviceUnavailable(
      "media_download_url_failed"
    );
  }
}
