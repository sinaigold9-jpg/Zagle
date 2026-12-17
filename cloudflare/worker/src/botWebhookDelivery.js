const MAX_EVENTS_PER_RUN = 20;
const MAX_ATTEMPTS = 8;
const REQUEST_TIMEOUT_MS = 8000;
const LEASE_SECONDS = 120;
const MAX_RESPONSE_BODY_BYTES = 1024;

function getAllowedHosts(env) {
  const value = env?.BOT_WEBHOOK_ALLOWED_HOSTS;

  if (typeof value !== "string" || !value.trim()) {
    return new Set();
  }

  return new Set(
    value
      .split(",")
      .map((host) => host.trim().toLowerCase())
      .filter(Boolean)
  );
}

function validateWebhookUrl(value, allowedHosts) {
  if (typeof value !== "string" || value.length > 2048) {
    return null;
  }

  let url;

  try {
    url = new URL(value);
  } catch {
    return null;
  }

  const hostname = url.hostname.toLowerCase();

  if (
    url.protocol !== "https:" ||
    url.username ||
    url.password ||
    url.port && url.port !== "443" ||
    url.hash ||
    !hostname ||
    hostname === "localhost" ||
    hostname.endsWith(".localhost") ||
    hostname.endsWith(".local") ||
    hostname.endsWith(".internal") ||
    hostname.endsWith(".test") ||
    hostname.endsWith(".invalid") ||
    hostname.endsWith(".example") ||
    hostname.includes(":") ||
    /^\d{1,3}(?:\.\d{1,3}){3}$/.test(hostname) ||
    !allowedHosts.has(hostname)
  ) {
    return null;
  }

  return url;
}

function hexToBytes(hex) {
  if (
    typeof hex !== "string" ||
    !/^[a-f0-9]{64}$/i.test(hex)
  ) {
    throw new Error("invalid_signing_key");
  }

  const bytes = new Uint8Array(hex.length / 2);

  for (let i = 0; i < bytes.length; i++) {
    bytes[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }

  return bytes;
}

function toHex(bytes) {
  return Array.from(bytes, (byte) =>
    byte.toString(16).padStart(2, "0")
  ).join("");
}

async function signPayload(secretHash, payload) {
  const key = await crypto.subtle.importKey(
    "raw",
    hexToBytes(secretHash),
    {
      name: "HMAC",
      hash: "SHA-256"
    },
    false,
    ["sign"]
  );

  const signature = await crypto.subtle.sign(
    "HMAC",
    key,
    new TextEncoder().encode(payload)
  );

  return toHex(new Uint8Array(signature));
}

function retryDelaySeconds(attempt) {
  return Math.min(
    3600,
    15 * (2 ** Math.max(0, attempt - 1))
  );
}

async function claimEvent(db, eventId) {
  return db.prepare(
    `UPDATE bot_webhook_events
     SET attempt_count = attempt_count + 1,
         next_attempt_at = strftime(
           '%Y-%m-%dT%H:%M:%fZ',
           'now',
           '+${LEASE_SECONDS} seconds'
         )
     WHERE id = ?
       AND status = 'pending'
       AND (
         next_attempt_at IS NULL
         OR next_attempt_at <= strftime(
           '%Y-%m-%dT%H:%M:%fZ',
           'now'
         )
       )
     RETURNING attempt_count`
  ).bind(eventId).first();
}

async function recordFailure(db, event, attempt, reason) {
  const exhausted = attempt >= MAX_ATTEMPTS;
  const delay = retryDelaySeconds(attempt);

  await db.prepare(
    `UPDATE bot_webhook_events
     SET status = ?,
         next_attempt_at = CASE
           WHEN ? = 1 THEN NULL
           ELSE strftime(
             '%Y-%m-%dT%H:%M:%fZ',
             'now',
             ?
           )
         END,
         last_error = ?
     WHERE id = ?
       AND status = 'pending'`
  ).bind(
    exhausted ? "failed" : "pending",
    exhausted ? 1 : 0,
    `+${delay} seconds`,
    String(reason).slice(0, 300),
    event.id
  ).run();
}

async function deliverEvent(db, env, event, allowedHosts) {
  const url = validateWebhookUrl(
    event.integration_endpoint,
    allowedHosts
  );

  if (!url) {
    await db.prepare(
      `UPDATE bot_webhook_events
       SET status = 'failed',
           next_attempt_at = NULL,
           last_error = ?
       WHERE id = ?
         AND status = 'pending'`
    ).bind(
      "webhook_url_not_allowed",
      event.id
    ).run();

    return "failed";
  }

  /*
   * The stored integration secret is a SHA-256 hash.
   * The external server can derive the same key from its raw secret.
   * The raw secret is never stored or sent in webhook headers.
   */
  const credential = await db.prepare(
    `SELECT secret_hash
     FROM bot_integration_secrets
     WHERE bot_id = ?
       AND revoked_at IS NULL
     ORDER BY created_at DESC
     LIMIT 1`
  ).bind(event.bot_id).first();

  if (!credential?.secret_hash) {
    await db.prepare(
      `UPDATE bot_webhook_events
       SET status = 'failed',
           next_attempt_at = NULL,
           last_error = 'active_integration_secret_missing'
       WHERE id = ?
         AND status = 'pending'`
    ).bind(event.id).run();

    return "failed";
  }

  const payload = event.payload_json;
  const timestamp = String(Math.floor(Date.now() / 1000));
  const signature = await signPayload(
    credential.secret_hash,
    `${timestamp}.${payload}`
  );

  const controller = new AbortController();
  const timeout = setTimeout(
    () => controller.abort(),
    REQUEST_TIMEOUT_MS
  );

  let response;

  try {
    response = await fetch(url.href, {
      method: "POST",
      redirect: "manual",
      signal: controller.signal,
      headers: {
        "Content-Type": "application/json",
        "User-Agent": "Zagle-Bot-Webhook/1.0",
        "X-Zagle-Event-Id": event.id,
        "X-Zagle-Event": event.event_type,
        "X-Zagle-Timestamp": timestamp,
        "X-Zagle-Signature": `sha256=${signature}`
      },
      body: payload
    });
  } catch (error) {
    await recordFailure(
      db,
      event,
      event.attempt_count,
      error?.name === "AbortError"
        ? "webhook_timeout"
        : "webhook_network_error"
    );

    return "retry";
  } finally {
    clearTimeout(timeout);
  }

  /*
   * Do not follow redirects: a redirect could bypass URL validation.
   * Read only a tiny response fragment, never an unbounded body.
   */
  try {
    if (response.body) {
      const reader = response.body.getReader();
      const chunk = await reader.read();

      if (chunk.value?.byteLength > MAX_RESPONSE_BODY_BYTES) {
        await reader.cancel();
      } else {
        await reader.cancel();
      }
    }
  } catch {
    // Response status remains authoritative.
  }

  if (response.status >= 200 && response.status < 300) {
    await db.prepare(
      `UPDATE bot_webhook_events
       SET status = 'delivered',
           delivered_at = strftime(
             '%Y-%m-%dT%H:%M:%fZ',
             'now'
           ),
           next_attempt_at = NULL,
           last_error = NULL
       WHERE id = ?
         AND status = 'pending'`
    ).bind(event.id).run();

    return "delivered";
  }

  await recordFailure(
    db,
    event,
    event.attempt_count,
    `webhook_http_${response.status}`
  );

  return "retry";
}

/**
 * Internal worker function.
 * It must be invoked by a trusted scheduled handler,
 * not exposed as a public unauthenticated HTTP route.
 */
export async function deliverDueBotWebhookEvents(env) {
  const db = env?.DB;

  if (!db || typeof db.prepare !== "function") {
    throw new Error("database_not_configured");
  }

  const allowedHosts = getAllowedHosts(env);

  if (allowedHosts.size === 0) {
    return {
      processed: 0,
      delivered: 0,
      retried: 0,
      failed: 0,
      skipped: true,
      reason: "webhook_host_allowlist_not_configured"
    };
  }

  const result = await db.prepare(
    `SELECT
       e.id,
       e.bot_id,
       e.event_type,
       e.payload_json,
       e.attempt_count,
       b.integration_endpoint
     FROM bot_webhook_events e
     JOIN bots b ON b.id = e.bot_id
     WHERE e.status = 'pending'
       AND (
         e.next_attempt_at IS NULL
         OR e.next_attempt_at <= strftime(
           '%Y-%m-%dT%H:%M:%fZ',
           'now'
         )
       )
       AND b.integration_enabled = 1
       AND b.is_system = 0
     ORDER BY e.created_at ASC
     LIMIT ?`
  ).bind(MAX_EVENTS_PER_RUN).all();

  const summary = {
    processed: 0,
    delivered: 0,
    retried: 0,
    failed: 0,
    skipped: false
  };

  for (const event of result.results || []) {
    let claim;

    try {
      claim = await claimEvent(db, event.id);
    } catch {
      summary.failed++;
      continue;
    }

    if (!claim) {
      continue;
    }

    summary.processed++;

    const claimedEvent = {
      ...event,
      attempt_count: Number(claim.attempt_count)
    };

    try {
      const outcome = await deliverEvent(
        db,
        env,
        claimedEvent,
        allowedHosts
      );

      if (outcome === "delivered") {
        summary.delivered++;
      } else if (outcome === "failed") {
        summary.failed++;
      } else {
        summary.retried++;
      }
    } catch {
      try {
        await recordFailure(
          db,
          claimedEvent,
          claimedEvent.attempt_count,
          "webhook_delivery_error"
        );
      } catch {
        // The lease expires and allows a later run to retry.
      }

      summary.retried++;
    }
  }

  return summary;
    }
  
