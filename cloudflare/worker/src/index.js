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
          "Access-Control-Allow-Methods": "GET, POST, PATCH, DELETE, OPTIONS",
          "Access-Control-Allow-Headers": "Authorization, Content-Type",
          "Access-Control-Max-Age": "86400",
        },
      });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      return json({
        service: "zagle-api",
        status: "ok",
      });
    }

    if (url.pathname === "/v1/me" && request.method === "GET") {
      const authorization = request.headers.get("Authorization") || "";
      const match = authorization.match(/^Bearer\s+(.+)$/i);

      if (!match) {
        return json({ error: "unauthorized" }, 401);
      }

      if (!env.SUPABASE_URL || !env.SUPABASE_ANON_KEY) {
        return json({ error: "server_not_configured" }, 503);
      }

      let supabaseUrl;

      try {
        supabaseUrl = new URL(env.SUPABASE_URL);
      } catch {
        return json({ error: "server_not_configured" }, 503);
      }

      if (supabaseUrl.protocol !== "https:") {
        return json({ error: "server_not_configured" }, 503);
      }

      try {
        const response = await fetch(
          new URL("/auth/v1/user", supabaseUrl.origin),
          {
            method: "GET",
            headers: {
              apikey: env.SUPABASE_ANON_KEY,
              Authorization: `Bearer ${match[1]}`,
            },
          }
        );

        if (response.status === 401 || response.status === 403) {
          return json({ error: "invalid_session" }, 401);
        }

        if (!response.ok) {
          return json({ error: "authentication_unavailable" }, 502);
        }

        const user = await response.json();

        if (!user || typeof user.id !== "string" || !user.id) {
          return json({ error: "invalid_session" }, 401);
        }

        return json({
          authenticated: true,
          user_id: user.id,
        });
      } catch {
        return json({ error: "authentication_unavailable" }, 502);
      }
    }

    return json({ error: "not_found" }, 404);
  },
};
    
