export async function authenticateSupabaseUser(request, env) {
  const authorization = request.headers.get("Authorization") || "";
  const match = authorization.match(/^Bearer\s+(\S+)$/i);

  if (!match) {
    return {
      ok: false,
      response: unauthorized("unauthorized"),
    };
  }

  if (!env.SUPABASE_URL || !env.SUPABASE_ANON_KEY) {
    return {
      ok: false,
      response: json({ error: "server_not_configured" }, 503),
    };
  }

  let supabaseUrl;

  try {
    supabaseUrl = new URL(env.SUPABASE_URL);
  } catch {
    return {
      ok: false,
      response: json({ error: "server_not_configured" }, 503),
    };
  }

  if (supabaseUrl.protocol !== "https:") {
    return {
      ok: false,
      response: json({ error: "server_not_configured" }, 503),
    };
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
      return {
        ok: false,
        response: unauthorized("invalid_session"),
      };
    }

    if (!response.ok) {
      return {
        ok: false,
        response: json(
          { error: "authentication_unavailable" },
          502
        ),
      };
    }

    const user = await response.json();

    if (!user || typeof user.id !== "string" || !user.id) {
      return {
        ok: false,
        response: unauthorized("invalid_session"),
      };
    }

    return {
      ok: true,
      user: {
        id: user.id,
      },
    };
  } catch {
    return {
      ok: false,
      response: json(
        { error: "authentication_unavailable" },
        502
      ),
    };
  }
}

function unauthorized(error) {
  return json({ error }, 401);
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
                     }
