const DEFAULT_BODY_LIMIT = 64 * 1024;
const DEFAULT_ID_LIMIT = 128;

export function isValidIdentifier(
  value,
  maxLength = DEFAULT_ID_LIMIT
) {
  return (
    typeof value === "string" &&
    value.length > 0 &&
    value.length <= maxLength &&
    value.trim() === value &&
    !/[\u0000-\u001F\u007F]/.test(value)
  );
}

export function parseBoundedInteger(
  value,
  {
    defaultValue = undefined,
    min = 1,
    max = 100,
  } = {}
) {
  if (value === null || value === undefined) {
    if (defaultValue !== undefined) {
      return {
        ok: true,
        value: defaultValue,
      };
    }

    return {
      ok: false,
      error: "missing_integer",
    };
  }

  const text = String(value);

  if (!/^\d+$/.test(text)) {
    return {
      ok: false,
      error: "invalid_integer",
    };
  }

  const number = Number(text);

  if (
    !Number.isSafeInteger(number) ||
    number < min ||
    number > max
  ) {
    return {
      ok: false,
      error: "integer_out_of_range",
    };
  }

  return {
    ok: true,
    value: number,
  };
}

export async function parseJsonObject(
  request,
  maxBytes = DEFAULT_BODY_LIMIT
) {
  const contentLength = request.headers.get(
    "Content-Length"
  );

  if (contentLength !== null) {
    if (!/^\d+$/.test(contentLength)) {
      return {
        ok: false,
        error: "invalid_content_length",
        status: 400,
      };
    }

    if (Number(contentLength) > maxBytes) {
      return {
        ok: false,
        error: "payload_too_large",
        status: 413,
      };
    }
  }

  const contentType = request.headers.get(
    "Content-Type"
  );

  if (
    !contentType ||
    !/^application\/json(?:\s*;|$)/i.test(contentType)
  ) {
    return {
      ok: false,
      error: "unsupported_media_type",
      status: 415,
    };
  }

  let text;

  try {
    text = await request.text();
  } catch {
    return {
      ok: false,
      error: "invalid_request_body",
      status: 400,
    };
  }

  if (
    new TextEncoder().encode(text).byteLength >
    maxBytes
  ) {
    return {
      ok: false,
      error: "payload_too_large",
      status: 413,
    };
  }

  let value;

  try {
    value = JSON.parse(text);
  } catch {
    return {
      ok: false,
      error: "invalid_json",
      status: 400,
    };
  }

  if (
    value === null ||
    typeof value !== "object" ||
    Array.isArray(value)
  ) {
    return {
      ok: false,
      error: "json_object_required",
      status: 400,
    };
  }

  return {
    ok: true,
    value,
  };
}

export function getQueryParameter(
  url,
  name,
  {
    required = false,
    maxLength = 256,
  } = {}
) {
  const value = url.searchParams.get(name);

  if (value === null) {
    return required
      ? {
          ok: false,
          error: "missing_query_parameter",
        }
      : {
          ok: true,
          value: null,
        };
  }

  if (
    value.length > maxLength ||
    value.trim() !== value ||
    /[\u0000-\u001F\u007F]/.test(value)
  ) {
    return {
      ok: false,
      error: "invalid_query_parameter",
    };
  }

  if (required && value.length === 0) {
    return {
      ok: false,
      error: "missing_query_parameter",
    };
  }

  return {
    ok: true,
    value,
  };
}
  
