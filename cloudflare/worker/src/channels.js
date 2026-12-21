import { authenticateSupabaseUser } from "./auth.js";
import { d1All, d1First, d1Run, getD1 } from "./d1.js";
import { Errors, jsonResponse } from "./errors.js";
import { parseJsonObject, isValidIdentifier } from "./validation.js";

async function channelMembership(db, channelId, userId) {
  return d1First(
    db,
    `SELECT role FROM channel_members
     WHERE channel_id = ? AND user_id = ?
     LIMIT 1`,
    [channelId, userId]
  );
}

async function canView(db, channelId, userId) {
  const channel = await d1First(
    db,
    `SELECT id, owner_id, is_private FROM channels WHERE id = ? LIMIT 1`,
    [channelId]
  );

  if (!channel) return null;
  if (!channel.is_private) return channel;

  const member = await channelMembership(db, channelId, userId);
  if (channel.owner_id === userId || member) return channel;
  return null;
}

async function canPublish(db, channelId, userId) {
  const member = await channelMembership(db, channelId, userId);
  return member && (member.role === "owner" || member.role === "admin");
}

export async function listPublicChannels(request, env) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const channels = await d1All(
      db,
      `SELECT id, title, description, owner_id, is_private, avatar_url, created_at
       FROM channels
       WHERE is_private = 0
       ORDER BY created_at DESC
       LIMIT 100`
    );
    return jsonResponse({ channels });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function createChannelInvite(request, env, channelId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(channelId)) return Errors.badRequest("invalid_channel_id");
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  try {
    const channel = await d1First(
      db,
      `SELECT id, is_private FROM channels WHERE id = ? LIMIT 1`,
      [channelId]
    );
    if (!channel) return Errors.notFound("channel_not_found");
    if (!channel.is_private) return Errors.badRequest("invite_requires_private_channel");
    const member = await channelMembership(db, channelId, auth.user.id);
    if (!member || member.role !== "owner") {
      return Errors.forbidden("channel_invite_denied");
    }
    const token = crypto.randomUUID().replaceAll("-", "") +
      crypto.randomUUID().replaceAll("-", "");
    await d1Run(
      db,
      `INSERT INTO channel_invites
       (id, channel_id, token, created_by)
       VALUES (?, ?, ?, ?)`,
      [crypto.randomUUID(), channelId, token, auth.user.id]
    );
    return jsonResponse({ token }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function redeemChannelInvite(request, env) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  const parsed = await parseJsonObject(request, 1024);
  if (!parsed.ok) return Errors.badRequest(parsed.error);
  const token = parsed.value.token;
  if (typeof token !== "string" || token.length < 20 || token.length > 128) {
    return Errors.badRequest("invalid_invite");
  }
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  try {
    const invite = await d1First(
      db,
      `SELECT id, channel_id, expires_at, used_at, revoked_at
       FROM channel_invites
       WHERE token = ? LIMIT 1`,
      [token]
    );
    if (
      !invite ||
      invite.used_at ||
      invite.revoked_at ||
      (invite.expires_at && Date.parse(invite.expires_at) <= Date.now())
    ) {
      return Errors.notFound("invite_invalid");
    }
    await db.batch([
      db.prepare(
        `INSERT INTO channel_members
         (id, channel_id, user_id, role)
         VALUES (?, ?, ?, 'subscriber')
         ON CONFLICT(channel_id, user_id) DO NOTHING`
      ).bind(crypto.randomUUID(), invite.channel_id, auth.user.id),
      db.prepare(
        `UPDATE channel_invites SET used_at = ? WHERE id = ?`
      ).bind(new Date().toISOString(), invite.id),
    ]);
    return jsonResponse({ channelId: invite.channel_id });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function listMyChannels(request, env) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const channels = await d1All(
      db,
      `SELECT c.id, c.title, c.description, c.owner_id, c.is_private,
              c.avatar_url, c.created_at, cm.role
       FROM channel_members cm
       JOIN channels c ON c.id = cm.channel_id
       WHERE cm.user_id = ?
       ORDER BY cm.joined_at DESC`,
      [auth.user.id]
    );
    return jsonResponse({ channels });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function createChannel(request, env) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  const parsed = await parseJsonObject(request, 64 * 1024);
  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const title = typeof parsed.value.title === "string"
    ? parsed.value.title.trim()
    : "";
  const description = typeof parsed.value.description === "string"
    ? parsed.value.description.trim()
    : "";
  const isPrivate = parsed.value.isPrivate === true ||
    parsed.value.is_private === true;

  if (title.length < 2 || title.length > 80) {
    return Errors.badRequest("invalid_channel_name");
  }
  if (description.length > 500) {
    return Errors.badRequest("invalid_channel_description");
  }

  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  const id = crypto.randomUUID();
  const now = new Date().toISOString();

  try {
    await db.batch([
      db.prepare(
        `INSERT INTO channels
         (id, title, description, owner_id, is_private, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)`
      ).bind(id, title, description, auth.user.id,
        isPrivate ? 1 : 0, now, now),
      db.prepare(
        `INSERT INTO channel_members
         (id, channel_id, user_id, role, created_at, joined_at, updated_at)
         VALUES (?, ?, ?, 'owner', ?, ?, ?)`
      ).bind(crypto.randomUUID(), id, auth.user.id, now, now, now),
    ]);
    return jsonResponse({
      id,
      title,
      description,
      owner_id: auth.user.id,
      is_private: isPrivate,
    }, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function followChannel(request, env, channelId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(channelId)) return Errors.badRequest("invalid_channel_id");
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const channel = await d1First(
      db,
      `SELECT id, is_private FROM channels WHERE id = ? LIMIT 1`,
      [channelId]
    );
    if (!channel) return Errors.notFound("channel_not_found");
    if (channel.is_private) return Errors.forbidden("channel_requires_invitation");

    await d1Run(
      db,
      `INSERT INTO channel_members
       (id, channel_id, user_id, role)
       VALUES (?, ?, ?, 'subscriber')
       ON CONFLICT(channel_id, user_id) DO NOTHING`,
      [crypto.randomUUID(), channelId, auth.user.id]
    );
    return jsonResponse({ followed: true });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function unfollowChannel(request, env, channelId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(channelId)) return Errors.badRequest("invalid_channel_id");
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const member = await channelMembership(db, channelId, auth.user.id);
    if (!member) return Errors.notFound("membership_not_found");
    if (member.role === "owner") {
      return Errors.forbidden("owner_cannot_leave_channel");
    }
    await d1Run(
      db,
      `DELETE FROM channel_members WHERE channel_id = ? AND user_id = ?`,
      [channelId, auth.user.id]
    );
    return jsonResponse({ followed: false });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function listChannelPosts(request, env, channelId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(channelId)) return Errors.badRequest("invalid_channel_id");
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const channel = await canView(db, channelId, auth.user.id);
    if (!channel) return Errors.notFound("channel_not_found");
    const posts = await d1All(
      db,
      `SELECT p.*,
              (SELECT json_group_array(json_object(
                 'id', a.id, 'media_id', a.media_id, 'name', a.name,
                 'mime_type', a.mime_type, 'size_bytes', a.size_bytes
               )) FROM channel_post_attachments a WHERE a.post_id = p.id) AS attachments
       FROM channel_posts p
       WHERE p.channel_id = ?
       ORDER BY CASE WHEN p.pinned_at IS NULL THEN 1 ELSE 0 END,
                p.pinned_at DESC,
                p.created_at DESC`,
      [channelId]
    );
    return jsonResponse({ posts });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function publishChannelPost(request, env, channelId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(channelId)) return Errors.badRequest("invalid_channel_id");
  const parsed = await parseJsonObject(request, 64 * 1024);
  if (!parsed.ok) {
    return parsed.status === 413
      ? Errors.payloadTooLarge(parsed.error)
      : Errors.badRequest(parsed.error);
  }

  const body = typeof parsed.value.body === "string"
    ? parsed.value.body.trim()
    : "";
  const attachments = Array.isArray(parsed.value.attachments)
    ? parsed.value.attachments
    : [];
  const poll = parsed.value.poll && typeof parsed.value.poll === "object"
    ? parsed.value.poll
    : null;

  if (!body && attachments.length === 0 && !poll) {
    return Errors.badRequest("post_empty");
  }
  if (body.length > 5000) return Errors.badRequest("post_too_long");

  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  try {
    if (!(await canPublish(db, channelId, auth.user.id))) {
      return Errors.forbidden("channel_publish_denied");
    }

    const postId = crypto.randomUUID();
    const now = new Date().toISOString();
    const postType = poll ? "poll"
      : attachments.length > 0
        ? "media"
        : "text";
    await d1Run(
      db,
      `INSERT INTO channel_posts
       (id, channel_id, author_id, body, post_type, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [postId, channelId, auth.user.id, body, postType, now, now]
    );

    for (const attachment of attachments.slice(0, 10)) {
      if (
        typeof attachment.media_id !== "string" ||
        !isValidIdentifier(attachment.media_id) ||
        typeof attachment.name !== "string" ||
        attachment.name.length > 180
      ) {
        return Errors.badRequest("invalid_attachment");
      }
      await d1Run(
        db,
        `INSERT INTO channel_post_attachments
         (id, post_id, channel_id, media_id, name, mime_type, size_bytes)
         VALUES (?, ?, ?, ?, ?, ?, ?)`,
        [
          crypto.randomUUID(),
          postId,
          channelId,
          attachment.media_id,
          attachment.name,
          typeof attachment.mime_type === "string"
            ? attachment.mime_type
            : null,
          Number.isSafeInteger(attachment.size_bytes)
            ? attachment.size_bytes
            : 0,
        ]
      );
    }

    if (poll) {
      const question = typeof poll.question === "string"
        ? poll.question.trim()
        : "";
      const options = Array.isArray(poll.options)
        ? poll.options.map((v) => typeof v === "string" ? v.trim() : "")
          .filter(Boolean)
        : [];
      if (question.length < 1 || question.length > 500 ||
          options.length < 2 || options.length > 10 ||
          options.some((option) => option.length > 200)) {
        return Errors.badRequest("invalid_poll");
      }
      const pollId = crypto.randomUUID();
      await d1Run(
        db,
        `INSERT INTO channel_polls
         (id, post_id, channel_id, question, allow_change)
         VALUES (?, ?, ?, ?, ?)`,
        [pollId, postId, channelId, question,
          poll.allowChange === true ? 1 : 0]
      );
      for (let i = 0; i < options.length; i++) {
        await d1Run(
          db,
          `INSERT INTO channel_poll_options
           (id, poll_id, text, position)
           VALUES (?, ?, ?, ?)`,
          [crypto.randomUUID(), pollId, options[i], i]
        );
      }
    }

    const post = await d1First(
      db,
      `SELECT * FROM channel_posts WHERE id = ? LIMIT 1`,
      [postId]
    );
    return jsonResponse(post, 201);
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function setChannelPostPinned(request, env, postId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(postId)) return Errors.badRequest("invalid_post_id");
  const parsed = await parseJsonObject(request, 1024);
  if (!parsed.ok) return Errors.badRequest(parsed.error);
  if (typeof parsed.value.pinned !== "boolean") {
    return Errors.badRequest("invalid_pinned");
  }
  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");

  try {
    const post = await d1First(
      db,
      `SELECT id, channel_id FROM channel_posts WHERE id = ? LIMIT 1`,
      [postId]
    );
    if (!post) return Errors.notFound("post_not_found");
    const member = await channelMembership(db, post.channel_id, auth.user.id);
    if (!member ||
        (member.role !== "owner" && member.role !== "admin")) {
      return Errors.forbidden("channel_pin_denied");
    }
    await d1Run(
      db,
      `UPDATE channel_posts
       SET pinned_at = ?, updated_at = ?
       WHERE id = ?`,
      [
        parsed.value.pinned
          ? new Date().toISOString()
          : null,
        new Date().toISOString(),
        postId,
      ]
    );
    return jsonResponse({ pinned: parsed.value.pinned });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function voteChannelPoll(request, env, pollId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(pollId)) return Errors.badRequest("invalid_poll_id");
  const parsed = await parseJsonObject(request, 1024);
  if (!parsed.ok) return Errors.badRequest(parsed.error);
  const optionId = parsed.value.optionId || parsed.value.option_id;
  if (!isValidIdentifier(optionId)) return Errors.badRequest("invalid_option_id");

  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  try {
    const poll = await d1First(
      db,
      `SELECT id, channel_id, allow_change, ends_at
       FROM channel_polls WHERE id = ? LIMIT 1`,
      [pollId]
    );
    if (!poll) return Errors.notFound("poll_not_found");
    if (!(await canView(db, poll.channel_id, auth.user.id))) {
      return Errors.notFound("poll_not_found");
    }
    if (poll.ends_at && Date.parse(poll.ends_at) <= Date.now()) {
      return Errors.forbidden("poll_closed");
    }
    const option = await d1First(
      db,
      `SELECT id FROM channel_poll_options WHERE id = ? AND poll_id = ? LIMIT 1`,
      [optionId, pollId]
    );
    if (!option) return Errors.badRequest("invalid_option");

    if (poll.allow_change) {
      await d1Run(
        db,
        `INSERT INTO channel_poll_votes
         (id, poll_id, option_id, user_id)
         VALUES (?, ?, ?, ?)
         ON CONFLICT(poll_id, user_id)
         DO UPDATE SET option_id = excluded.option_id,
                       created_at = strftime('%Y-%m-%dT%H:%M:%fZ', 'now')`,
        [crypto.randomUUID(), pollId, optionId, auth.user.id]
      );
    } else {
      await d1Run(
        db,
        `INSERT INTO channel_poll_votes
         (id, poll_id, option_id, user_id)
         VALUES (?, ?, ?, ?)
         ON CONFLICT(poll_id, user_id) DO NOTHING`,
        [crypto.randomUUID(), pollId, optionId, auth.user.id]
      );
    }
    return jsonResponse({ voted: true });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}

export async function reactChannelPost(request, env, postId) {
  const auth = await authenticateSupabaseUser(request, env);
  if (!auth.ok) return auth.response;
  if (!isValidIdentifier(postId)) return Errors.badRequest("invalid_post_id");
  const parsed = await parseJsonObject(request, 1024);
  if (!parsed.ok) return Errors.badRequest(parsed.error);
  const emoji = parsed.value.emoji;
  if (!["👍", "❤️", "😂", "😮", "😢", "🎉"].includes(emoji)) {
    return Errors.badRequest("invalid_reaction");
  }
  const active = parsed.value.active !== false;

  const db = getD1(env);
  if (!db) return Errors.serviceUnavailable("database_not_configured");
  try {
    const post = await d1First(
      db,
      `SELECT id, channel_id FROM channel_posts WHERE id = ? LIMIT 1`,
      [postId]
    );
    if (!post || !(await canView(db, post.channel_id, auth.user.id))) {
      return Errors.notFound("post_not_found");
    }
    if (active) {
      await d1Run(
        db,
        `INSERT INTO channel_post_reactions
         (id, post_id, channel_id, user_id, emoji)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(post_id, user_id, emoji) DO NOTHING`,
        [crypto.randomUUID(), postId, post.channel_id, auth.user.id, emoji]
      );
    } else {
      await d1Run(
        db,
        `DELETE FROM channel_post_reactions
         WHERE post_id = ? AND channel_id = ? AND user_id = ? AND emoji = ?`,
        [postId, post.channel_id, auth.user.id, emoji]
      );
    }
    return jsonResponse({ active });
  } catch {
    return Errors.serviceUnavailable("database_unavailable");
  }
}
