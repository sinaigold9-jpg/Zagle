import { authenticateSupabaseUser } from "./auth.js";
import {
  d1All,
  d1First,
  getD1,
} from "./d1.js";

import { Errors, jsonResponse } from "./errors.js";

import {
  isGroupMember,
  isChannelMember,
} from "./permissions.js";

import {
  isValidIdentifier,
  parseBoundedInteger,
} from "./validation.js";

const DEFAULT_LIMIT = 20;
const MAX_LIMIT = 50;

function decodeId(value) {
  try {
    const decoded = decodeURIComponent(value);
    return isValidIdentifier(decoded) ? decoded : null;
  } catch {
    return null;
  }
}

function isPrivateResource(value) {
  return value === true || value === 1 || value === "1";
}

async function optionalAuth(request, env) {
  const authorization =
    request.headers.get("Authorization");

  if (!authorization) {
    return {
      ok: true,
      user: null,
    };
  }

  const auth = await authenticateSupabaseUser(
    request,
    env
  );

  if (!auth.ok) {
    return {
      ok: false,
      response: auth.response,
    };
  }

  return {
    ok: true,
    user: auth.user,
  };
}

async function authorizeResource(
  request,
  env,
  db,
  resource,
  id
) {
  const auth = await optionalAuth(request, env);

  if (!auth.ok) {
    return auth;
  }

  if (!isPrivateResource(resource.is_private)) {
    return {
      ok: true,
      user: auth.user,
    };
  }

  if (!auth.user) {
    return {
      ok: false,
      response: Errors.unauthorized(
        "authentication_required"
      ),
    };
  }

  // The owner must retain access even if a separate
  // membership row is missing.
  if (resource.owner_id === auth.user.id) {
    return {
      ok: true,
      user: auth.user,
    };
  }

  const isMember =
    resource.kind === "group"
      ? await isGroupMember(
          db,
          id,
          auth.user.id
        )
      : await isChannelMember(
          db,
          id,
          auth.user.id
        );

  if (!isMember) {
    return {
      ok: false,
      response: Errors.notFound(
        "resource_not_found"
      ),
    };
  }

  return {
    ok: true,
    user: auth.user,
  };
}

function pagination(url) {
  const limit = parseBoundedInteger(
    url.searchParams.get("limit"),
    {
      defaultValue: DEFAULT_LIMIT,
      min: 1,
      max: MAX_LIMIT,
    }
  );

  const page = parseBoundedInteger(
    url.searchParams.get("page"),
    {
      defaultValue: 1,
      min: 1,
      max: 100000,
    }
  );

  if (!limit.ok || !page.ok) {
    return null;
  }

  return {
    limit: limit.value,
    offset: (page.value - 1) * limit.value,
  };
}

function getResourceTable(kind) {
  if (kind === "group") {
    return "groups";
  }

  if (kind === "channel") {
    return "channels";
  }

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
    return Errors.badRequest(
      "invalid_resource_type"
    );
  }

  const id = decodeId(encodedId);

  if (!id) {
    return Errors.badRequest(
      "invalid_resource_id"
    );
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  const resource = await d1First(
    db,
    `SELECT
       id,
       title,
       description,
       avatar_url,
       owner_id,
       is_private,
       created_at
     FROM ${table}
     WHERE id = ?
     LIMIT 1`,
    [id]
  );

  if (!resource) {
    return Errors.notFound(
      "resource_not_found"
    );
  }

  const access = await authorizeResource(
    request,
    env,
    db,
    {
      kind,
      owner_id: resource.owner_id,
      is_private: resource.is_private,
    },
    id
  );

  if (!access.ok) {
    return access.response;
  }

  return jsonResponse({
    [kind]: resource,
  });
}

export async function getDeepLinkPosts(
  request,
  env,
  kind,
  encodedId,
  encodedPostId = null
) {
  const resourceTable = getResourceTable(kind);

  if (!resourceTable) {
    return Errors.badRequest(
      "invalid_resource_type"
    );
  }

  const id = decodeId(encodedId);

  if (!id) {
    return Errors.badRequest(
      "invalid_resource_id"
    );
  }

  const postId =
    encodedPostId === null
      ? null
      : decodeId(encodedPostId);

  if (
    encodedPostId !== null &&
    !postId
  ) {
    return Errors.badRequest(
      "invalid_post_id"
    );
  }

  const db = getD1(env);

  if (!db) {
    return Errors.serviceUnavailable(
      "database_not_configured"
    );
  }

  const resource = await d1First(
    db,
    `SELECT
       id,
       owner_id,
       is_private
     FROM ${resourceTable}
     WHERE id = ?
     LIMIT 1`,
    [id]
  );

  if (!resource) {
    return Errors.notFound(
      "resource_not_found"
    );
  }

  const access = await authorizeResource(
    request,
    env,
    db,
    {
      kind,
      owner_id: resource.owner_id,
      is_private: resource.is_private,
    },
    id
  );

  if (!access.ok) {
    return access.response;
  }

  const postTable =
    kind === "group"
      ? "group_posts"
      : "channel_posts";

  const foreignKey =
    kind === "group"
      ? "group_id"
      : "channel_id";

  // Fetch one specific post.
  if (postId !== null) {
    const post = await d1First(
      db,
      `SELECT
         id,
         ${foreignKey},
         author_id,
         body,
         created_at
       FROM ${postTable}
       WHERE id = ?
         AND ${foreignKey} = ?
       LIMIT 1`,
      [postId, id]
    );

    if (!post) {
      return Errors.notFound(
        "post_not_found"
      );
    }

    return jsonResponse({
      post,
    });
  }

  // Fetch posts with pagination.
  const page = pagination(
    new URL(request.url)
  );

  if (!page) {
    return Errors.badRequest(
      "invalid_pagination"
    );
  }

  const posts = await d1All(
    db,
    `SELECT
       id,
       ${foreignKey},
       author_id,
       body,
       created_at
     FROM ${postTable}
     WHERE ${foreignKey} = ?
     ORDER BY created_at DESC, id DESC
     LIMIT ? OFFSET ?`,
    [
      id,
      page.limit,
      page.offset,
    ]
  );

  return jsonResponse({
    posts,
    pagination: {
      page:
        Math.floor(
          page.offset / page.limit
        ) + 1,
      limit: page.limit,
      has_more:
        posts.length === page.limit,
    },
  });
}
