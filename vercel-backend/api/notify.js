const {
  admin,
  ensureFirebaseAdmin,
  getDb,
  getFcm,
  parseRequestBody,
} = require("../lib/firebaseAdmin");

const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;
const ALLOWED_TYPES = new Set(["ping", "new_message", "incoming_call", "call_ended", "call_signal"]);
const ALLOWED_MOODS = new Set(["angry", "bored", "tired", "sad", "happy"]);
const ALLOWED_CALL_SIGNAL_KINDS = new Set([
  "ice_restart_request",
  "ice_restart_offer",
  "offer",
  "answer",
  "ice_candidate",
  "session_resume",
  "call_status",
]);
const ALLOWED_CALL_STATUSES = new Set([
  "connecting",
  "ringing",
  "connected",
  "ended",
  "declined",
  "missed",
]);

function cleanString(value, maxLen = 80) {
  if (typeof value !== "string") return "";
  return value.trim().slice(0, maxLen);
}

function isStaleTokenError(err) {
  const code = err && typeof err.code === "string" ? err.code : "";
  return (
    code === "messaging/registration-token-not-registered" ||
    code === "messaging/invalid-argument"
  );
}

async function clearStaleToken(db, uid) {
  try {
    await db.collection("users").doc(uid).update({ fcmToken: "" });
  } catch (_err) {
    // Non-fatal cleanup
  }
}

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return;
  }

  if (req.method !== "POST") {
    res.status(405).json({ error: "Method Not Allowed" });
    return;
  }

  try {
    ensureFirebaseAdmin();
  } catch (err) {
    res.status(500).json({
      error: "Server configuration error",
      detail: err && err.message ? err.message : "Invalid Firebase Admin config",
    });
    return;
  }

  const authHeader = req.headers.authorization || "";
  if (!authHeader.startsWith("Bearer ")) {
    res.status(401).json({ error: "Unauthorized" });
    return;
  }

  let senderUid;
  try {
    const decoded = await admin.auth().verifyIdToken(authHeader.slice(7).trim());
    senderUid = decoded && decoded.uid ? String(decoded.uid) : "";
    if (!SAFE_ID_REGEX.test(senderUid)) {
      res.status(401).json({ error: "Invalid Firebase ID token" });
      return;
    }
  } catch (_err) {
    res.status(401).json({ error: "Invalid Firebase ID token" });
    return;
  }

  let body;
  try {
    body = parseRequestBody(req);
  } catch (_err) {
    res.status(400).json({ error: "Invalid JSON request body" });
    return;
  }

  const type = cleanString(body.type, 32);
  if (!ALLOWED_TYPES.has(type)) {
    res.status(400).json({ error: "Unsupported notification type" });
    return;
  }

  const db = getDb();
  const fcm = getFcm();

  if (type === "ping") {
    try {
      const selfSnap = await db.collection("users").doc(senderUid).get();
      if (!selfSnap.exists) {
        res.status(404).json({ ok: false, sent: false, reason: "profile_not_found" });
        return;
      }
      const userData = selfSnap.data() || {};
      const token = cleanString(userData.fcmToken, 512);
      if (!token) {
        res.status(200).json({ ok: true, sent: false, reason: "missing_fcm_token" });
        return;
      }

      try {
        const messageId = await fcm.send({
          token,
          android: {
            priority: "high",
            ttl: 60 * 1000,
          },
          data: {
            type: "ping",
            pingId: cleanString(body.pingId, 64) || String(Date.now()),
            sentAtMs: String(Date.now()),
          },
        });
        res.status(200).json({ ok: true, sent: true, messageId });
      } catch (sendErr) {
        if (isStaleTokenError(sendErr)) {
          await clearStaleToken(db, senderUid);
          res.status(200).json({ ok: true, sent: false, reason: "stale_token_cleared" });
          return;
        }
        throw sendErr;
      }
      return;
    } catch (err) {
      res.status(502).json({
        error: "FCM delivery failed",
        code: err && err.code ? err.code : "unknown",
      });
      return;
    }
  }

  const chatId = cleanString(body.chatId, 128);
  const recipientUid = cleanString(body.recipientUid, 128);

  if (!SAFE_ID_REGEX.test(chatId) || !SAFE_ID_REGEX.test(recipientUid) || recipientUid === senderUid) {
    res.status(400).json({ error: "Invalid chatId or recipientUid" });
    return;
  }

  try {
    const [chatSnap, recipientBlockSnap, senderBlockSnap, recipientSnap] = await Promise.all([
      db.collection("chats").doc(chatId).get(),
      db.collection("users").doc(recipientUid).collection("blocks").doc(senderUid).get(),
      db.collection("users").doc(senderUid).collection("blocks").doc(recipientUid).get(),
      db.collection("users").doc(recipientUid).get(),
    ]);

    if (!chatSnap.exists) {
      res.status(404).json({ error: "Chat not found" });
      return;
    }

    const chatData = chatSnap.data() || {};
    const participants = Array.isArray(chatData.participantUids) ? chatData.participantUids : [];
    if (!participants.includes(senderUid) || !participants.includes(recipientUid)) {
      res.status(403).json({ error: "Not a participant in this chat" });
      return;
    }

    const blockedBy = Array.isArray(chatData.blockedBy) ? chatData.blockedBy : [];
    if (blockedBy.length > 0 || recipientBlockSnap.exists || senderBlockSnap.exists) {
      res.status(403).json({ error: "Chat is blocked" });
      return;
    }

    if ((type === "new_message" || type === "incoming_call" || type === "call_signal") && chatData.status !== "accepted") {
      res.status(403).json({ error: "Chat invitation is not accepted yet" });
      return;
    }

    if (!recipientSnap.exists) {
      res.status(200).json({ ok: true, sent: false, reason: "recipient_not_found" });
      return;
    }

    const recipientData = recipientSnap.data() || {};
    const token = cleanString(recipientData.fcmToken, 512);
    if (!token) {
      res.status(200).json({ ok: true, sent: false, reason: "no_recipient_token" });
      return;
    }

    if (recipientData.notificationsEnabled === false) {
      res.status(200).json({ ok: true, sent: false, reason: "notifications_disabled" });
      return;
    }

    if (type === "incoming_call" && recipientData.callNotificationsEnabled === false) {
      res.status(200).json({ ok: true, sent: false, reason: "call_notifications_disabled" });
      return;
    }

    const muteUntil = typeof recipientData.muteAllUntilMs === "number" ? recipientData.muteAllUntilMs : 0;
    if (type === "new_message" && muteUntil > Date.now()) {
      res.status(200).json({ ok: true, sent: false, reason: "muted" });
      return;
    }

    const displayNamesMap =
      chatData.participantDisplayNames && typeof chatData.participantDisplayNames === "object"
        ? chatData.participantDisplayNames
        : {};
    const usernamesMap =
      chatData.participantUsernames && typeof chatData.participantUsernames === "object"
        ? chatData.participantUsernames
        : {};

    const trustedSenderUsername = cleanString(usernamesMap[senderUid], 32);
    const trustedSenderName =
      cleanString(displayNamesMap[senderUid], 60) ||
      trustedSenderUsername ||
      "Mio";

    let dataPayload;
    let ttlMs = 60 * 1000;

    if (type === "new_message") {
      const messageId = cleanString(body.messageId, 128);
      const rawMessageKind = cleanString(body.messageKind, 16);
      const messageKind =
        rawMessageKind === "mood" || rawMessageKind === "voice"
          ? rawMessageKind
          : "text";
      const rawMoodId = cleanString(body.moodId, 16).toLowerCase();
      const moodId = ALLOWED_MOODS.has(rawMoodId) ? rawMoodId : "";
      ttlMs = 24 * 60 * 60 * 1000;
      // Zero plaintext or secret keys ever placed in FCM payloads
      dataPayload = {
        type: "new_message",
        chatId,
        messageId,
        senderUid,
        senderName: trustedSenderName,
        senderUsername: trustedSenderUsername,
        messageKind,
        moodId,
        sentAtMs: String(Date.now()),
      };
    } else if (type === "incoming_call") {
      const callId = cleanString(body.callId, 128);
      if (!SAFE_ID_REGEX.test(callId)) {
        res.status(400).json({ error: "Invalid callId" });
        return;
      }
      const callType = cleanString(body.callType, 16) === "video" ? "video" : "audio";
      const transport = cleanString(body.transport, 16) === "firestore" ? "firestore" : "rtdb";
      ttlMs = 45 * 1000;
      dataPayload = {
        type: "incoming_call",
        callId,
        chatId,
        callerId: senderUid,
        callerName: trustedSenderName,
        callerUsername: trustedSenderUsername,
        callType,
        transport,
        createdAtMs: String(Date.now()),
      };
    } else if (type === "call_signal") {
      const callId = cleanString(body.callId, 128);
      if (!SAFE_ID_REGEX.test(callId)) {
        res.status(400).json({ error: "Invalid callId" });
        return;
      }
      const signalKind = cleanString(body.signalKind, 32);
      if (!ALLOWED_CALL_SIGNAL_KINDS.has(signalKind)) {
        res.status(400).json({ error: "Invalid signalKind" });
        return;
      }
      const rawSessionId = cleanString(body.sessionId, 128);
      const sessionId = SAFE_ID_REGEX.test(rawSessionId) ? rawSessionId : "";
      const transport = cleanString(body.transport, 16) === "firestore" ? "firestore" : "rtdb";
      const parsedSeq = Number.parseInt(String(body.seq ?? "0"), 10);
      const seq = Number.isFinite(parsedSeq) && parsedSeq >= 0 ? String(parsedSeq) : "0";
      const sdpType = cleanString(body.sdpType, 16);
      const rawSdp = typeof body.sdp === "string" ? body.sdp.trim() : "";
      const sdpOmitted = body.sdpOmitted === "1" || rawSdp.length > 2800;
      const sdp = sdpOmitted ? "" : rawSdp.slice(0, 2800);
      const sdpMid = cleanString(body.sdpMid, 64);
      const parsedMline = Number.parseInt(String(body.sdpMLineIndex ?? "0"), 10);
      const sdpMLineIndex = Number.isFinite(parsedMline) && parsedMline >= 0 ? String(parsedMline) : "0";
      const candidate = typeof body.candidate === "string" ? body.candidate.trim().slice(0, 512) : "";
      const rawCallStatus = cleanString(body.callStatus, 24);
      const callStatus = ALLOWED_CALL_STATUSES.has(rawCallStatus) ? rawCallStatus : "";

      ttlMs = 30 * 1000;
      dataPayload = {
        type: "call_signal",
        callId,
        sessionId,
        chatId,
        senderUid,
        signalKind,
        transport,
        seq,
        sdpType,
        sdp,
        sdpOmitted: sdpOmitted ? "1" : "0",
        sdpMid,
        sdpMLineIndex,
        candidate,
        callStatus,
        sentAtMs: String(Date.now()),
      };
    } else {
      const callId = cleanString(body.callId, 128);
      if (!SAFE_ID_REGEX.test(callId)) {
        res.status(400).json({ error: "Invalid callId" });
        return;
      }
      const reason = cleanString(body.reason, 24) || "ended";
      ttlMs = 30 * 1000;
      dataPayload = {
        type: "call_ended",
        callId,
        chatId,
        senderUid,
        reason,
        sentAtMs: String(Date.now()),
      };
    }

    try {
      const messageId = await fcm.send({
        token,
        android: {
          priority: "high",
          ttl: ttlMs,
        },
        data: dataPayload,
      });
      res.status(200).json({ ok: true, sent: true, messageId });
    } catch (sendErr) {
      if (isStaleTokenError(sendErr)) {
        await clearStaleToken(db, recipientUid);
        res.status(200).json({ ok: true, sent: false, reason: "stale_token_cleared" });
        return;
      }
      throw sendErr;
    }
  } catch (err) {
    res.status(502).json({
      error: "Failed to relay notification",
      code: err && err.code ? err.code : "unknown",
    });
  }
};
