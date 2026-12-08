import { Errors, jsonResponse } from "./errors.js";

export async function authenticateSupabaseUser(
  request,
  env
) {
  const authorization =
    request.headers.get("Authorization") || "";

  const match = authorization.match(
    /^Bearer\s+(\S+)$/i
  );

  if (!match) {
    return {
      ok: false,
      response: Errors.unauthorized("unauthorized"),
    };
  }

  if (
    !env.SUPABASE_URL ||
    !env.SUPABASE_ANON_KEY
  ) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "server_not_configured"
      ),
    };
  }

  let supabaseUrl;

  try {
    supabaseUrl = new URL(env.SUPABASE_URL);
  } catch {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "server_not_configured"
      ),
    };
  }

  if (
    supabaseUrl.protocol !== "https:" ||
    supabaseUrl.username ||
    supabaseUrl.password
  ) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "server_not_configured"
      ),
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

    if (
      response.status === 401 ||
      response.status === 403
    ) {
      return {
        ok: false,
        response: Errors.unauthorized(
          "invalid_session"
        ),
      };
    }

    if (!response.ok) {
      return {
        ok: false,
        response: jsonResponse(
          { error: "authentication_unavailable" },
          502
        ),
      };
    }

    let user;

    try {
      user = await response.json();
    } catch {
      return {
        ok: false,
        response: jsonResponse(
          { error: "authentication_unavailable" },
          502
        ),
      };
    }

    if (
      !user ||
      typeof user.id !== "string" ||
      user.id.length === 0
    ) {
      return {
        ok: false,
        response: Errors.unauthorized(
          "invalid_session"
        ),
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
      response: jsonResponse(
        { error: "authentication_unavailable" },
        502
      ),
    };
  }
      }
