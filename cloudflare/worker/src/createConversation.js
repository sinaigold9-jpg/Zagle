import { authenticateSupabaseUser } from "./auth.js";
import { getD1 } from "./d1.js";
import { Errors, errorResponse, jsonResponse } from "./errors.js";
import { isValidIdentifier, parseJsonObject } from "./validation.js";

export async function createConversation(request, env) {
  const auth = await authenticateSupabaseUser(request, env);

  if (!auth.ok) {
    return auth.response;
  }

  const parsed = await parseJsonObject(request);

  if (!parsed.ok) {
    return errorResponse(parsed.error, parsed.status || 400);
  }

  const body = parsed.value;
  const allowedKeys = new Set(["participant_ids", "title", "is_direct"]);

  if (Object.keys(body).some((key) => !allowedKeys.has(key))) {
    return Errors.badRequest("unknown_request_field");
  }

  if (!Array.isArray(body.participant_ids) || body.participant_ids.length > 99) {
    return Errors.badRequest("invalid_participant_ids");
  }

  const participantIds = [];
  const seen = new Set();

  for (const id of body.participant_ids) {
    if (!isValidIdentifier(id)) {
      return Errors.badRequest("invalid_participant_id");
    }

    if (seen.has(id)) {
      return Errors.badRequest("duplicate_participant_id");
    }

    seen.add(id);
    participantIds.push(id);
  }

  if (!seen.has(auth.user.id)) {
    participantIds.unshift(auth.user.id);
    seen.add(auth.user.id);
  }

  if (participantIds.length < 2) {
    return Errors.badRequest("at_least_one_other_participant_required");
  }

  const isDirect = body.is_direct === undefined
    ? participantIds.length === 2
    : body.is_direct;

  if (typeof isDirect !== "boolean") {
    return Errors.badRequest("invalid_is_direct");
  }

  if (isDirect && participantIds.length !== 2) {
    return Errors.badRequest("direct_conversation_requires_two_participants");
  }

  let title = "";

  if (body.title !== undefined) {
    if (
      typeof body.title !== "string" ||
      body.title.length > 120 ||
      body.title.trim() !== body.title ||
      /[\u0000-\u001F\u007F]/.test(body.title)
    ) {
      return Errors.badRequest("invalid_title");
    }

    title = body.title;
  }

  if (!isDirect && title.length === 0) {
    return Errors.badRequest("title_required_for_group_conversation");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable("database_not_configured");
  }

  try {
    const conversationId = `conv_${crypto.randomUUID()}`;
    const now = new Date().toISOString();

    const statements = [
      db.prepare(
        `INSERT INTO conversations (id, title, is_direct, created_at)
         VALUES (?, ?, ?, ?)`
      ).bind(conversationId, title, isDirect ? 1 : 0, now),

      ...participantIds.map((userId) =>
        db.prepare(
          `INSERT INTO conversation_members
             (id, conversation_id, user_id, role, created_at, joined_at)
           VALUES (?, ?, ?, ?, ?, ?)`
        ).bind(
          `mem_${crypto.randomUUID()}`,
          conversationId,
          userId,
          userId === auth.user.id ? "owner" : "member",
          now,
          now
        )
      ),
    ];

    await db.batch(statements);

    return jsonResponse({
      conversation: {
        id: conversationId,
        title,
        is_direct: isDirect ? 1 : 0,
        created_at: now,
      },
      participant_ids: participantIds,
    }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
      }
      
