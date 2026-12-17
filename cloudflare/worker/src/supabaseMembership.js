// Conversation membership checks through Supabase.
//
// Chat conversations still live in Supabase, so the Worker asks Supabase
// using the CALLER'S OWN access token. Row-level security therefore decides
// what is visible, and every helper fails closed (null / "unavailable").

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isUuid(value) {
  return typeof value === "string" && UUID_PATTERN.test(value);
}

function getSupabaseOrigin(env) {
  if (
    typeof env?.SUPABASE_URL !== "string" ||
    typeof env?.SUPABASE_PUBLISHABLE_KEY !== "string" ||
    !env.SUPABASE_URL.trim() ||
    !env.SUPABASE_PUBLISHABLE_KEY.trim()
  ) {
    return null;
  }

  try {
    const url = new URL(env.SUPABASE_URL.trim());

    if (
      url.protocol !== "https:" ||
      url.username ||
      url.password
    ) {
      return null;
    }

    return url.origin;
  } catch {
    return null;
  }
}

async function selectMemberRows(env, authorization, params) {
  const origin = getSupabaseOrigin(env);

  if (
    !origin ||
    typeof authorization !== "string" ||
    !/^Bearer\s+\S+$/i.test(authorization)
  ) {
    return null;
  }

  try {
    const response = await fetch(
      `${origin}/rest/v1/conversation_members?${params.toString()}`,
      {
        method: "GET",
        headers: {
          apikey: env.SUPABASE_PUBLISHABLE_KEY.trim(),
          Authorization: authorization,
          Accept: "application/json",
        },
      }
    );

    if (!response.ok) {
      return null;
    }

    const rows = await response.json();

    return Array.isArray(rows) ? rows : null;
  } catch {
    return null;
  }
}

/**
 * Returns "ok", "denied" or "unavailable".
 * "unavailable" means Supabase could not answer, so access is refused.
 */
export async function checkConversationMembership(
  env,
  authorization,
  userId,
  conversationId
) {
  if (!isUuid(userId) || !isUuid(conversationId)) {
    return "denied";
  }

  const params = new URLSearchParams({
    select: "user_id,conversation_id",
    user_id: `eq.${userId}`,
    conversation_id: `eq.${conversationId}`,
    limit: "1",
  });

  const rows = await selectMemberRows(env, authorization, params);

  if (rows === null) {
    return "unavailable";
  }

  const row = rows[0];

  return row &&
    row.user_id === userId &&
    row.conversation_id === conversationId
    ? "ok"
    : "denied";
}

/**
 * Returns the caller's most recent conversation IDs, or null when
 * Supabase is unavailable. Used to find calls ringing for this user.
 */
export async function listMyConversationIds(
  env,
  authorization,
  userId,
  limit = 200
) {
  if (!isUuid(userId)) {
    return null;
  }

  const params = new URLSearchParams({
    select: "conversation_id",
    user_id: `eq.${userId}`,
    order: "created_at.desc",
    limit: String(limit),
  });

  const rows = await selectMemberRows(env, authorization, params);

  if (rows === null) {
    return null;
  }

  return rows
    .map((row) => row.conversation_id)
    .filter(isUuid);
}
