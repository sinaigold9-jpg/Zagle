import { authenticateSupabaseUser } from "./auth.js";
import { getD1 } from "./d1.js";
import { Errors, jsonResponse } from "./errors.js";
import { isValidIdentifier, parseJsonObject } from "./validation.js";

const SECRET_PREFIX = "zgi_";
const MAX_REPLY_LENGTH = 10000;
const MAX_REQUEST_BYTES = 16 * 1024;

function encodeBase64Url(bytes) {
  let binary = "";

  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }

  return btoa(binary)
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/g, "");
}

async function sha256Hex(value) {
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(value)
  );

  return Array.from(new Uint8Array(digest), (byte) =>
    byte.toString(16).padStart(2, "0")
  ).join("");
}

function getBearerToken(request) {
  const authorization = request.headers.get("Authorization") || "";
  const match = authorization.match(/^Bearer\s+(\S+)$/i);

  return match ? match[1] : null;
}

async function requireUserAndDb(request, env) {
  const auth = await authenticateSupabaseUser(request, env);

  if (!auth.ok) {
    return { ok: false, response: auth.response };
  }

  const db = getD1(env);

  if (!db) {
    return {
      ok: false,
      response: Errors.serviceUnavailable("database_not_configured"),
    };
  }

  return { ok: true, user: auth.user, db };
}

async function requireOwnedBot(db, botId, userId) {
  if (!isValidIdentifier(botId)) {
    return {
      ok: false,
      response: Errors.badRequest("invalid_bot_id"),
    };
  }

  const bot = await db.prepare(
    `SELECT id, owner_id, is_system, integration_enabled
     FROM bots
     WHERE id = ?
     LIMIT 1`
  ).bind(botId).first();

  if (!bot || bot.is_system || bot.owner_id !== userId) {
    return {
      ok: false,
      response: Errors.notFound("bot_not_found"),
    };
  }

  return { ok: true, bot };
}

function validConversationId(value) {
  return isValidIdentifier(value) && value.length <= 128;
}

async function requireConversationMember(db, conversationId, userId) {
  return db.prepare(
    `SELECT conversation_id, user_id, role
     FROM conversation_members
     WHERE conversation_id = ? AND user_id = ?
     LIMIT 1`
  ).bind(conversationId, userId).first();
}

/**
 * Generate a one-time secret for an owned bot.
 * Only its SHA-256 hash is stored in D1.
 */
export async function createBotIntegrationSecret(request, env, botId) {
  const auth = await requireUserAndDb(request, env);
  if (!auth.ok) return auth.response;

  const owned = await requireOwnedBot(auth.db, botId, auth.user.id);
  if (!owned.ok) return owned.response;

  const randomBytes = crypto.getRandomValues(new Uint8Array(32));
  const secret = SECRET_PREFIX + encodeBase64Url(randomBytes);
  const secretHash = await sha256Hex(secret);
  const secretId = crypto.randomUUID();

  try {
    // Revoke previous credentials before issuing a replacement.
    await auth.db.prepare(
      `UPDATE bot_integration_secrets
       SET revoked_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
       WHERE bot_id = ? AND revoked_at IS NULL`
    ).bind(botId).run();

    await auth.db.prepare(
      `INSERT INTO bot_integration_secrets
         (id, bot_id, secret_hash)
       VALUES (?, ?, ?)`
    ).bind(secretId, botId, secretHash).run();

    return jsonResponse({
      bot_id: botId,
      secret,
      warning: "Copy this secret now. It will not be shown again.",
    }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

/** Revoke every active integration credential for an owned bot. */
export async function revokeBotIntegrationSecret(request, env, botId) {
  const auth = await requireUserAndDb(request, env);
  if (!auth.ok) return auth.response;

  const owned = await requireOwnedBot(auth.db, botId, auth.user.id);
  if (!owned.ok) return owned.response;

  try {
    const result = await auth.db.prepare(
      `UPDATE bot_integration_secrets
       SET revoked_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')
       WHERE bot_id = ? AND revoked_at IS NULL`
    ).bind(botId).run();

    return jsonResponse({
      bot_id: botId,
      revoked: Number(result?.meta?.changes || 0),
    });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

/** Link an owned bot to a conversation the owner belongs to. */
export async function linkBotConversation(
  request,
  env,
  botId,
  encodedConversationId
) {
  let conversationId;

  try {
    conversationId = decodeURIComponent(encodedConversationId);
  } catch {
    return Errors.badRequest("invalid_conversation_id");
  }

  if (!validConversationId(conversationId)) {
    return Errors.badRequest("invalid_conversation_id");
  }

  const auth = await requireUserAndDb(request, env);
  if (!auth.ok) return auth.response;

  const owned = await requireOwnedBot(auth.db, botId, auth.user.id);
  if (!owned.ok) return owned.response;

  try {
    const membership = await requireConversationMember(
      auth.db,
      conversationId,
      auth.user.id
    );

    if (!membership) {
      return Errors.notFound("conversation_not_found");
    }

    await auth.db.prepare(
      `INSERT INTO bot_conversations (
         bot_id, conversation_id, linked_by_user_id
       ) VALUES (?, ?, ?)
       ON CONFLICT(bot_id, conversation_id) DO NOTHING`
    ).bind(botId, conversationId, auth.user.id).run();

    return jsonResponse({
      bot_id: botId,
      conversation_id: conversationId,
      linked: true,
    }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

/** Unlink an owned bot from a conversation. */
export async function unlinkBotConversation(
  request,
  env,
  botId,
  encodedConversationId
) {
  let conversationId;

  try {
    conversationId = decodeURIComponent(encodedConversationId);
  } catch {
    return Errors.badRequest("invalid_conversation_id");
  }

  if (!validConversationId(conversationId)) {
    return Errors.badRequest("invalid_conversation_id");
  }

  const auth = await requireUserAndDb(request, env);
  if (!auth.ok) return auth.response;

  const owned = await requireOwnedBot(auth.db, botId, auth.user.id);
  if (!owned.ok) return owned.response;

  try {
    await auth.db.prepare(
      `DELETE FROM bot_conversations
       WHERE bot_id = ? AND conversation_id = ?`
    ).bind(botId, conversationId).run();

    return jsonResponse({
      bot_id: botId,
      conversation_id: conversationId,
      linked: false,
    });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

async function authenticateIntegrationSecret(request, db) {
  const secret = getBearerToken(request);

  if (
    typeof secret !== "string" ||
    !secret.startsWith(SECRET_PREFIX) ||
    secret.length > 256
  ) {
    return null;
  }

  const secretHash = await sha256Hex(secret);

  return db.prepare(
    `SELECT s.id AS secret_id, s.bot_id
     FROM bot_integration_secrets s
     JOIN bots b ON b.id = s.bot_id
     WHERE s.secret_hash = ?
       AND s.revoked_at IS NULL
       AND b.is_system = 0
       AND b.integration_enabled = 1
     LIMIT 1`
  ).bind(secretHash).first();
}

/**
 * Accept a reply from an authenticated external bot server.
 * JSON body: { conversation_id, body, idempotency_key }.
 */
export async function receiveBotIntegrationReply(request, env) {
  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable("database_not_configured");
  }

  const credential = await authenticateIntegrationSecret(request, db);

  if (!credential) {
    return Errors.unauthorized("invalid_integration_secret");
  }

  const parsed = await parseJsonObject(request, MAX_REQUEST_BYTES);

  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const { body, conversation_id: conversationId, idempotency_key: idempotencyKey } =
    parsed.value;

  if (!validConversationId(conversationId)) {
    return Errors.badRequest("invalid_conversation_id");
  }

  if (
    typeof body !== "string" ||
    body.trim().length === 0 ||
    body.length > MAX_REPLY_LENGTH ||
    /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/.test(body)
  ) {
    return Errors.badRequest("invalid_message_body");
  }

  if (
    typeof idempotencyKey !== "string" ||
    idempotencyKey.length < 1 ||
    idempotencyKey.length > 200 ||
    idempotencyKey.trim() !== idempotencyKey ||
    /[\u0000-\u001F\u007F]/.test(idempotencyKey)
  ) {
    return Errors.badRequest("invalid_idempotency_key");
  }

  try {
    const linked = await db.prepare(
      `SELECT 1 AS allowed
       FROM bot_conversations
       WHERE bot_id = ? AND conversation_id = ?
       LIMIT 1`
    ).bind(credential.bot_id, conversationId).first();

    if (!linked) {
      return Errors.forbidden("bot_not_linked_to_conversation");
    }

    const existing = await db.prepare(
      `SELECT m.id, m.conversation_id, m.sender_id, m.body,
              m.message_type, m.status, m.created_at
       FROM bot_reply_receipts r
       JOIN messages m ON m.id = r.message_id
       WHERE r.bot_id = ? AND r.idempotency_key = ?
       LIMIT 1`
    ).bind(credential.bot_id, idempotencyKey).first();

    if (existing) {
      if (existing.conversation_id !== conversationId) {
        return Errors.conflict("idempotency_key_reused");
      }

      return jsonResponse({
        message: existing,
        idempotent_replay: true,
      });
    }

    const messageId = crypto.randomUUID();

    // D1 batch is transactional; the receipt's unique key protects retries.
    await db.batch([
      db.prepare(
        `INSERT INTO messages (
           id, conversation_id, sender_id, body, message_type, status
         ) VALUES (?, ?, ?, ?, ?, ?)`
      ).bind(
        messageId,
        conversationId,
        credential.bot_id,
        body,
        "text",
        "SENT"
      ),
      db.prepare(
        `INSERT INTO bot_reply_receipts (
           bot_id, idempotency_key, conversation_id, message_id
         ) VALUES (?, ?, ?, ?)`
      ).bind(
        credential.bot_id,
        idempotencyKey,
        conversationId,
        messageId
      ),
    ]);

    const message = await db.prepare(
      `SELECT id, conversation_id, sender_id, body,
              message_type, status, created_at
       FROM messages
       WHERE id = ?
       LIMIT 1`
    ).bind(messageId).first();

    if (!message) {
      return Errors.serviceUnavailable("message_creation_unconfirmed");
    }

    return jsonResponse({
      message,
      idempotent_replay: false,
    }, 201);
  } catch {
    // Another concurrent request may have committed the same receipt.
    try {
      const existing = await db.prepare(
        `SELECT r.conversation_id AS receipt_conversation_id,
                m.id, m.conversation_id, m.sender_id, m.body,
                m.message_type, m.status, m.created_at
         FROM bot_reply_receipts r
         JOIN messages m ON m.id = r.message_id
         WHERE r.bot_id = ? AND r.idempotency_key = ?
         LIMIT 1`
      ).bind(credential.bot_id, idempotencyKey).first();

      if (existing) {
        if (existing.receipt_conversation_id !== conversationId) {
          return Errors.conflict("idempotency_key_reused");
        }

        delete existing.receipt_conversation_id;

        return jsonResponse({
          message: existing,
          idempotent_replay: true,
        });
      }
    } catch {
      // Use the generic storage error below.
    }

    return Errors.serviceUnavailable("database_unavailable");
  }
    }
    
