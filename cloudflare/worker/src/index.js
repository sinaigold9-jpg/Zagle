import { authenticateSupabaseUser } from "./auth.js";
import {
  checkD1,
  d1All,
  d1First,
  getD1,
} from "./d1.js";

import { listConversations } from "./conversations.js";
import { createConversation } from "./createConversation.js";
import { sendConversationMessage } from "./messages.js";
import { getConversationMembership } from "./permissions.js";

import {
  getDeepLinkResource,
  getDeepLinkPosts,
} from "./deepLinks.js";

import { Errors, jsonResponse } from "./errors.js";

import {
  isValidIdentifier,
} from "./validation.js";

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const method = request.method.toUpperCase();
    const path = url.pathname;

    try {
      // Health check
      if (method === "GET" && path === "/health") {
        return jsonResponse({
          status: "ok",
          service: "zagle-api",
        });
      }

      // Database readiness check
      if (method === "GET" && path === "/ready") {
        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

        const ready = await checkD1(db);

        if (!ready) {
          return Errors.serviceUnavailable(
            "database_unavailable"
          );
        }

        return jsonResponse({
          status: "ready",
          database: "ok",
        });
      }

      // Deep link: specific group or channel post
      const deepLinkPostMatch = path.match(
        /^\/v1\/deep-links\/(group|channel)\/([^/]+)\/posts\/([^/]+)$/
      );

      if (
        method === "GET" &&
        deepLinkPostMatch
      ) {
        const [, kind, resourceId, postId] =
          deepLinkPostMatch;

        return await getDeepLinkPosts(
          request,
          env,
          kind,
          resourceId,
          postId
        );
      }

      // Deep link: group or channel posts
      const deepLinkPostsMatch = path.match(
        /^\/v1\/deep-links\/(group|channel)\/([^/]+)\/posts$/
      );

      if (
        method === "GET" &&
        deepLinkPostsMatch
      ) {
        const [, kind, resourceId] =
          deepLinkPostsMatch;

        return await getDeepLinkPosts(
          request,
          env,
          kind,
          resourceId
        );
      }

      // Deep link: group or channel details
      const deepLinkResourceMatch = path.match(
        /^\/v1\/deep-links\/(group|channel)\/([^/]+)$/
      );

      if (
        method === "GET" &&
        deepLinkResourceMatch
      ) {
        const [, kind, resourceId] =
          deepLinkResourceMatch;

        return await getDeepLinkResource(
          request,
          env,
          kind,
          resourceId
        );
      }

      // List conversations
      if (
        method === "GET" &&
        path === "/v1/conversations"
      ) {
        return await listConversations(
          request,
          env
        );
      }

      // Create conversation
      if (
        method === "POST" &&
        path === "/v1/conversations"
      ) {
        return await createConversation(
          request,
          env
        );
      }

      // Send conversation message
      const messageMatch = path.match(
        /^\/v1\/conversations\/([^/]+)\/messages$/
      );

      if (
        messageMatch &&
        method === "POST"
      ) {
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

      // Get conversation details
      const conversationMatch = path.match(
        /^\/v1\/conversations\/([^/]+)$/
      );

      if (
        conversationMatch &&
        method === "GET"
      ) {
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

        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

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

        const conversation = await d1First(
          db,
          `SELECT
             id,
             title,
             is_direct,
             created_at
           FROM conversations
           WHERE id = ?
           LIMIT 1`,
          [conversationId]
        );

        if (!conversation) {
          return Errors.notFound(
            "conversation_not_found"
          );
        }

        const members = await d1All(
          db,
          `SELECT
             user_id,
             role,
             created_at,
             joined_at
           FROM conversation_members
           WHERE conversation_id = ?
           ORDER BY created_at ASC`,
          [conversationId]
        );

        return jsonResponse({
          conversation,
          members,
        });
      }

      // Unknown route
      return Errors.notFound("route_not_found");

    } catch {
      return Errors.internal("internal_error");
    }
  },
};
