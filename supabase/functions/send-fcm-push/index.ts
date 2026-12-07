// Supabase Edge Function: send-fcm-push
// Triggered by Supabase Database Webhooks on:
//   1. student_chat (INSERT)
//   2. assignments (INSERT, UPDATE)
//
// Required Secret in Supabase Edge Functions:
//   FIREBASE_SERVICE_ACCOUNT = <full JSON content of Firebase service account key>

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

interface WebhookPayload {
  type: "INSERT" | "UPDATE" | "DELETE";
  table: string;
  record: Record<string, unknown>;
  old_record?: Record<string, unknown> | null;
}

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

function base64UrlEncode(input: Uint8Array | string): string {
  const bytes =
    typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const b64 = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getFirebaseAccessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: sa.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3500,
    }),
  );
  const unsigned = `${header}.${claim}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned),
  );
  const jwt = `${unsigned}.${base64UrlEncode(new Uint8Array(sig))}`;

  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  const data = await res.json();
  if (!res.ok || !data.access_token) {
    throw new Error(`OAuth token error: ${JSON.stringify(data)}`);
  }
  return data.access_token;
}

async function sendFcmToToken(
  projectId: string,
  accessToken: string,
  deviceToken: string,
  title: string,
  body: string,
  channel: string,
  tag: string,
): Promise<"ok" | "unregistered" | "error"> {
  const androidChannelId =
    channel === "assignments" ? "markaz_assignments" : "markaz_messages";
  const res = await fetch(
    `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: deviceToken,
          notification: { title, body },
          data: { title, body, channel, tag },
          android: {
            priority: "high",
            notification: {
              channel_id: androidChannelId,
              tag,
              sound: "default",
            },
          },
        },
      }),
    },
  );
  if (res.ok) return "ok";
  const errText = await res.text();
  if (
    errText.includes("UNREGISTERED") ||
    errText.includes("registration-token-not-registered")
  ) {
    return "unregistered";
  }
  console.error("FCM send error:", res.status, errText);
  return "error";
}

Deno.serve(async (req) => {
  try {
    const payload = (await req.json()) as WebhookPayload;
    const saRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT");
    if (!saRaw) {
      return new Response(
        JSON.stringify({ ok: false, error: "Missing FIREBASE_SERVICE_ACCOUNT" }),
        { status: 500 },
      );
    }
    const sa = JSON.parse(saRaw) as ServiceAccount;
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    );

    let title = "";
    let body = "";
    let channel = "messages";
    let tag = "general";
    let targetTokens: string[] = [];

    if (payload.table === "student_chat" && payload.type === "INSERT") {
      const r = payload.record;
      if (r.deleted_at) {
        return new Response(JSON.stringify({ ok: true, skipped: "deleted" }));
      }
      const centerId = String(r.center_id ?? "");
      const senderId = String(r.sender_id ?? "");
      const senderRole = String(r.sender_role ?? "");
      const senderName = String(r.sender_name ?? "رسالة جديدة");
      const kind = String(r.kind ?? "text");
      const rawBody = String(r.body ?? "").trim();

      title = senderName;
      body =
        rawBody ||
        (kind === "image"
          ? "📷 صورة جديدة"
          : kind === "video"
          ? "🎬 فيديو جديد"
          : kind === "audio"
          ? "🎤 رسالة صوتية"
          : "رسالة جديدة");
      if (body.length > 140) body = body.slice(0, 137) + "...";
      channel = "messages";

      if (r.group_id) {
        const groupId = String(r.group_id);
        tag = `chat_g_${groupId}`;
        const { data: grp } = await supabase
          .from("chat_groups")
          .select("halaqa_id, name")
          .eq("id", groupId)
          .maybeSingle();

        if (grp?.name) {
          title = `${grp.name} — ${senderName}`;
        }

        const { data: rows } = await supabase
          .from("app_fcm_tokens")
          .select("token, user_id, role, halaqa_id")
          .eq("center_id", centerId)
          .neq("user_id", senderId);

        const gHalaqa = grp?.halaqa_id ? String(grp.halaqa_id) : null;
        targetTokens = (rows ?? [])
          .filter((t) => {
            if (!gHalaqa) return true; // group for whole center
            if (["supervisor", "masool", "employee"].includes(t.role)) return true;
            return String(t.halaqa_id ?? "") === gHalaqa;
          })
          .map((t) => t.token);
      } else if (r.student_id) {
        const studentId = String(r.student_id);
        const halaqaId = r.halaqa_id ? String(r.halaqa_id) : "";
        tag = `chat_s_${studentId}`;

        const { data: rows } = await supabase
          .from("app_fcm_tokens")
          .select("token, user_id, student_id, role, halaqa_id")
          .eq("center_id", centerId)
          .neq("user_id", senderId);

        if (senderRole === "student") {
          targetTokens = (rows ?? [])
            .filter((t) => {
              if (["supervisor", "masool", "employee"].includes(t.role)) return true;
              return t.role === "teacher" && String(t.halaqa_id ?? "") === halaqaId;
            })
            .map((t) => t.token);
        } else {
          targetTokens = (rows ?? [])
            .filter(
              (t) =>
                String(t.student_id ?? "") === studentId ||
                String(t.user_id ?? "") === studentId,
            )
            .map((t) => t.token);
        }
      }
    } else if (
      payload.table === "assignments" &&
      (payload.type === "INSERT" || payload.type === "UPDATE")
    ) {
      const r = payload.record;
      const oldStatus = payload.old_record?.status;
      if (
        r.status !== "published" ||
        (payload.type === "UPDATE" && oldStatus === "published")
      ) {
        return new Response(
          JSON.stringify({ ok: true, skipped: "not_newly_published" }),
        );
      }

      const centerId = String(r.center_id ?? "");
      const halaqaId = String(r.halaqa_id ?? "");
      const asgTitle = String(r.title ?? "واجب جديد");
      const studentIds = Array.isArray(r.student_ids)
        ? (r.student_ids as string[]).map(String)
        : [];

      title = `واجب جديد: ${asgTitle}`;
      body = "تم نشر واجب جديد في حلقتك — اضغط للحل";
      channel = "assignments";
      tag = `asg_${String(r.id ?? "")}`;

      const { data: rows } = await supabase
        .from("app_fcm_tokens")
        .select("token, user_id, student_id, role, halaqa_id")
        .eq("center_id", centerId)
        .eq("role", "student");

      targetTokens = (rows ?? [])
        .filter((t) => {
          if (studentIds.length > 0) {
            return (
              studentIds.includes(String(t.student_id ?? "")) ||
              studentIds.includes(String(t.user_id ?? ""))
            );
          }
          return String(t.halaqa_id ?? "") === halaqaId;
        })
        .map((t) => t.token);
    }

    targetTokens = Array.from(new Set(targetTokens.filter(Boolean)));
    if (targetTokens.length === 0) {
      return new Response(JSON.stringify({ ok: true, sent: 0 }));
    }

    const accessToken = await getFirebaseAccessToken(sa);
    const deadTokens: string[] = [];
    let sent = 0;

    await Promise.all(
      targetTokens.map(async (tok) => {
        const result = await sendFcmToToken(
          sa.project_id,
          accessToken,
          tok,
          title,
          body,
          channel,
          tag,
        );
        if (result === "ok") sent++;
        else if (result === "unregistered") deadTokens.push(tok);
      }),
    );

    if (deadTokens.length > 0) {
      await supabase.from("app_fcm_tokens").delete().in("token", deadTokens);
    }

    return new Response(
      JSON.stringify({ ok: true, sent, cleaned: deadTokens.length }),
    );
  } catch (err) {
    console.error("Edge function error:", err);
    return new Response(
      JSON.stringify({ ok: false, error: String(err) }),
      { status: 500 },
    );
  }
});
