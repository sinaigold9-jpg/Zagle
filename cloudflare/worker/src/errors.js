const DEFAULT_HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  "Cache-Control": "no-store",
  "X-Content-Type-Options": "nosniff",
};

export function jsonResponse(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      ...DEFAULT_HEADERS,
      ...extraHeaders,
    },
  });
}

export function errorResponse(code, status = 500, details = undefined) {
  const body = { error: code };

  if (details !== undefined) {
    body.details = details;
  }

  return jsonResponse(body, status);
}

export const Errors = {
  badRequest: (code = "bad_request") =>
    errorResponse(code, 400),

  unauthorized: (code = "unauthorized") =>
    errorResponse(code, 401),

  forbidden: (code = "forbidden") =>
    errorResponse(code, 403),

  notFound: (code = "not_found") =>
    errorResponse(code, 404),

  conflict: (code = "conflict") =>
    errorResponse(code, 409),

  payloadTooLarge: (code = "payload_too_large") =>
    errorResponse(code, 413),

  tooManyRequests: (code = "too_many_requests") =>
    errorResponse(code, 429),

  serviceUnavailable: (code = "service_unavailable") =>
    errorResponse(code, 503),

  internal: () =>
    errorResponse("internal_server_error", 500),
};
                 
