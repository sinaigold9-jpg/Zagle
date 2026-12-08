# Zagle API Error Contract

Status: Proposed specification
Applies to: Cloudflare Worker API
API version: v1

## 1. Purpose

This document defines a consistent error response format for the Zagle API.

All API endpoints should use this contract unless a documented endpoint-specific requirement applies.

## 2. Standard Error Response

Return errors using this JSON structure:

{
  "error": "error_code",
  "message": "A safe, human-readable explanation."
}

The `message` field may be omitted when it is unnecessary.

Do not return stack traces, SQL statements, credentials, access tokens, or internal infrastructure details.

## 3. HTTP Status Codes

### 400 Bad Request

Use when the request is malformed or contains invalid parameters.

Suggested codes:

- `invalid_request`
- `invalid_path_parameter`
- `invalid_query_parameter`
- `invalid_limit`
- `invalid_request_body`
- `invalid_media_metadata`

### 401 Unauthorized

Use when authentication is missing or invalid.

Suggested codes:

- `unauthorized`
- `invalid_session`

### 403 Forbidden

Use when the authenticated user lacks permission to perform the operation.

Suggested codes:

- `forbidden`
- `membership_required`
- `insufficient_permissions`

### 404 Not Found

Use when the requested resource does not exist or its existence must not be disclosed to the caller.

Suggested codes:

- `not_found`
- `conversation_not_found`
- `message_not_found`
- `media_not_found`

### 409 Conflict

Use when the operation conflicts with the current resource state.

Suggested codes:

- `already_exists`
- `already_member`
- `invalid_resource_state`
- `duplicate_operation`

### 413 Content Too Large

Use when a request exceeds the configured size limit.

Suggested code:

- `request_too_large`

This limit applies to requests handled by the Worker. Media bytes must still be uploaded directly from Android to R2 rather than through the Worker.

### 415 Unsupported Media Type

Use when a request or upload declares an unsupported media type.

Suggested code:

- `unsupported_media_type`

### 429 Too Many Requests

Use when a rate limit is exceeded.

Suggested code:

- `rate_limited`

Include a `Retry-After` header when a reliable retry delay is available.

### 500 Internal Server Error

Use for unexpected server failures.

Suggested code:

- `internal_error`

Do not expose internal exception messages to clients.

### 502 Bad Gateway

Use when a required upstream service fails or returns an unusable response.

Suggested codes:

- `authentication_unavailable`
- `upstream_service_unavailable`

### 503 Service Unavailable

Use when a required dependency is unavailable or not configured.

Suggested codes:

- `server_not_configured`
- `database_not_configured`
- `database_unavailable`
- `storage_unavailable`

## 4. Authentication Errors

The Worker must distinguish invalid credentials from temporary authentication-service failures.

- Missing or invalid access token: `401`.
- Supabase Auth temporarily unavailable: `502`.
- Required server configuration missing: `503`.

Never accept a user ID supplied by the request as a substitute for validating the access token.

## 5. Authorization Errors

Every protected resource must be checked server-side.

The API must not rely on Android UI restrictions to enforce permissions.

When revealing whether a resource exists could expose private information, return `404` rather than disclosing its existence.

## 6. Database Errors

Database errors must be handled safely.

- Invalid client input must not be reported as a database outage.
- Missing database configuration must return `503`.
- Temporary database failures must return a safe server error.
- Internal SQL errors must not be included in the response.
- Database errors must not silently produce successful responses with fabricated or incomplete data.

Log only information necessary for diagnosis, without tokens or sensitive message content.

## 7. Media Errors

Media operations must follow the direct-to-R2 architecture.

Possible error codes:

- `invalid_media_metadata`
- `unsupported_media_type`
- `media_not_found`
- `media_access_denied`
- `upload_url_expired`
- `upload_verification_failed`
- `storage_unavailable`
- `media_deletion_pending`

The Worker must not claim an upload succeeded until completion has been verified.

The Worker must not claim an R2 object was physically deleted until deletion is confirmed.

A failed cleanup operation must remain eligible for retry.

## 8. CORS and HTTP Headers

API responses should use JSON content types where appropriate.

Responses should include:

- `Content-Type: application/json; charset=utf-8`
- `Cache-Control: no-store`
- `X-Content-Type-Options: nosniff`

CORS must be configured for the supported clients and must be applied consistently to successful and error responses.

CORS is not a substitute for authentication or authorization.

## 9. Client Handling

Android should handle errors predictably:

- `400`: correct the request.
- `401`: refresh or re-establish the authentication session using supported Supabase Auth behavior.
- `403`: explain that the action is not permitted.
- `404`: indicate that the resource is unavailable.
- `409`: refresh state or explain the conflict.
- `413` or `415`: explain the applicable request or file restriction.
- `429`: retry after the specified delay when appropriate.
- `5xx`: show a safe temporary-failure message and allow a controlled retry.

Do not retry non-idempotent operations blindly.

## 10. Implementation Requirements

Before applying this contract:

1. Inspect the current Worker response helpers.
2. Reuse existing helpers when possible.
3. Avoid introducing duplicate error utilities.
4. Update endpoints incrementally.
5. Add tests for status codes and response shapes.
6. Verify that errors do not expose secrets or internal details.

This document describes the intended behavior. It does not mean every error code is already implemented.
