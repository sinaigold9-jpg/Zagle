import { authenticateSupabaseUser } from "./auth.js";
import {
  d1First,
  d1Run,
  getD1,
} from "./d1.js";
import {
  Errors,
  jsonResponse,
} from "./errors.js";
import {
  getConversationMembership,
} from "./permissions.js";
import {
  isValidIdentifier,
  parseJsonObject,
} from "./validation.js";

const MAX_MESSAGE_LENGTH = 10000;

export async function sendConversationMessage(
  request,
  env,
  encodedConversationId
) {
  let conversationId;

  try {
    conversationId = decodeURIComponent(
      encodedConversationId
    );
  } catch {
    return Errors.badRequest(
      "invalid_conversation_id"
    );
  }

  if (!isValidIdentifier(conversationId)) {
    return Errors.badRequest(
      "invalid_conversation_id"
    );
  }

  const auth = await authenticateSupabaseUser(
    request,
    env
  );

  if (!auth.ok) {
    return auth.response;
  }

  const parsedBody = await parseJsonObject(
    request,
    16 * 1024
  );

  if (!parsedBody.ok) {
    if (parsedBody.status === 413) {
      return Errors.payloadTooLarge(
        parsedBody.error
      );
    }

    if (parsedBody.status === 415) {
      return Errors.badRequest(
        parsedBody.error
      );
    }

    return Errors.badRequest(
      parsedBody.error
    );
  }

  const body = parsedBody.value.body;

  if (
    typeof body !== "string" ||
    body.trim().length === 0 ||
    body.length > MAX_MESSAGE_LENGTH
  ) {
    return Errors.badRequest(
      "invalid_message_body"
    );
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const membership =
      await getConversationMembership(
        db,
        conversationId,
        auth.user.id
      );

    if (!membership) {
      return Errors.notFound(
        "conversation_not_found"
      );
    }

    const messageId = crypto.randomUUID();

    await d1Run(
      db,
      `INSERT INTO messages (
         id,
         conversation_id,
         sender_id,
         body,
         message_type,
         status
       ) VALUES (?, ?, ?, ?, ?, ?)`,
      [
        messageId,
        conversationId,
        auth.user.id,
        body,
        "text",
        "SENT",
      ]
    );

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
       FROM messages
       WHERE id = ?
       LIMIT 1`,
      [messageId]
    );

    if (!message) {
      return Errors.serviceUnavailable(
        "message_creation_unconfirmed"
      );
    }

    return jsonResponse(
      { message },
      201
    );
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
    }
