import test from "node:test";
import assert from "node:assert/strict";

import {
  isValidIdentifier,
  parseBoundedInteger,
  parseJsonObject,
  getQueryParameter,
} from "../src/validation.js";

test("isValidIdentifier accepts valid identifiers", () => {
  assert.equal(isValidIdentifier("user-123"), true);
  assert.equal(isValidIdentifier("conversation_123"), true);
});

test("isValidIdentifier rejects empty, padded and unsafe values", () => {
  assert.equal(isValidIdentifier(""), false);
  assert.equal(isValidIdentifier(" user "), false);
  assert.equal(isValidIdentifier("user\n123"), false);
  assert.equal(isValidIdentifier("x".repeat(129)), false);
});

test("parseBoundedInteger parses values inside the range", () => {
  assert.deepEqual(
    parseBoundedInteger("25", { min: 1, max: 100 }),
    { ok: true, value: 25 },
  );
});

test("parseBoundedInteger supports a default value", () => {
  assert.deepEqual(
    parseBoundedInteger(null, {
      defaultValue: 50,
      min: 1,
      max: 100,
    }),
    { ok: true, value: 50 },
  );
});

test("parseBoundedInteger rejects invalid and out-of-range values", () => {
  assert.equal(
    parseBoundedInteger("abc").error,
    "invalid_integer",
  );

  assert.equal(
    parseBoundedInteger("0", { min: 1, max: 100 }).error,
    "integer_out_of_range",
  );

  assert.equal(
    parseBoundedInteger("101", { min: 1, max: 100 }).error,
    "integer_out_of_range",
  );
});

test("parseJsonObject accepts a JSON object", async () => {
  const request = new Request("https://example.test", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ message: "hello" }),
  });

  assert.deepEqual(
    await parseJsonObject(request),
    { ok: true, value: { message: "hello" } },
  );
});

test("parseJsonObject rejects non-object JSON", async () => {
  const request = new Request("https://example.test", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(["not", "an", "object"]),
  });

  const result = await parseJsonObject(request);

  assert.equal(result.ok, false);
  assert.equal(result.error, "json_object_required");
});

test("parseJsonObject rejects malformed JSON", async () => {
  const request = new Request("https://example.test", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: "{invalid",
  });

  const result = await parseJsonObject(request);

  assert.equal(result.ok, false);
  assert.equal(result.error, "invalid_json");
});

test("parseJsonObject rejects unsupported content types", async () => {
  const request = new Request("https://example.test", {
    method: "POST",
    headers: { "Content-Type": "text/plain" },
    body: "hello",
  });

  const result = await parseJsonObject(request);

  assert.equal(result.ok, false);
  assert.equal(result.error, "unsupported_media_type");
  assert.equal(result.status, 415);
});

test("getQueryParameter reads valid query parameters", () => {
  const url = new URL(
    "https://example.test/?limit=25",
  );

  assert.deepEqual(
    getQueryParameter(url, "limit"),
    { ok: true, value: "25" },
  );
});

test("getQueryParameter reports missing required parameters", () => {
  const url = new URL("https://example.test/");

  assert.deepEqual(
    getQueryParameter(url, "cursor", { required: true }),
    { ok: false, error: "missing_query_parameter" },
  );
});

test("getQueryParameter rejects whitespace-padded values", () => {
  const url = new URL(
    "https://example.test/?cursor=%20abc%20",
  );

  assert.deepEqual(
    getQueryParameter(url, "cursor"),
    { ok: false, error: "invalid_query_parameter" },
  );
});
      
