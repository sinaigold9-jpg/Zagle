# Zagle API Contract — Version 1

Status: Proposed specification  
API prefix: `/v1`  
Backend: Cloudflare Workers  
Database: Cloudflare D1  
Media storage: Cloudflare R2  
Authentication: Supabase Auth

## 1. Purpose

This document defines the intended API contract for the Zagle application.

The contract must be checked against the existing Android repositories, Worker implementation, D1 schema, and migration files before implementation.

Existing functionality must not be removed or silently changed.

## 2. Architecture Rules

- Android uses Supabase Auth for sign-in, session management, and obtaining access tokens.
- Android sends authenticated API requests to the Cloudflare Worker.
- The Worker validates Supabase access tokens before processing protected requests.
- D1 stores application data and media metadata.
- R2 stores media objects.
- Media file bytes must never be uploaded to Supabase Storage.
- Media file bytes must never pass through the Worker.
- Android uploads and downloads media directly to R2 using short-lived signed URLs issued by the Worker.
- R2 credentials and signing secrets must remain server-side.
- Google Drive backup is a separate future feature.

## 3. Authentication

Protected endpoints require:

`Authorization: Bearer <supabase_access_token>`

The Worker must validate the token against the configured Supabase Auth service.

Required server-side configuration:

- `SUPABASE_URL`
- `SUPABASE_ANON_KEY`
- R2 bucket binding
- D1 database binding

Secrets must not be committed to source control or embedded in the Android application.

Authentication failure must return `401 Unauthorized`.

A valid identity without the required resource permissions must return `403 Forbidden`, unless returning `404 Not Found` is safer to avoid exposing resource existence.

## 4. Health and Identity

### GET /health

Returns basic Worker health information. This endpoint must not expose secrets or sensitive infrastructure details.

### GET /v1/me

Returns the authenticated user's identity.

### GET /v1/db/ready

Checks D1 availability. The response must not expose database credentials or internal data.

## 5. Conversations and Messages

### GET /v1/conversations

Lists conversations accessible to the authenticated user.

### POST /v1/conversations

Creates a conversation after validating the request and membership rules.

### GET /v1/conversations/{id}/messages

Lists messages only if the authenticated user has permission to access the conversation.

### POST /v1/conversations/{id}/messages

Creates a message after validating membership, message content, and any attachment references.

### PATCH /v1/messages/{id}/status

Updates an allowed message status after validating ownership or the relevant conversation permissions.

## 6. Groups

### GET /v1/groups

Lists groups accessible to the authenticated user.

### POST /v1/groups

Creates a group and its initial membership consistently.

### GET /v1/groups/{id}/members

Lists members only when the caller has permission.

### POST /v1/groups/{id}/members

Adds a member only when the caller has permission to manage membership.

## 7. Rooms

### GET /v1/rooms

Lists rooms accessible to the authenticated user.

### POST /v1/rooms

Creates a room after validating the request.

### POST /v1/rooms/{id}/join

Joins a room according to its access rules.

### GET /v1/rooms/{id}/members

Lists authorized room membership.

### GET /v1/rooms/{id}/messages

Lists room messages only for authorized users.

### POST /v1/rooms/{id}/messages

Creates a room message after validating membership and content.

## 8. Channels

### GET /v1/channels/public

Lists public channels according to the application's visibility rules.

### GET /v1/channels

Lists channels available to the authenticated user.

### POST /v1/channels

Creates a channel after validating the request.

### POST /v1/channels/{id}/follow

Follows a channel according to its access rules.

### GET /v1/channels/{id}/posts

Lists posts the caller is allowed to view.

### POST /v1/channels/{id}/posts

Publishes a post only when the caller has publishing permission.

### POST /v1/channels/{id}/invites

Creates an invitation only when the caller has permission.

### POST /v1/channel-invites/redeem

Validates and redeems an invitation according to its expiration, usage, and membership rules.

## 9. Communities

### GET /v1/communities

Lists communities accessible to the authenticated user.

### POST /v1/communities

Creates a community after validating the request.

### POST /v1/communities/{id}/groups

Links a group to a community after validating permissions and relationships.

### POST /v1/communities/{id}/channels

Links a channel to a community after validating permissions and relationships.

### GET /v1/communities/{id}/groups

Lists linked groups when the caller is authorized.

### GET /v1/communities/{id}/channels

Lists linked channels when the caller is authorized.

## 10. Media Upload and Download

### POST /v1/media/upload-url

Authenticates the user and validates the requested upload metadata.

The Worker must:

1. Validate the user's identity and permission.
2. Validate the declared file size, MIME type, and allowed media category.
3. Generate a unique object key.
4. Create a short-lived signed upload URL for R2.
5. Return the URL, an opaque upload identifier, and required upload headers.

The endpoint must not accept the media file bytes.

### Direct upload

Android uploads the file bytes directly to R2 using the signed URL.

The file must not be uploaded to Supabase Storage or proxied through the Worker.

Signed URLs must be short-lived and restricted to the intended object and operation.

### POST /v1/media/complete

After a successful R2 upload, Android calls this endpoint.

The Worker verifies that the uploaded object exists and matches the expected upload metadata before recording or finalizing its D1 metadata.

The completion operation must be safe to retry and must not create duplicate media records.

### GET /v1/media/{id}/download-url

Checks access permissions before issuing a short-lived signed R2 download URL.

Private media must not be accessible merely by guessing an object key or media ID.

### DELETE /v1/media/{id}

Checks authorization, removes the R2 object, and updates the D1 metadata consistently.

Failed deletion must be recorded for retry. The API must not report successful physical deletion when the R2 object remains.

## 11. Media Retention

Media objects must not remain in R2 longer than 30 days under the applicable retention policy.

The system must:

- Record creation and expiration timestamps in D1.
- Run a scheduled cleanup process.
- Delete expired objects from R2, not only their D1 records.
- Remove or update metadata after confirmed object deletion.
- Retry transient failures with bounded exponential backoff.
- Record persistent failures for monitoring and later retry.
- Make cleanup idempotent so repeated runs are safe.

The implementation must define how active uploads, interrupted uploads, and failed deletions are handled.

## 12. Profiles

### GET /v1/profile

Returns the authenticated user's permitted profile data.

### PATCH /v1/profile

Updates only supported profile fields after validating input and ownership.

## 13. Explore

### GET /v1/explore/search?q={query}

Searches supported public or accessible application resources.

### GET /v1/explore/suggestions

Returns suggestions permitted by the application's rules.

### GET /v1/explore/ads

Returns eligible public advertisement data if this feature is supported by the existing schema and application.

## 14. Notifications

### GET /v1/notifications

Lists notifications belonging to the authenticated user.

### PATCH /v1/notifications/{id}/read

Marks an authorized notification as read.

### GET /v1/notification-preferences

Returns the user's notification preferences.

### PUT /v1/notification-preferences

Validates and updates supported notification preferences.

## 15. Privacy and Sessions

### GET /v1/privacy-settings

Returns the authenticated user's privacy settings.

### PUT /v1/privacy-settings

Validates and updates supported privacy settings.

### GET /v1/sessions

Returns only session information that the backend can securely and accurately provide.

### PATCH /v1/sessions/{id}/revoke

Revokes a session only when supported by the authentication architecture and authorized for the caller.

Supabase Auth session revocation must use supported Supabase mechanisms. The Worker must not pretend that deleting a D1 row revokes an Auth session.

## 16. Request Validation and Responses

- Validate path parameters, query parameters, and request bodies.
- Apply reasonable request-size limits.
- Use parameterized SQL statements.
- Enforce authorization on every protected resource.
- Use pagination for collection endpoints.
- Apply explicit maximum page sizes.
- Return consistent JSON error responses.
- Do not expose stack traces, SQL details, tokens, or secrets.
- Use appropriate HTTP status codes, including `400`, `401`, `403`, `404`, `409`, `413`, `429`, and `500` where applicable.
- Use transactions or equivalent consistency measures for related database changes when supported.
- Protect state-changing operations against duplicate retries where necessary.

The exact response schemas, field names, pagination format, and validation limits must be documented before the corresponding endpoints are implemented.

## 17. CORS and Security

- Configure CORS for the actual supported application clients.
- Handle `OPTIONS` preflight requests correctly.
- Never treat CORS as authentication or authorization.
- Never trust a user ID supplied in a request body as proof of identity.
- Derive the authenticated user identity from the validated access token.
- Verify resource membership and permissions server-side.
- Rate-limit sensitive and abuse-prone endpoints where practical.
- Avoid logging access tokens, signed URLs, or sensitive user content.

## 18. Database Compatibility

Before implementing each endpoint, compare its expected data with the current D1 schema and migration history.

Do not assume a column, relationship, constraint, or index exists until verified.

Any required schema changes must be added as new migration files rather than silently rewriting an already-applied migration.

Review foreign keys, indexes, uniqueness constraints, ownership, membership rules, timestamps, and deletion behavior.

## 19. Android Migration

Android repositories currently using Supabase REST must be migrated incrementally.

For each repository:

1. Inspect the complete current implementation and its callers.
2. Define the matching Worker request and response schema.
3. Implement and test the endpoint.
4. Update the Android repository to use the Worker.
5. Preserve existing UI behavior and error handling.
6. Verify that no application data operation unintentionally continues through direct Supabase REST calls.
7. Verify media uploads use direct-to-R2 signed URLs.

Supabase Auth remains responsible for authentication.

## 20. Implementation Order

1. Verify and document the current repository and schema.
2. Finalize API request and response schemas.
3. Implement and test authentication and shared Worker utilities.
4. Implement endpoints incrementally with authorization checks.
5. Implement direct-to-R2 media upload, completion, download, deletion, and scheduled cleanup.
6. Update Android repositories incrementally.
7. Run automated tests and GitHub Actions.
8. Verify the end-to-end application flow before release.

## 21. Important Status Note

This document is a proposed contract, not proof that every endpoint exists.

The existing Worker and Android code must be inspected before implementation. Do not claim an endpoint, permission check, cleanup job, or R2 operation is complete until its code and tests verify that behavior.
