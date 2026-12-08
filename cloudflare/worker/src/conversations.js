import { authenticateSupabaseUser } from "./auth.js";
import {
  d1All,
  getD1,
} from "./d1.js";
import {
  Errors,
  jsonResponse,
} from "./errors.js";
import {
  parseBoundedInteger,
} from "./validation.js";

export async function listConversations(
  request,
  env,
  url
) {
  const auth = await authenticateSupabaseUser(
    request,
    env
  );

  if (!auth.ok) {
    return auth.response;
  }

  const parsedLimit = parseBoundedInteger(
    url.searchParams.get("limit"),
    {
      defaultValue: 30,
      min: 1,
      max: 100,
    }
  );

  if (!parsedLimit.ok) {
    return Errors.badRequest("invalid_limit");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const conversations = await d1All(
      db,
      `SELECT
         c.id,
         c.title,
         c.is_direct,
         c.created_at,
         cm.role,
         cm.joined_at,
         (
           SELECT m.body
           FROM messages m
           WHERE m.conversation_id = c.id
             AND m.created_at >= cm.joined_at
           ORDER BY m.created_at DESC, m.id DESC
           LIMIT 1
         ) AS last_message,
         (
           SELECT m.created_at
           FROM messages m
           WHERE m.conversation_id = c.id
             AND m.created_at >= cm.joined_at
           ORDER BY m.created_at DESC, m.id DESC
           LIMIT 1
         ) AS last_message_at
       FROM conversations c
       INNER JOIN conversation_members cm
         ON cm.conversation_id = c.id
       WHERE cm.user_id = ?
       ORDER BY
         COALESCE(last_message_at, c.created_at) DESC,
         c.id DESC
       LIMIT ?`,
      [
        auth.user.id,
        parsedLimit.value,
      ]
    );

    return jsonResponse({
      conversations,
      limit: parsedLimit.value,
    });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
