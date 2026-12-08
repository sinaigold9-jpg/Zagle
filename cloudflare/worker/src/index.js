import { authenticateSupabaseUser } from "./auth.js";
import { checkD1, d1All, getD1 } from "./d1.js";
import { listConversations } from "./conversations.js";
import { createConversation } from "./createConversation.js";
import { sendConversationMessage } from "./messages.js";
import { getConversationMembership } from "./permissions.js";
import { Errors, jsonResponse } from "./errors.js";
import {
  isValidIdentifier,
  parseBoundedInteger,
} from "./validation.js";

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const method = request.method.toUpperCase();
    const path = url.pathname;

    try {
      if (method === "GET" && path === "/health") {
        return jsonResponse({
          status: "ok",
          service: "zagle-api",
        });
      }

      if (method === "GET" && path === "/ready") {
        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

        const result = await checkD1(env);

        if (!result.ok) {
          return Errors.serviceUnavailable(
            "database_unavailable"
          );
        }

        return jsonResponse({
          status: "ready",
          database: "ok",
        });
      }

      if (method === "GET" && path === "/v1/conversations") {
        return await listConversations(request, env);
      }

      if (
        method === "POST" &&
        path === "/v1/conversations"
      ) {
        return await createConversation(request, env);
      }

      const messageMatch = path.match(
        /^\/v1\/conversations\/([^/]+)\/messages$/
      );

      if (messageMatch && method === "POST") {
        const conversationId = messageMatch[1];

        if (!isValidIdentifier(conversationId)) {
          return Errors.badRequest(
            "invalid_conversation_id"
          );
        }

        return await sendConversationMessage(
          request,
          env,
          conversationId
        );
      }

      const conversationMatch = path.match(
        /^\/v1\/conversations\/([^/]+)$/
      );

      if (conversationMatch && method === "GET") {
        const conversationId = conversationMatch[1];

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

        const membership = await getConversationMembership(
          env,
          conversationId,
          auth.user.id
        );

        if (!membership) {
          return Errors.notFound(
            "conversation_not_found"
          );
        }

        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

        const conversation = await db
          .prepare(
            `SELECT id, title, is_direct, created_at
             FROM conversations
             WHERE id = ?`
          )
          .bind(conversationId)
          .first();

        if (!conversation) {
          return Errors.notFound(
            "conversation_not_found"
          );
        }

        const members = await d1All(
          db
            .prepare(
              `SELECT user_id, role, created_at, joined_at
               FROM conversation_members
               WHERE conversation_id = ?
               ORDER BY created_at ASC`
            )
            .bind(conversationId)
        );

        return jsonResponse({
          conversation,
          members,
        });
      }

      return Errors.notFound("route_not_found");
    } catch {
      return Errors.internal("internal_error");
    }
  },
};
          
