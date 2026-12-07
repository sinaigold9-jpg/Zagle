import { d1First } from "./d1.js";

/**
 * Checks whether a user is a member of a conversation.
 * Returns the membership record, including joined_at,
 * or null when the user is not a member.
 *
 * Database errors are intentionally propagated so callers
 * can distinguish unavailable storage from denied access.
 */
export async function getConversationMembership(
  db,
  conversationId,
  userId
) {
  if (
    !db ||
    typeof conversationId !== "string" ||
    !conversationId ||
    typeof userId !== "string" ||
    !userId
  ) {
    return null;
  }

  return d1First(
    db,
    `SELECT
       conversation_id,
       user_id,
       role,
       joined_at
     FROM conversation_members
     WHERE conversation_id = ?
       AND user_id = ?
     LIMIT 1`,
    [conversationId, userId]
  );
}

/**
 * Checks whether a user belongs to a group.
 */
export async function isGroupMember(
  db,
  groupId,
  userId
) {
  return checkMembership(
    db,
    "group_members",
    "group_id",
    groupId,
    userId
  );
}

/**
 * Checks whether a user belongs to a room.
 */
export async function isRoomMember(
  db,
  roomId,
  userId
) {
  return checkMembership(
    db,
    "room_members",
    "room_id",
    roomId,
    userId
  );
}

/**
 * Checks whether a user belongs to a channel.
 */
export async function isChannelMember(
  db,
  channelId,
  userId
) {
  return checkMembership(
    db,
    "channel_members",
    "channel_id",
    channelId,
    userId
  );
}

/**
 * Checks whether a user belongs to a community.
 */
export async function isCommunityMember(
  db,
  communityId,
  userId
) {
  return checkMembership(
    db,
    "community_members",
    "community_id",
    communityId,
    userId
  );
}

/**
 * Shared membership checker.
 *
 * Table and column names are restricted to internal
 * constants. User-provided values are always bound.
 *
 * Returns false when membership does not exist.
 * Database errors propagate to the calling API handler.
 */
async function checkMembership(
  db,
  table,
  resourceColumn,
  resourceId,
  userId
) {
  if (
    !db ||
    typeof resourceId !== "string" ||
    !resourceId ||
    typeof userId !== "string" ||
    !userId
  ) {
    return false;
  }

  const allowedTables = new Set([
    "group_members",
    "room_members",
    "channel_members",
    "community_members",
  ]);

  const allowedColumns = new Set([
    "group_id",
    "room_id",
    "channel_id",
    "community_id",
  ]);

  if (
    !allowedTables.has(table) ||
    !allowedColumns.has(resourceColumn)
  ) {
    return false;
  }

  const membership = await d1First(
    db,
    `SELECT 1 AS allowed
     FROM ${table}
     WHERE ${resourceColumn} = ?
       AND user_id = ?
     LIMIT 1`,
    [resourceId, userId]
  );

  return membership?.allowed === 1;
}
