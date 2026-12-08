import { authenticateSupabaseUser } from "./auth.js";
import {
  checkD1,
  d1All,
  getD1,
} from "./d1.js";
import { listConversations } from "./conversations.js";
import { sendConversationMessage } from "./messages.js";
import { getConversationMembership } from "./permissions.js";
import { Errors, jsonResponse } from "./errors.js";
import {
  isValidIdentifier,
  parseBoundedInteger,
} from "./validation.js";

const CORS_HEADERS = {
  "Access-Control-Allow-Methods": "GET, POST, PATCH, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Authorization, Content-Type",
  "Access-Control-Max-Age": "86400",
};

function withCors(response) {
  const headers = new Headers(response.headers);

  for (const [name, value] of Object.entries(CORS_HEADERS)) {
    headers.set(name, value);
  }

  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

export default {
  async fetch(request, env) {
    try {
      return withCors(await handleRequest(request, env));
    } catch {
      return withCors(Errors.internal());
    }
  },
};

async function handleRequest(request, env) {
  const url = new URL(request.url);

  if (request.method === "OPTIONS") {
    return new Response(null, {
      status: 204,
      headers: CORS_HEADERS,
    });
  }

  if (
    url.pathname === "/health" &&
    request.method === "GET"
  ) {
    return jsonResponse({
      service: "zagle-api",
      status: "ok",
    });
  }

  if (
    url.pathname === "/v1/me" &&
    request.method === "GET"
  ) {
    const auth = await authenticateSupabaseUser(request, env);

    if (!auth.ok) {
      return auth.response;
    }

    return jsonResponse({
      authenticated: true,
      user_id: auth.user.id,
    });
  }

  if (
    url.pathname === "/v1/db/ready" &&
    request.method === "GET"
  ) {
    const auth = await authenticateSupabaseUser(request, env);

    if (!auth.ok) {
      return auth.response;
    }

    const db = getD1(env);

    if (!db) {
      return Errors.serviceUnavailable(
        "database_not_configured"
      );
    }

    try {
      const ready = await checkD1(db);

      if (!ready) {
        return Errors.serviceUnavailable(
          "database_unavailable"
        );
      }

      return jsonResponse({ ready: true });
    } catch {
      return Errors.serviceUnavailable(
        "database_unavailable"
      );
    }
  }

  if (
    url.pathname === "/v1/conversations" &&
    request.method === "GET"
  ) {
    return listConversations(request, env, url);
  }

  const messagesMatch = url.pathname.match(
    /^\/v1\/conversations\/([^/]+)\/messages$/
  );

  if (messagesMatch && request.method === "GET") {
    return getConversationMessages(
      request,
      env,
      messagesMatch[1],
      url
    );
  }

  if (messagesMatch && request.method === "POST") {
    return sendConversationMessage(
      request,
      env,
      messagesMatch[1]
    );
  }

  return Errors.notFound("not_found");
}

async function getConversationMessages(
  request,
  env,
  encodedConversationId,
  url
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

  const parsedLimit = parseBoundedInteger(
    url.searchParams.get("limit"),
    {
      defaultValue: 50,
      min: 1,
      max: 100,
    }
  );

  if (!parsedLimit.ok) {
    return Errors.badRequest("invalid_limit");
  }

  const auth = await authenticateSupabaseUser(request, env);

  if (!auth.ok) {
    return auth.response;
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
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
        parsedLimit.value,
      ]
    );

    return jsonResponse({
      conversation_id: conversationId,
      messages,
      limit: parsedLimit.value,
    });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
}
