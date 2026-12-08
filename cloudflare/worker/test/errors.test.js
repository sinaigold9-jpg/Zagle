import test from "node:test";
import assert from "node:assert/strict";

import {
  jsonResponse,
  errorResponse,
  Errors,
} from "../src/errors.js";

test("jsonResponse returns JSON with the requested status", async () => {
  const response = jsonResponse(
    { success: true },
    201,
  );

  assert.equal(response.status, 201);
  assert.match(
    response.headers.get("Content-Type"),
    /application\/json/i,
  );
  assert.deepEqual(
    await response.json(),
    { success: true },
  );
});

test("jsonResponse disables caching", () => {
  const response = jsonResponse({ ok: true });

  assert.equal(
    response.headers.get("Cache-Control"),
    "no-store",
  );
  assert.equal(
    response.headers.get("X-Content-Type-Options"),
    "nosniff",
  );
});

test("errorResponse returns the error code", async () => {
  const response = errorResponse(
    "invalid_request",
    400,
  );

  assert.equal(response.status, 400);
  assert.deepEqual(
    await response.json(),
    { error: "invalid_request" },
  );
});

test("errorResponse includes details when provided", async () => {
  const response = errorResponse(
    "validation_failed",
    400,
    { field: "message" },
  );

  assert.deepEqual(
    await response.json(),
    {
      error: "validation_failed",
      details: { field: "message" },
    },
  );
});

test("Errors helpers use the expected HTTP statuses", () => {
  const cases = [
    [Errors.badRequest(), 400],
    [Errors.unauthorized(), 401],
    [Errors.forbidden(), 403],
    [Errors.notFound(), 404],
    [Errors.conflict(), 409],
    [Errors.payloadTooLarge(), 413],
    [Errors.tooManyRequests(), 429],
    [Errors.serviceUnavailable(), 503],
    [Errors.internal(), 500],
  ];

  for (const [response, expectedStatus] of cases) {
    assert.equal(response.status, expectedStatus);
  }
});

test("Errors helpers accept custom error codes", async () => {
  const response = Errors.notFound(
    "conversation_not_found",
  );

  assert.equal(response.status, 404);
  assert.deepEqual(
    await response.json(),
    { error: "conversation_not_found" },
  );
});
  
