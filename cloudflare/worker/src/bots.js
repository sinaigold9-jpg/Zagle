import { authenticateSupabaseUser } from "./auth.js";
import { getD1 } from "./d1.js";
import { Errors, jsonResponse } from "./errors.js";
import { isValidIdentifier, parseJsonObject } from "./validation.js";

const USERNAME_PATTERN = /^[a-z][a-z0-9_.]{0,27}bot$/i;
const RESERVED_USERNAMES = new Set(["zagl.bot"]);

const BOT_FIELDS = `id, name, username, description, image_url,
  owner_id, is_system, is_public, integration_endpoint,
  integration_enabled, created_at`;

function cleanText(value, maxLength) {
  if (typeof value !== "string") return null;

  const cleaned = value.trim();

  if (
    cleaned.length > maxLength ||
    /[\u0000-\u001F\u007F]/.test(cleaned)
  ) {
    return null;
  }

  return cleaned;
}

function validateImageUrl(value) {
  if (value === undefined || value === null || value === "") {
    return { ok: true, value: null };
  }

  if (typeof value !== "string" || value.length > 2048) {
    return { ok: false };
  }

  try {
    const url = new URL(value);

    if (
      url.protocol !== "https:" ||
      url.username ||
      url.password
    ) {
      return { ok: false };
    }

    return { ok: true, value: url.href };
  } catch {
    return { ok: false };
  }
}

function validateIntegrationEndpoint(value) {
  if (value === undefined || value === null || value === "") {
    return { ok: true, value: null };
  }

  if (typeof value !== "string" || value.length > 2048) {
    return { ok: false };
  }

  try {
    const url = new URL(value);
    const host = url.hostname.toLowerCase();

    if (
      url.protocol !== "https:" ||
      url.username ||
      url.password ||
      !host ||
      host === "localhost" ||
      host.endsWith(".localhost") ||
      host.endsWith(".local") ||
      host === "0.0.0.0" ||
      host === "127.0.0.1" ||
      host === "::1" ||
      host.startsWith("10.") ||
      host.startsWith("192.168.") ||
      /^172\.(1[6-9]|2\d|3[01])\./.test(host)
    ) {
      return { ok: false };
    }

    return { ok: true, value: url.href };
  } catch {
    return { ok: false };
  }
}

async function requireUser(request, env) {
  const auth = await authenticateSupabaseUser(request, env);

  if (!auth.ok) {
    return { ok: false, response: auth.response };
  }

  const db = getD1(env);

  if (!db) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "database_not_configured"
      ),
    };
  }

  return { ok: true, user: auth.user, db };
}

function publicBot(row, includeEndpoint = false) {
  const bot = {
    id: row.id,
    name: row.name,
    username: row.username,
    description: row.description,
    image_url: row.image_url,
    owner_id: row.owner_id,
    is_system: Boolean(row.is_system),
    is_public: Boolean(row.is_public),
    integration_enabled: Boolean(row.integration_enabled),
    created_at: row.created_at,
  };

  if (includeEndpoint) {
    bot.integration_endpoint = row.integration_endpoint;
  }

  return bot;
}

export async function createBot(request, env) {
  const auth = await requireUser(request, env);
  if (!auth.ok) return auth.response;

  const parsed = await parseJsonObject(request, 16 * 1024);

  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const body = parsed.value;
  const name = cleanText(body.name, 60);
  const username =
    typeof body.username === "string"
      ? body.username.trim().toLowerCase()
      : "";

  const description =
    body.description === undefined
      ? ""
      : cleanText(body.description, 500);

  const image = validateImageUrl(body.image_url);
  const endpoint = validateIntegrationEndpoint(
    body.integration_endpoint
  );

  if (!name || name.length < 1) {
    return Errors.badRequest("invalid_bot_name");
  }

  if (
    typeof body.username !== "string" ||
    body.username !== body.username.trim() ||
    !USERNAME_PATTERN.test(username) ||
    RESERVED_USERNAMES.has(username)
  ) {
    return Errors.badRequest("invalid_bot_username");
  }

  if (description === null) {
    return Errors.badRequest("invalid_bot_description");
  }

  if (!image.ok) {
    return Errors.badRequest("invalid_bot_image_url");
  }

  if (!endpoint.ok) {
    return Errors.badRequest("invalid_integration_endpoint");
  }

  const id = crypto.randomUUID();
  const integrationEnabled = endpoint.value ? 1 : 0;

  try {
    await auth.db.prepare(
      `INSERT INTO bots (
        id, name, username, description, image_url,
        owner_id, is_system, is_public,
        integration_endpoint, integration_enabled
      ) VALUES (?, ?, ?, ?, ?, ?, 0, 1, ?, ?)`
    ).bind(
      id,
      name,
      username,
      description,
      image.value,
      auth.user.id,
      endpoint.value,
      integrationEnabled
    ).run();
  } catch (error) {
    if (/unique|constraint/i.test(String(error?.message || ""))) {
      return Errors.conflict("bot_username_unavailable");
    }

    throw error;
  }

  const bot = await auth.db.prepare(
    `SELECT ${BOT_FIELDS}
     FROM bots
     WHERE id = ? AND owner_id = ?`
  ).bind(id, auth.user.id).first();

  return jsonResponse({
    bot: publicBot(bot, true),
  }, 201);
}

export async function listMyBots(request, env) {
  const auth = await requireUser(request, env);
  if (!auth.ok) return auth.response;

  const url = new URL(request.url);
  const rawLimit = url.searchParams.get("limit");
  const limit = rawLimit === null ? 50 : Number(rawLimit);

  if (!Number.isInteger(limit) || limit < 1 || limit > 100) {
    return Errors.badRequest("invalid_limit");
  }

  const result = await auth.db.prepare(
    `SELECT ${BOT_FIELDS}
     FROM bots
     WHERE owner_id = ? AND is_system = 0
     ORDER BY created_at DESC
     LIMIT ?`
  ).bind(auth.user.id, limit).all();

  return jsonResponse({
    bots: (result.results || []).map(
      (bot) => publicBot(bot, true)
    ),
  });
}

export async function getBot(request, env, botId) {
  if (!isValidIdentifier(botId)) {
    return Errors.badRequest("invalid_bot_id");
  }

  const auth = await requireUser(request, env);
  if (!auth.ok) return auth.response;

  const bot = await auth.db.prepare(
    `SELECT ${BOT_FIELDS}
     FROM bots
     WHERE id = ?`
  ).bind(botId).first();

  if (
    !bot ||
    (!bot.is_public && bot.owner_id !== auth.user.id)
  ) {
    return Errors.notFound("bot_not_found");
  }

  return jsonResponse({
    bot: publicBot(
      bot,
      bot.owner_id === auth.user.id
    ),
  });
}

export async function updateBot(request, env, botId) {
  if (!isValidIdentifier(botId)) {
    return Errors.badRequest("invalid_bot_id");
  }

  const auth = await requireUser(request, env);
  if (!auth.ok) return auth.response;

  const parsed = await parseJsonObject(request, 16 * 1024);

  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const existing = await auth.db.prepare(
    `SELECT ${BOT_FIELDS}
     FROM bots
     WHERE id = ?`
  ).bind(botId).first();

  if (
    !existing ||
    existing.owner_id !== auth.user.id ||
    existing.is_system
  ) {
    return Errors.notFound("bot_not_found");
  }

  const body = parsed.value;
  const allowed = new Set([
    "name",
    "description",
    "image_url",
    "integration_endpoint",
    "integration_enabled",
    "is_public",
  ]);

  if (Object.keys(body).some((key) => !allowed.has(key))) {
    return Errors.badRequest("unsupported_bot_field");
  }

  const name = body.name === undefined
    ? existing.name
    : cleanText(body.name, 60);

  const description = body.description === undefined
    ? existing.description
    : cleanText(body.description, 500);

  const image = body.image_url === undefined
    ? { ok: true, value: existing.image_url }
    : validateImageUrl(body.image_url);

  const endpoint = body.integration_endpoint === undefined
    ? { ok: true, value: existing.integration_endpoint }
    : validateIntegrationEndpoint(body.integration_endpoint);

  if (!name || name.length < 1) {
    return Errors.badRequest("invalid_bot_name");
  }

  if (description === null) {
    return Errors.badRequest("invalid_bot_description");
  }

  if (!image.ok) {
    return Errors.badRequest("invalid_bot_image_url");
  }

  if (!endpoint.ok) {
    return Errors.badRequest("invalid_integration_endpoint");
  }

  let isPublic = existing.is_public ? 1 : 0;

  if (body.is_public !== undefined) {
    if (typeof body.is_public !== "boolean") {
      return Errors.badRequest("invalid_is_public");
    }

    isPublic = body.is_public ? 1 : 0;
  }

  let integrationEnabled = existing.integration_enabled ? 1 : 0;

  if (body.integration_enabled !== undefined) {
    if (typeof body.integration_enabled !== "boolean") {
      return Errors.badRequest("invalid_integration_enabled");
    }

    integrationEnabled = body.integration_enabled ? 1 : 0;
  }

  if (!endpoint.value) {
    integrationEnabled = 0;
  }

  await auth.db.prepare(
    `UPDATE bots
     SET name = ?,
         description = ?,
         image_url = ?,
         integration_endpoint = ?,
         integration_enabled = ?,
         is_public = ?
     WHERE id = ?
       AND owner_id = ?
       AND is_system = 0`
  ).bind(
    name,
    description,
    image.value,
    endpoint.value,
    integrationEnabled,
    isPublic,
    botId,
    auth.user.id
  ).run();

  const updated = await auth.db.prepare(
    `SELECT ${BOT_FIELDS}
     FROM bots
     WHERE id = ? AND owner_id = ?`
  ).bind(botId, auth.user.id).first();

  return jsonResponse({
    bot: publicBot(updated, true),
  });
    }
    
