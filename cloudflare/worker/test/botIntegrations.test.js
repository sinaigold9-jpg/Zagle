import test from "node:test";
import assert from "node:assert/strict";

import {
  createBotIntegrationSecret,
  revokeBotIntegrationSecret,
  linkBotConversation,
  unlinkBotConversation,
  receiveBotIntegrationReply,
} from "../src/botIntegrations.js";

function makeRequest({
  method = "POST",
  url = "https://zagle.test/v1/bots/test-bot",
  headers = {},
  body,
} = {}) {
  return new Request(url, {
    method,
    headers,
    ...(body === undefined ? {} : { body }),
  });
}

function makeUnauthenticatedEnv() {
  return {
    DB: {
      prepare() {
        throw new Error("Database must not be queried without credentials");
      },
    },
  };
}

test("linkBotConversation rejects malformed encoded conversation IDs", async () => {
  const response = await linkBotConversation(
    makeRequest(),
    {},
    "test-bot",
    "%"
  );

  assert.equal(response.status, 400);
});

test("linkBotConversation rejects empty conversation IDs", async () => {
  const response = await linkBotConversation(
    makeRequest(),
    {},
    "test-bot",
    ""
  );

  assert.equal(response.status, 400);
});

test("createBotIntegrationSecret rejects unauthenticated requests", async () => {
  const response = await createBotIntegrationSecret(
    makeRequest(),
    {},
    "test-bot"
  );

  assert.equal(response.status, 401);
});

test("revokeBotIntegrationSecret rejects unauthenticated requests", async () => {
  const response = await revokeBotIntegrationSecret(
    makeRequest(),
    {},
    "test-bot"
  );

  assert.equal(response.status, 401);
});

test("unlinkBotConversation rejects unauthenticated requests", async () => {
  const response = await unlinkBotConversation(
    makeRequest(),
    {},
    "test-bot",
    encodeURIComponent("conversation-123")
  );

  assert.equal(response.status, 401);
});

test("receiveBotIntegrationReply rejects requests without integration credentials", async () => {
  const response = await receiveBotIntegrationReply(
    makeRequest({
      headers: {
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        conversation_id: "conversation-123",
        body: "Test reply",
        idempotency_key: "test-key-001",
      }),
    }),
    makeUnauthenticatedEnv()
  );

  assert.equal(response.status, 401);
});
