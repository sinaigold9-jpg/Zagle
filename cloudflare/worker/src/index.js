import { authenticateSupabaseUser } from "./auth.js";
import { checkD1, getD1 } from "./d1.js";

const json = (data, status = 200) =>
  new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });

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
        return json({
          ready: false,
          error: "database_not_configured",
        }, 503);
      }

      const ready = await checkD1(db);

      if (!ready) {
        return json({
          ready: false,
          error: "database_unavailable",
        }, 503);
      }

      return json({
        ready: true,
      });
    }

    return json({
      error: "not_found",
    }, 404);
  },
};
