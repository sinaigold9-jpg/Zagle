import { authenticateSupabaseUser } from "./auth.js";
import {
  checkD1,
  d1All,
  getD1,
} from "./d1.js";
import {
  getConversationMembership,
} from "./permissions.js";

const json = (data, status = 200) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });

const errorResponse = (error, status) =>
  json({ error }, status);

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "Access-Control-Allow-Methods":
            "GET, POST, PATCH, DELETE, OPTIONS",
          "Access-Control-Allow-Headers":
            "Authorization, Content-Type",
          "Access-Control-Max-Age": "86400",
        },
      });
    }

    if (
      url.pathname === "/health" &&
      request.method === "GET"
    ) {
      return json({
        service: "zagle-api",
        status: "ok",
      });
    }

    if (
      url.pathname === "/v1/me" &&
      request.method === "GET"
    ) {
      const auth = await authenticateSupabaseUser(
        request,
        env
      );

      if (!auth.ok) {
        return auth.response;
      }

      return json({
        authenticated: true,
        user_id: auth.user.id,
      });
    }

    if (
      url.pathname === "/v1/db/ready" &&
      request.method === "GET"
    ) {
      const auth = await authenticateSupabaseUser(
        request,
        env
      );

      if (!auth.ok) {
        return auth.response;
      }

      const db = getD1(env);

      if (!db) {
        return errorResponse(
          "database_not_configured",
          503
        );
      }

      try {
        const ready = await checkD1(db);

        if (!ready) {
          return errorResponse(
            "database_unavailable",
            503
          );
        }

        return json({ ready: true });
      } catch {
        return errorResponse(
          "database_unavailable",
          503
        );
      }
    }

    const messagesMatch = url.pathname.match(
      /^\/v1\/conversations\/([^/]+)\/messages$/
    );

    if (
      messagesMatch &&
      request.method === "GET"
    ) {
      return getConversationMessages(
        request,
        env,
        messagesMatch[1],
        url
      );
    }

    return errorResponse("not_found", 404);
  },
};

async function getConversationMessages(
  request,
  env,
  encodedConversationId,
  url
) {
  let conversationId;

  try {
    conversationId = decodeURIComponent(
      encodedConversationId
    );
  } catch {
    return errorResponse(
      "invalid_conversation_id",
      400
    );
  }

  if (
    !conversationId ||
    conversationId.length > 128
  ) {
    return errorResponse(
      "invalid_conversation_id",
      400
    );
  }

  const rawLimit = url.searchParams.get("limit");
  let limit = 50;

  if (rawLimit !== null) {
    if (!/^\d+$/.test(rawLimit)) {
      return errorResponse("invalid_limit", 400);
    }

    limit = Number(rawLimit);

    if (
      !Number.isSafeInteger(limit) ||
      limit < 1 ||
      limit > 100
    ) {
      return errorResponse("invalid_limit", 400);
    }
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
    return errorResponse(
      "database_not_configured",
      503
    );
  }

  try {
    const membership = await getConversationMembership(
      db,
      conversationId,
      auth.user.id
    );

    if (!membership) {
      return errorResponse(
        "conversation_not_found",
        404
      );
    }

    const messages = await d1All(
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
       WHERE conversation_id = ?
         AND created_at > ?
       ORDER BY created_at DESC, id DESC
       LIMIT ?`,
      [
        conversationId,
        membership.joined_at,
        limit,
      ]
    );

    return json({
      conversation_id: conversationId,
      messages,
      limit,
    });
  } catch {
    return errorResponse(
      "database_unavailable",
      503
    );
  }
        }
  
