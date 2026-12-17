import { authenticateSupabaseUser } from "./auth.js";
import { d1First, getD1 } from "./d1.js";
import { Errors, jsonResponse } from "./errors.js";
import { getConversationMembership } from "./permissions.js";
import { isValidIdentifier, parseJsonObject } from "./validation.js";

const MAX_MESSAGE_LENGTH = 10000;

export async function sendConversationMessage(
  request,
  env,
  encodedConversationId
) {
  let conversationId;

  try {
    conversationId = decodeURIComponent(encodedConversationId);
  } catch {
    return Errors.badRequest("invalid_conversation_id");
  }

  if (!isValidIdentifier(conversationId)) {
    return Errors.badRequest("invalid_conversation_id");
  }

  const auth = await authenticateSupabaseUser(request, env);

  if (!auth.ok) {
    return auth.response;
  }

  const parsedBody = await parseJsonObject(request, 16 * 1024);

  if (!parsedBody.ok) {
    if (parsedBody.status === 413) {
      return Errors.payloadTooLarge(parsedBody.error);
    }

    return Errors.badRequest(parsedBody.error);
  }

  const body = parsedBody.value.body;

  if (
    typeof body !== "string" ||
    body.trim().length === 0 ||
    body.length > MAX_MESSAGE_LENGTH
  ) {
    return Errors.badRequest("invalid_message_body");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable("database_not_configured");
  }

  try {
    const membership = await getConversationMembership(
      db,
      conversationId,
      auth.user.id
    );

    if (!membership) {
      return Errors.notFound("conversation_not_found");
    }

    const messageId = crypto.randomUUID();

    /*
     * Find enabled external bots linked to this conversation.
     * System bots are excluded from external webhook delivery.
     */
    const botResult = await db.prepare(
      `SELECT b.id AS bot_id
       FROM bot_conversations bc
       JOIN bots b ON b.id = bc.bot_id
       WHERE bc.conversation_id = ?
         AND b.integration_enabled = 1
         AND b.is_system = 0
         AND b.integration_endpoint IS NOT NULL
         AND length(trim(b.integration_endpoint)) > 0
         AND b.id != ?
       ORDER BY b.id`
    ).bind(conversationId, auth.user.id).all();

    if (!Array.isArray(botResult?.results)) {
      return Errors.serviceUnavailable("database_unavailable");
    }

    const message = await d1First(
      db,
      `SELECT
         id,
         conversation_id,
         sender_id,
         body,
         message_type,
         status,
         created_at
       FROM (
         SELECT
           ? AS id,
           ? AS conversation_id,
           ? AS sender_id,
           ? AS body,
           'text' AS message_type,
           'SENT' AS status,
           strftime('%Y-%m-%dT%H:%M:%fZ', 'now') AS created_at
       )`,
      [
        messageId,
        conversationId,
        auth.user.id,
        body
      ]
    );

    if (!message) {
      return Errors.serviceUnavailable("message_creation_unconfirmed");
    }

    /*
     * Store the message and webhook outbox events in one D1 batch.
     * Actual network delivery is handled by a separate worker module.
     */
    const statements = [
      db.prepare(
        `INSERT INTO messages (
           id,
           conversation_id,
           sender_id,
           body,
           message_type,
           status
         ) VALUES (?, ?, ?, ?, ?, ?)`
      ).bind(
        messageId,
        conversationId,
        auth.user.id,
        body,
        "text",
        "SENT"
      )
    ];

    for (const bot of botResult.results) {
      const eventId = crypto.randomUUID();

      const payload = {
        event_id: eventId,
        event_type: "message.created",
        bot_id: bot.bot_id,
        conversation_id: conversationId,
        message: {
          id: messageId,
          sender_id: auth.user.id,
          body,
          message_type: "text"
        }
      };

      statements.push(
        db.prepare(
          `INSERT INTO bot_webhook_events (
             id,
             bot_id,
             conversation_id,
             message_id,
             event_type,
             payload_json,
             status,
             attempt_count
           ) VALUES (?, ?, ?, ?, ?, ?, 'pending', 0)
           ON CONFLICT(bot_id, message_id, event_type) DO NOTHING`
        ).bind(
          eventId,
          bot.bot_id,
          conversationId,
          messageId,
          "message.created",
          JSON.stringify(payload)
        )
      );
    }

    await db.batch(statements);

    const savedMessage = await d1First(
      db,
      `SELECT
         id,
         conversation_id,
         sender_id,
         body,
         message_type,
         status,
         created_at
       FROM messages
       WHERE id = ?
       LIMIT 1`,
      [messageId]
    );

    if (!savedMessage) {
      return Errors.serviceUnavailable("message_creation_unconfirmed");
    }

    return jsonResponse({
      message: savedMessage
    }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
                   }
        
