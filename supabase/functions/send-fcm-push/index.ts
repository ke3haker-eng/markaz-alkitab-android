// Supabase Edge Function: send-fcm-push
// Triggered by Supabase Database Webhooks on:
//   1. student_chat (INSERT)
//   2. assignments (INSERT, UPDATE)
//   3. assignment_submissions (INSERT)
//   4. records (INSERT)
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

async function sendFcmDataToToken(
  projectId: string,
  accessToken: string,
  deviceToken: string,
  dataPayload: Record<string, string>,
): Promise<"ok" | "unregistered" | "error"> {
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
          data: dataPayload,
          android: {
            priority: "high",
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

    const dataPayload: Record<string, string> = {
      title: "الرضوان",
      body: "",
      channel: "messages",
      tag: "general",
      nav_type: "",
      thread_key: "",
      thread_title: "",
      asg_id: "",
      sender_name: "",
    };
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

      let msgBody =
        rawBody ||
        (kind === "image"
          ? "📷 صورة جديدة"
          : kind === "video"
          ? "🎬 فيديو جديد"
          : kind === "audio"
          ? "🎤 رسالة صوتية"
          : "رسالة جديدة");
      if (msgBody.length > 140) msgBody = msgBody.slice(0, 137) + "...";

      dataPayload.title = senderName;
      dataPayload.sender_name = senderName;
      dataPayload.body = msgBody;
      dataPayload.channel = "messages";
      dataPayload.nav_type = "chat";

      if (r.group_id) {
        const groupId = String(r.group_id);
        const { data: grp } = await supabase
          .from("chat_groups")
          .select("halaqa_id, name")
          .eq("id", groupId)
          .maybeSingle();

        const grpName = grp?.name ? String(grp.name) : "المجموعة";
        dataPayload.title = grpName;
        dataPayload.thread_key = `g:${groupId}`;
        dataPayload.thread_title = grpName;
        dataPayload.tag = `chat_g_${groupId}`;

        const { data: rows } = await supabase
          .from("app_fcm_tokens")
          .select("token, user_id, role, halaqa_id")
          .eq("center_id", centerId)
          .neq("user_id", senderId);

        const gHalaqa = grp?.halaqa_id ? String(grp.halaqa_id) : null;
        targetTokens = (rows ?? [])
          .filter((t) => {
            if (!gHalaqa) return true;
            if (["supervisor", "masool", "employee"].includes(t.role)) return true;
            return String(t.halaqa_id ?? "") === gHalaqa;
          })
          .map((t) => t.token);
      } else if (r.student_id) {
        const studentId = String(r.student_id);
        const halaqaId = r.halaqa_id ? String(r.halaqa_id) : "";
        dataPayload.thread_key = `s:${studentId}`;
        dataPayload.thread_title = senderName;
        dataPayload.tag = `chat_s_${studentId}`;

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
      const asgId = String(r.id ?? "");
      const asgTitle = String(r.title ?? "واجب جديد");
      const studentIds = Array.isArray(r.student_ids)
        ? (r.student_ids as string[]).map(String).filter(Boolean)
        : [];

      dataPayload.title = `واجب جديد: ${asgTitle}`;
      dataPayload.body = "تم نشر واجب جديد في حلقتك — اضغط للحل";
      dataPayload.channel = "assignments";
      dataPayload.tag = `asg_${asgId}`;
      dataPayload.nav_type = "assignment";
      dataPayload.asg_id = asgId;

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
    } else if (
      payload.table === "assignment_submissions" &&
      payload.type === "INSERT"
    ) {
      const r = payload.record;
      const asgId = String(r.assignment_id ?? "");
      const studentId = String(r.student_id ?? "");

      const { data: asg } = await supabase
        .from("assignments")
        .select("center_id, halaqa_id, title, created_by")
        .eq("id", asgId)
        .maybeSingle();

      if (!asg) {
        return new Response(JSON.stringify({ ok: true, skipped: "no_asg" }));
      }

      const { data: stu } = await supabase
        .from("students")
        .select("name")
        .eq("id", studentId)
        .maybeSingle();

      const stuName = stu?.name ? String(stu.name) : "أحد الطلاب";
      const pendingManual = Boolean(r.pending_manual);
      const score = r.score ?? 0;
      const maxScore = r.max_score ?? 0;

      dataPayload.title = `تسليم واجب: ${String(asg.title ?? "واجب")}`;
      dataPayload.body = pendingManual
        ? `سلّم الطالب ${stuName} الواجب (بانتظار التصحيح اليدوي)`
        : `سلّم الطالب ${stuName} الواجب — الدرجة: ${score}/${maxScore}`;
      dataPayload.channel = "assignments";
      dataPayload.tag = `sub_${asgId}`;
      dataPayload.nav_type = "assignment";
      dataPayload.asg_id = asgId;

      const centerId = String(asg.center_id ?? "");
      const halaqaId = String(asg.halaqa_id ?? "");
      const createdBy = String(asg.created_by ?? "");

      const { data: rows } = await supabase
        .from("app_fcm_tokens")
        .select("token, user_id, role, halaqa_id")
        .eq("center_id", centerId)
        .neq("role", "student");

      targetTokens = (rows ?? [])
        .filter(
          (t) =>
            (createdBy && String(t.user_id ?? "") === createdBy) ||
            (t.role === "teacher" && String(t.halaqa_id ?? "") === halaqaId),
        )
        .map((t) => t.token);
    } else if (payload.table === "records" && payload.type === "INSERT") {
      const r = payload.record;
      const studentId = String(r.student_id ?? "");
      const att = String(r.att ?? "").trim();
      const recType = String(r.type ?? "").trim();
      const suraList = Array.isArray(r.sura)
        ? (r.sura as string[]).filter(Boolean).join("، ")
        : String(r.sura ?? "").trim();
      const notes = String(r.notes ?? "").trim();
      const dateStr = String(r.date ?? "").trim();

      const parts = [
        att ? `الحضور: ${att}` : "",
        recType,
        suraList,
      ].filter(Boolean);
      let recBody = parts.join(" · ") || "تم تسجيل متابعة جديدة اليوم";
      if (notes) recBody += ` — ملاحظة: ${notes}`;
      if (recBody.length > 150) recBody = recBody.slice(0, 147) + "...";

      dataPayload.title = `تحديث السجل اليومي${dateStr ? " (" + dateStr + ")" : ""}`;
      dataPayload.body = recBody;
      dataPayload.channel = "daily_records";
      dataPayload.tag = `rec_${studentId}`;
      dataPayload.nav_type = "records";

      const { data: rows } = await supabase
        .from("app_fcm_tokens")
        .select("token, user_id, student_id")
        .eq("role", "student")
        .or(`student_id.eq.${studentId},user_id.eq.${studentId}`);

      targetTokens = (rows ?? []).map((t) => t.token);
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
        const result = await sendFcmDataToToken(
          sa.project_id,
          accessToken,
          tok,
          dataPayload,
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
