import { createClient } from "jsr:@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const CODE_LENGTH = 6;
const CODE_TTL_MS = 10 * 60 * 1000;

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json",
    },
  });
}

function generateDeviceCode(): string {
  const bytes = new Uint8Array(CODE_LENGTH);
  crypto.getRandomValues(bytes);
  let out = "";
  for (let i = 0; i < CODE_LENGTH; i++) {
    out += CODE_ALPHABET[bytes[i] % CODE_ALPHABET.length];
  }
  return out;
}

function normalizeCode(raw: unknown): string | null {
  if (typeof raw !== "string") return null;
  const cleaned = raw.trim().toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (cleaned.length !== CODE_LENGTH) return null;
  return /^[A-Z2-9]{6}$/.test(cleaned) ? cleaned : null;
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "method_not_allowed" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabaseAnonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const supabaseServiceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

  if (!supabaseUrl || !supabaseAnonKey || !supabaseServiceKey) {
    return jsonResponse({ error: "server_misconfigured" }, 500);
  }

  const adminClient = createClient(supabaseUrl, supabaseServiceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });
  const anonClient = createClient(supabaseUrl, supabaseAnonKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  let payload: Record<string, unknown>;
  try {
    payload = await req.json();
  } catch {
    return jsonResponse({ error: "invalid_json" }, 400);
  }

  const action = typeof payload.action === "string" ? payload.action.trim() : "";

  if (action === "start") {
    const rawName = typeof payload.device_name === "string" ? payload.device_name.trim() : "";
    const deviceName = (rawName || "VMTube TV").slice(0, 64);

    // Opportunistic cleanup of expired codes
    await adminClient
      .from("tv_device_codes")
      .delete()
      .lt("expires_at", new Date().toISOString());

    const expiresAt = new Date(Date.now() + CODE_TTL_MS).toISOString();
    let createdCode: string | null = null;
    for (let attempt = 0; attempt < 5; attempt++) {
      const candidate = generateDeviceCode();
      const { error } = await adminClient.from("tv_device_codes").insert({
        code: candidate,
        device_name: deviceName,
        status: "pending",
        expires_at: expiresAt,
      });
      if (!error) {
        createdCode = candidate;
        break;
      }
    }

    if (!createdCode) {
      return jsonResponse({ error: "code_generation_failed" }, 500);
    }

    return jsonResponse({
      code: createdCode,
      expires_at: expiresAt,
      expires_in: Math.floor(CODE_TTL_MS / 1000),
      approve_uri: `vmtube://tv-login?code=${createdCode}`,
    });
  }

  if (action === "approve") {
    const authHeader = req.headers.get("Authorization") ?? "";
    const jwt = authHeader.toLowerCase().startsWith("bearer ")
      ? authHeader.slice(7).trim()
      : "";
    if (!jwt) {
      return jsonResponse({ error: "unauthorized" }, 401);
    }

    const { data: userData, error: userErr } = await anonClient.auth.getUser(jwt);
    const user = userData?.user;
    if (userErr || !user || !user.email) {
      return jsonResponse({ error: "invalid_user_session" }, 401);
    }

    const code = normalizeCode(payload.code);
    if (!code) {
      return jsonResponse({ error: "invalid_code_format" }, 400);
    }

    const { data: existing, error: fetchErr } = await adminClient
      .from("tv_device_codes")
      .select("code, device_name, status, expires_at")
      .eq("code", code)
      .maybeSingle();

    if (fetchErr || !existing) {
      return jsonResponse({ error: "code_not_found" }, 404);
    }
    if (new Date(existing.expires_at).getTime() <= Date.now()) {
      await adminClient.from("tv_device_codes").delete().eq("code", code);
      return jsonResponse({ error: "code_expired" }, 410);
    }
    if (existing.status !== "pending") {
      return jsonResponse({ error: "code_already_used" }, 409);
    }

    const { data: updated, error: updateErr } = await adminClient
      .from("tv_device_codes")
      .update({
        status: "approved",
        user_id: user.id,
        user_email: user.email,
        approved_at: new Date().toISOString(),
      })
      .eq("code", code)
      .eq("status", "pending")
      .select("code, device_name")
      .maybeSingle();

    if (updateErr || !updated) {
      return jsonResponse({ error: "code_already_used" }, 409);
    }

    return jsonResponse({
      ok: true,
      code: updated.code,
      device_name: updated.device_name,
      email: user.email,
    });
  }

  if (action === "poll") {
    const code = normalizeCode(payload.code);
    if (!code) {
      return jsonResponse({ status: "invalid", error: "invalid_code_format" }, 400);
    }

    const { data: row, error: rowErr } = await adminClient
      .from("tv_device_codes")
      .select("code, status, user_id, user_email, expires_at")
      .eq("code", code)
      .maybeSingle();

    if (rowErr || !row) {
      return jsonResponse({ status: "invalid" }, 404);
    }

    if (new Date(row.expires_at).getTime() <= Date.now()) {
      await adminClient.from("tv_device_codes").delete().eq("code", code);
      return jsonResponse({ status: "expired" }, 410);
    }

    if (row.status !== "approved" || !row.user_email) {
      return jsonResponse({ status: "pending" }, 200);
    }

    // Consume atomically so the approval code is strictly single-use
    const { data: consumed, error: deleteErr } = await adminClient
      .from("tv_device_codes")
      .delete()
      .eq("code", code)
      .eq("status", "approved")
      .select("user_id, user_email")
      .maybeSingle();

    if (deleteErr || !consumed || !consumed.user_email) {
      return jsonResponse({ status: "invalid" }, 409);
    }

    const { data: linkData, error: linkErr } = await adminClient.auth.admin.generateLink({
      type: "magiclink",
      email: consumed.user_email,
    });

    const hashedToken = linkData?.properties?.hashed_token;
    if (linkErr || !hashedToken) {
      return jsonResponse({ error: "session_generation_failed" }, 500);
    }

    const { data: otpData, error: otpErr } = await anonClient.auth.verifyOtp({
      token_hash: hashedToken,
      type: "magiclink",
    });

    if (otpErr || !otpData?.session || !otpData?.user) {
      return jsonResponse({ error: "session_verification_failed" }, 500);
    }

    return jsonResponse({
      status: "approved",
      access_token: otpData.session.access_token,
      refresh_token: otpData.session.refresh_token,
      expires_in: otpData.session.expires_in,
      user: {
        id: otpData.user.id,
        email: otpData.user.email,
      },
    });
  }

  return jsonResponse({ error: "unsupported_action" }, 400);
});
