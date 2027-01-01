import {
  d1All,
  d1First,
  getD1,
} from "./d1.js";

import {
  Errors,
  jsonResponse,
} from "./errors.js";

import {
  isValidIdentifier,
} from "./validation.js";

function decodeId(value) {
  try {
    const decoded = decodeURIComponent(value);
    return isValidIdentifier(decoded) ? decoded : null;
  } catch {
    return null;
  }
}

function getResourceTable(kind) {
  if (kind === "group") return "groups";
  if (kind === "channel") return "channels";
  return null;
}

export async function getDeepLinkResource(
  request,
  env,
  kind,
  encodedId
) {
  const table = getResourceTable(kind);

  if (!table) {
    return Errors.badRequest("invalid_resource_type");
  }

  const id = decodeId(encodedId);

  if (!id) {
    return Errors.badRequest("invalid_resource_id");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const resource = await d1First(
      db,
      `SELECT
         id,
         title,
         description,
         avatar_url,
         created_at,
         is_private
       FROM ${table}
       WHERE id = ?
       LIMIT 1`,
      [id]
    );

    if (!resource || resource.is_private) {
      return Errors.notFound("resource_not_found");
    }

    delete resource.is_private;

    return jsonResponse({
      [kind]: resource,
    });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
}

export async function getDeepLinkPosts(
  request,
  env,
  encodedChannelId
) {
  const channelId = decodeId(encodedChannelId);

  if (!channelId) {
    return Errors.badRequest("invalid_channel_id");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const channel = await d1First(
      db,
      `SELECT
         id,
         title,
         description,
         avatar_url,
         created_at
       FROM channels
       WHERE id = ?
         AND is_private = 0
       LIMIT 1`,
      [channelId]
    );

    if (!channel) {
      return Errors.notFound("channel_not_found");
    }

    const posts = await d1All(
      db,
      `SELECT
         id,
         body,
         post_type,
         created_at
       FROM channel_posts
       WHERE channel_id = ?
       ORDER BY
         CASE WHEN pinned_at IS NULL THEN 1 ELSE 0 END,
         pinned_at DESC,
         created_at DESC
       LIMIT 20`,
      [channelId]
    );

    return jsonResponse({
      channel,
      posts,
    });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
}

export async function getDeepLinkPost(
  request,
  env,
  encodedPostId
) {
  const postId = decodeId(encodedPostId);

  if (!postId) {
    return Errors.badRequest("invalid_post_id");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const result = await d1First(
      db,
      `SELECT
         p.id,
         p.body,
         p.post_type,
         p.created_at,
         c.id AS channel_id,
         c.title AS channel_title,
         c.avatar_url AS channel_avatar_url
       FROM channel_posts p
       INNER JOIN channels c
         ON c.id = p.channel_id
       WHERE p.id = ?
         AND c.is_private = 0
       LIMIT 1`,
      [postId]
    );

    if (!result) {
      return Errors.notFound("post_not_found");
    }

    const post = {
      id: result.id,
      body: result.body,
      post_type: result.post_type,
      created_at: result.created_at,
    };

    const channel = {
      id: result.channel_id,
      title: result.channel_title,
      avatar_url: result.channel_avatar_url,
    };

    return jsonResponse({
      post,
      channel,
    });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
}
    
export async function getDeepLinkProfile(
  request,
  env,
  encodedUsername
) {
  let username;

  try {
    username = decodeURIComponent(encodedUsername);
  } catch {
    return Errors.badRequest("invalid_username");
  }

  if (
    typeof username !== "string" ||
    !/^[a-zA-Z0-9_.]{1,32}$/.test(username)
  ) {
    return Errors.badRequest("invalid_username");
  }

  if (
    typeof env.SUPABASE_URL !== "string" ||
    !env.SUPABASE_URL.trim() ||
    typeof env.SUPABASE_PUBLISHABLE_KEY !== "string" ||
    !env.SUPABASE_PUBLISHABLE_KEY.trim()
  ) {
    return Errors.serviceUnavailable(
      "supabase_not_configured"
    );
  }

  try {
    const supabaseUrl = new URL(env.SUPABASE_URL.trim());

    const response = await fetch(
      new URL(
        "/rest/v1/rpc/get_public_profile_by_username",
        supabaseUrl.origin
      ),
      {
        method: "POST",
        headers: {
          apikey: env.SUPABASE_PUBLISHABLE_KEY.trim(),
          "Content-Type": "application/json",
          Accept: "application/json",
        },
        body: JSON.stringify({
          p_username: username,
        }),
      }
    );

    if (!response.ok) {
      return Errors.serviceUnavailable(
        "profile_lookup_failed"
      );
    }

    const profiles = await response.json();
    const profile = Array.isArray(profiles)
      ? profiles[0]
      : null;

    if (!profile) {
      return Errors.notFound("profile_not_found");
    }

    return jsonResponse({ profile });
  } catch {
    return Errors.serviceUnavailable(
      "profile_lookup_failed"
    );
  }
}

export async function getDeepLinkBot(
  request,
  env,
  encodedUsername
) {
  let username;

  try {
    username = decodeURIComponent(encodedUsername);
  } catch {
    return Errors.badRequest("invalid_bot_username");
  }

  if (
    typeof username !== "string" ||
    !/^[a-z][a-z0-9_.]{0,27}bot$/i.test(username)
  ) {
    return Errors.badRequest("invalid_bot_username");
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  try {
    const bot = await d1First(
      db,
      `SELECT
         id,
         name,
         username,
         description,
         image_url,
         is_system,
         created_at
       FROM bots
       WHERE username = ? COLLATE NOCASE
         AND is_public = 1
       LIMIT 1`,
      [username]
    );

    if (!bot) {
      return Errors.notFound("bot_not_found");
    }

    bot.is_system = Boolean(bot.is_system);

    return jsonResponse({ bot });
  } catch {
    return Errors.serviceUnavailable(
      "database_unavailable"
    );
  }
}
