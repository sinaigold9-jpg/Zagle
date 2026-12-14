import { Errors, jsonResponse } from "./errors.js";

export async function authenticateSupabaseUser(request, env) {
  const authorization = request.headers.get("Authorization") || "";
  const match = authorization.match(/^Bearer\s+(\S+)$/i);

  if (!match) {
    return {
      ok: false,
      response: Errors.unauthorized("unauthorized"),
    };
  }

  // Diagnostic 1: Verify that the required environment variables exist.
  if (
    typeof env.SUPABASE_URL !== "string" ||
    !env.SUPABASE_URL.trim()
  ) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "supabase_url_missing"
      ),
    };
  }

  if (
    typeof env.SUPABASE_ANON_KEY !== "string" ||
    !env.SUPABASE_ANON_KEY.trim()
  ) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "supabase_key_missing"
      ),
    };
  }

  const supabaseUrlValue = env.SUPABASE_URL.trim();
  const supabaseKey = env.SUPABASE_ANON_KEY.trim();

  // Diagnostic 2: Verify that the Supabase URL is valid.
  let supabaseUrl;

  try {
    supabaseUrl = new URL(supabaseUrlValue);
  } catch {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "supabase_url_invalid"
      ),
    };
  }

  if (
    supabaseUrl.protocol !== "https:" ||
    supabaseUrl.username ||
    supabaseUrl.password ||
    !supabaseUrl.hostname
  ) {
    return {
      ok: false,
      response: Errors.serviceUnavailable(
        "supabase_url_invalid"
      ),
    };
  }

  // Diagnostic 3: Verify the authenticated user with Supabase Auth.
  try {
    const response = await fetch(
      new URL("/auth/v1/user", supabaseUrl.origin),
      {
        method: "GET",
        headers: {
          apikey: supabaseKey,
          Authorization: `Bearer ${match[1]}`,
          Accept: "application/json",
        },
      }
    );

    if (response.status === 401 || response.status === 403) {
      return {
        ok: false,
        response: Errors.unauthorized("invalid_session"),
      };
    }

    if (!response.ok) {
      return {
        ok: false,
        response: jsonResponse(
          {
            error: "authentication_unavailable",
            details: "supabase_auth_http_error",
          },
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
          {
            error: "authentication_unavailable",
            details: "supabase_auth_invalid_response",
          },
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
        response: Errors.unauthorized("invalid_session"),
      };
    }

    return {
      ok: true,
      user: { id: user.id },
    };
  } catch {
    return {
      ok: false,
      response: jsonResponse(
        {
          error: "authentication_unavailable",
          details: "supabase_auth_network_error",
        },
        502
      ),
    };
  }
          }
