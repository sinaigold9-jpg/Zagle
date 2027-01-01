import { authenticateSupabaseUser } from "./auth.js";
import { checkD1, d1All, getD1 } from "./d1.js";
import { listConversations } from "./conversations.js";
import { createConversation } from "./createConversation.js";
import { sendConversationMessage } from "./messages.js";
import { getConversationMembership } from "./permissions.js";
import { Errors, jsonResponse } from "./errors.js";
import { isValidIdentifier } from "./validation.js";
import {
  createMediaDownloadUrl,
  createMediaUploadUrl,
} from "./media.js";
import {
  createBot,
  listMyBots,
  getBot,
  updateBot,
} from "./bots.js";
import {
  createBotIntegrationSecret,
  revokeBotIntegrationSecret,
  linkBotConversation,
  unlinkBotConversation,
  receiveBotIntegrationReply,
} from "./botIntegrations.js";
import { deliverDueBotWebhookEvents } from "./botWebhookDelivery.js";
import {
  createChannel,
  createChannelInvite,
  followChannel,
  listChannelPosts,
  listMyChannels,
  listPublicChannels,
  redeemChannelInvite,
  publishChannelPost,
  reactChannelPost,
  setChannelPostPinned,
  unfollowChannel,
  voteChannelPoll,
} from "./channels.js";

import {
  getDeepLinkResource,
  getDeepLinkPosts,
  getDeepLinkPost,
  getDeepLinkProfile,
  getDeepLinkBot,
} from "./deepLinks.js";

function withDeepLinkCors(response) {
  const headers = new Headers(response.headers);

  headers.set(
    "Access-Control-Allow-Origin",
    "https://zagle.pages.dev"
  );
  headers.set("Access-Control-Allow-Methods", "GET, OPTIONS");
  headers.set("Access-Control-Allow-Headers", "Accept");
  headers.set("Vary", "Origin");

  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const method = request.method.toUpperCase();
    const path = url.pathname;

    try {
            if (path.startsWith("/v1/deep-links/")) {
        if (method === "OPTIONS") {
          return withDeepLinkCors(
            new Response(null, { status: 204 })
          );
        }

        if (method !== "GET") {
          return withDeepLinkCors(
            Errors.notFound("route_not_found")
          );
        }

        const profileMatch = path.match(
          /^\/v1\/deep-links\/profile\/([^/]+)$/
        );

        if (profileMatch) {
          return withDeepLinkCors(
            await getDeepLinkProfile(
              request,
              env,
              profileMatch[1]
            )
          );
        }

        const botMatch = path.match(
          /^\/v1\/deep-links\/bot\/([^/]+)$/
        );

        if (botMatch) {
          return withDeepLinkCors(
            await getDeepLinkBot(
              request,
              env,
              botMatch[1]
            )
          );
        }
              
        const postMatch = path.match(
          /^\/v1\/deep-links\/post\/([^/]+)$/
        );

        if (postMatch) {
          return withDeepLinkCors(
            await getDeepLinkPost(
              request,
              env,
              postMatch[1]
            )
          );
        }

        const channelPostsMatch = path.match(
          /^\/v1\/deep-links\/channel\/([^/]+)\/posts$/
        );

        if (channelPostsMatch) {
          return withDeepLinkCors(
            await getDeepLinkPosts(
              request,
              env,
              channelPostsMatch[1]
            )
          );
        }

        const resourceMatch = path.match(
          /^\/v1\/deep-links\/(group|channel)\/([^/]+)$/
        );

        if (resourceMatch) {
          return withDeepLinkCors(
            await getDeepLinkResource(
              request,
              env,
              resourceMatch[1],
              resourceMatch[2]
            )
          );
        }

        return withDeepLinkCors(
          Errors.notFound("route_not_found")
        );
            }
      if (method === "GET" && path === "/health") {
        return jsonResponse({
          status: "ok",
          service: "zagle-api",
        });
      }

      if (method === "GET" && path === "/ready") {
        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

        const result = await checkD1(db);

        if (!result) {
          return Errors.serviceUnavailable(
            "database_unavailable"
          );
        }

        return jsonResponse({
          status: "ready",
          database: "ok",
        });
      }

      if (method === "GET" && path === "/v1/channels/public") {
        return await listPublicChannels(request, env);
      }

      if (method === "GET" && path === "/v1/channels") {
        return await listMyChannels(request, env);
      }

      if (method === "POST" && path === "/v1/channels") {
        return await createChannel(request, env);
      }

      const channelInviteMatch = path.match(
        /^\/v1\/channels\/([^/]+)\/invites$/
      );
      if (channelInviteMatch && method === "POST") {
        return await createChannelInvite(
          request, env, channelInviteMatch[1]
        );
      }

      if (
        method === "POST" &&
        path === "/v1/channel-invites/redeem"
      ) {
        return await redeemChannelInvite(request, env);
      }

      const channelFollowMatch = path.match(
        /^\/v1\/channels\/([^/]+)\/follow$/
      );
      if (channelFollowMatch && method === "POST") {
        return await followChannel(
          request, env, channelFollowMatch[1]
        );
      }
      if (channelFollowMatch && method === "DELETE") {
        return await unfollowChannel(
          request, env, channelFollowMatch[1]
        );
      }

      const channelPostsMatch = path.match(
        /^\/v1\/channels\/([^/]+)\/posts$/
      );
      if (channelPostsMatch && method === "GET") {
        return await listChannelPosts(
          request, env, channelPostsMatch[1]
        );
      }
      if (channelPostsMatch && method === "POST") {
        return await publishChannelPost(
          request, env, channelPostsMatch[1]
        );
      }

      const pinMatch = path.match(
        /^\/v1\/channel-posts\/([^/]+)\/pin$/
      );
      if (pinMatch && method === "PUT") {
        return await setChannelPostPinned(
          request, env, pinMatch[1]
        );
      }

      const reactionMatch = path.match(
        /^\/v1\/channel-posts\/([^/]+)\/reaction$/
      );
      if (reactionMatch && method === "PUT") {
        return await reactChannelPost(
          request, env, reactionMatch[1]
        );
      }

      const pollVoteMatch = path.match(
        /^\/v1\/channel-polls\/([^/]+)\/vote$/
      );
      if (pollVoteMatch && method === "POST") {
        return await voteChannelPoll(
          request, env, pollVoteMatch[1]
        );
      }

      /*
       * External bot integration replies.
       * Authentication uses the bot integration secret,
       * not the user's Supabase access token.
       */
      if (method === "POST" && path === "/v1/bot-replies") {
        return await receiveBotIntegrationReply(request, env);
      }

      // Create a bot owned by the authenticated user.
      if (method === "POST" && path === "/v1/bots") {
        return await createBot(request, env);
      }

      // List the authenticated user's bots.
      // This must precede the generic bot ID route.
      if (method === "GET" && path === "/v1/bots/mine") {
        return await listMyBots(request, env);
      }

      /*
       * Create or revoke an external integration secret.
       */
      const botSecretMatch = path.match(
        /^\/v1\/bots\/([^/]+)\/integration-secret$/
      );

      if (botSecretMatch && method === "POST") {
        return await createBotIntegrationSecret(
          request,
          env,
          botSecretMatch[1]
        );
      }

      if (botSecretMatch && method === "DELETE") {
        return await revokeBotIntegrationSecret(
          request,
          env,
          botSecretMatch[1]
        );
      }

      /*
       * Link or unlink an owned bot to a conversation.
       */
      const botConversationMatch = path.match(
        /^\/v1\/bots\/([^/]+)\/conversations\/([^/]+)$/
      );

      if (botConversationMatch && method === "PUT") {
        return await linkBotConversation(
          request,
          env,
          botConversationMatch[1],
          botConversationMatch[2]
        );
      }

      if (botConversationMatch && method === "DELETE") {
        return await unlinkBotConversation(
          request,
          env,
          botConversationMatch[1],
          botConversationMatch[2]
        );
      }

      // Create a temporary, signed Backblaze B2 upload URL.
      if (
        method === "POST" &&
        path === "/v1/media/upload-url"
      ) {
        return await createMediaUploadUrl(request, env);
      }

      // Create a temporary, signed download URL for a media object.
      const mediaDownloadMatch = path.match(
        /^\/v1\/media\/([^/]+)\/download-url$/
      );

      if (method === "GET" && mediaDownloadMatch) {
        const mediaId = mediaDownloadMatch[1];

        if (!isValidIdentifier(mediaId)) {
          return Errors.badRequest("invalid_media_id");
        }

        return await createMediaDownloadUrl(
          request,
          env,
          mediaId
        );
      }

      // Existing conversation routes.
      if (method === "GET" && path === "/v1/conversations") {
        return await listConversations(request, env, url);
      }

      if (
        method === "POST" &&
        path === "/v1/conversations"
      ) {
        return await createConversation(request, env);
      }

      const messageMatch = path.match(
        /^\/v1\/conversations\/([^/]+)\/messages$/
      );

      if (messageMatch && method === "POST") {
        const conversationId = messageMatch[1];

        if (!isValidIdentifier(conversationId)) {
          return Errors.badRequest(
            "invalid_conversation_id"
          );
        }

        return await sendConversationMessage(
          request,
          env,
          conversationId
        );
      }

      // Get details for a single bot.
      const botMatch = path.match(
        /^\/v1\/bots\/([^/]+)$/
      );

      if (botMatch && method === "GET") {
        return await getBot(
          request,
          env,
          botMatch[1]
        );
      }

      // Update a bot owned by the authenticated user.
      if (botMatch && method === "PATCH") {
        return await updateBot(
          request,
          env,
          botMatch[1]
        );
      }

      const conversationMatch = path.match(
        /^\/v1\/conversations\/([^/]+)$/
      );

      if (conversationMatch && method === "GET") {
        const conversationId = conversationMatch[1];

        if (!isValidIdentifier(conversationId)) {
          return Errors.badRequest(
            "invalid_conversation_id"
          );
        }

        const auth = await authenticateSupabaseUser(
          request,
          env
        );

        if (!auth.ok) {
          return auth.response;
        }

        const db = getD1(env);

        if (!db) {
          return Errors.serviceUnavailable(
            "database_not_configured"
          );
        }

        const membership = await getConversationMembership(
          db,
          conversationId,
          auth.user.id
        );

        if (!membership) {
          return Errors.notFound(
            "conversation_not_found"
          );
        }

        const conversation = await db
          .prepare(
            `SELECT id, title, is_direct, created_at
             FROM conversations
             WHERE id = ?`
          )
          .bind(conversationId)
          .first();

        if (!conversation) {
          return Errors.notFound(
            "conversation_not_found"
          );
        }

        const members = await d1All(
          db
            .prepare(
              `SELECT user_id, role, created_at, joined_at
               FROM conversation_members
               WHERE conversation_id = ?
               ORDER BY created_at ASC`
            )
            .bind(conversationId)
        );

        return jsonResponse({
          conversation,
          members,
        });
      }

      return Errors.notFound("route_not_found");
    } catch {
      return Errors.internal("internal_error");
    }
  },

  /*
   * Deliver queued external-bot webhooks on the scheduled
   * trigger configured in wrangler.toml.
   */
  async scheduled(controller, env, ctx) {
    const delivery = deliverDueBotWebhookEvents(env).catch(
      () => null
    );

    if (ctx && typeof ctx.waitUntil === "function") {
      ctx.waitUntil(delivery);
    } else {
      await delivery;
    }
  },
};
          
