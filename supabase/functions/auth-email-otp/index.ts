import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function respond(
  status: number,
  data: Record<string, unknown>,
) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }

  if (req.method !== "POST") {
    return respond(405, { error: "method_not_allowed" });
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");

  if (!supabaseUrl || !anonKey || !serviceRoleKey) {
    return respond(500, { error: "server_configuration_error" });
  }

  let body: {
    email?: string;
    first_name?: string;
    last_name?: string;
    action?: string;
  };

  try {
    body = await req.json();
  } catch {
    return respond(400, { error: "invalid_json" });
  }

  const email = (body.email ?? "").trim().toLowerCase();
  const firstName = (body.first_name ?? "").trim();
  const lastName = (body.last_name ?? "").trim();
  const action = body.action ?? "send";

  if (
    !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) ||
    email.length > 254
  ) {
    return respond(400, { error: "invalid_email" });
  }

  if (!["send", "resend"].includes(action)) {
    return respond(400, { error: "invalid_action" });
  }

  if (
    action === "send" &&
    (!firstName || !lastName ||
      firstName.length > 80 || lastName.length > 80)
  ) {
    return respond(400, { error: "invalid_name" });
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: {
      autoRefreshToken: false,
      persistSession: false,
    },
  });

  let reservationId: string | null = null;

  try {
    const { data: reservation, error: reserveError } =
      await admin.rpc("reserve_signup_email_otp", {
        p_email: email,
      });

    if (reserveError) {
      console.error("OTP reservation failed:", reserveError.message);
      return respond(500, { error: "rate_limit_service_unavailable" });
    }

    if (!reservation?.allowed) {
      return respond(429, {
        error: "otp_hourly_limit",
        limit: 3,
        retry_after_seconds:
          reservation?.retry_after_seconds ?? 3600,
      });
    }

    reservationId = reservation.reservation_id;

    const otpBody: Record<string, unknown> = {
      email,
      create_user: true,
    };

    if (action === "send") {
      otpBody.data = {
        first_name: firstName,
        last_name: lastName,
        full_name: `${firstName} ${lastName}`.trim(),
      };
    }

    const otpResponse = await fetch(
      `${supabaseUrl}/auth/v1/otp`,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          apikey: anonKey,
          Authorization: `Bearer ${anonKey}`,
        },
        body: JSON.stringify(otpBody),
      },
    );

    const responseText = await otpResponse.text();

    if (!otpResponse.ok) {
      // لا نستهلك حصة الإرسال عند رفض الطلب من Auth.
      await admin.rpc("release_signup_email_otp", {
        p_reservation_id: reservationId,
      });

      let upstream: Record<string, unknown> = {};

      try {
        upstream = JSON.parse(responseText);
      } catch {
        // لا نعيد نص الخادم الخام إلى التطبيق.
      }

      console.error(
        "Supabase Auth OTP failed:",
        otpResponse.status,
        upstream.code ?? upstream.error,
      );

      return respond(
        otpResponse.status === 429 ? 429 : 502,
        {
          error: "otp_delivery_failed",
          retry_after_seconds:
            otpResponse.status === 429 ? 60 : undefined,
        },
      );
    }

    return respond(200, {
      success: true,
      remaining: reservation.remaining,
      message: "otp_requested",
    });
  } catch (error) {
    if (reservationId) {
      await admin.rpc("release_signup_email_otp", {
        p_reservation_id: reservationId,
      });
    }

    console.error(
      "OTP Edge Function failed:",
      error instanceof Error ? error.message : "unknown",
    );

    return respond(500, { error: "otp_service_unavailable" });
  }
});
