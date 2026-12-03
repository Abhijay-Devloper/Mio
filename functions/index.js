const { onDocumentWritten } = require("firebase-functions/v2/firestore");
const { onRequest } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const { getDatabase } = require("firebase-admin/database");

admin.initializeApp();

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-mio-5e3fa961-277f-49f2-a353-460e76153863";

const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;

const DEFAULT_RTDB_URL =
  "https://gen-lang-client-0609526912-default-rtdb.asia-southeast1.firebasedatabase.app";

const DEFAULT_FUNCTION_REGION = "asia-southeast1";

let turnCredentialsCache = null;
let turnCredentialsExpiry = 0;

function getRtdbInstance() {
  const url = process.env.FIREBASE_DATABASE_URL || DEFAULT_RTDB_URL;
  return getDatabase(url.trim());
}

async function getOrFetchTurnCredentials() {
  const now = Date.now();
  if (turnCredentialsCache && now < turnCredentialsExpiry) {
    return turnCredentialsCache;
  }

  const apiKey = (process.env.METERED_API_KEY || "").trim();
  const rawDomain = (process.env.METERED_APP_DOMAIN || "mio.metered.live").trim();
  const domain = rawDomain.replace(/^https?:\/\//i, "").replace(/\/+$/, "");

  if (!apiKey || apiKey === "METERED_API_KEY_DEFAULT_VALUE") {
    console.warn("METERED_API_KEY is not configured on backend environment");
    return [];
  }

  const url = `https://${domain}/api/v1/turn/credentials?apiKey=${apiKey}`;
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`Metered API returned status ${response.status}`);
  }

  const rawJson = await response.json();
  if (!Array.isArray(rawJson)) {
    return [];
  }

  const filtered = rawJson.map((item) => ({
    urls: item.urls,
    username: item.username || "",
    credential: item.credential || "",
  }));

  turnCredentialsCache = filtered;
  turnCredentialsExpiry = now + 15 * 60 * 1000;

  try {
    const rtdb = getRtdbInstance();
    await rtdb.ref("turnCredentials").set({
      updatedAt: admin.database.ServerValue.TIMESTAMP,
      servers: filtered,
    });
  } catch (err) {
    console.warn("Could not mirror turnCredentials to RTDB:", err && err.message ? err.message : err);
  }

  return filtered;
}

async function syncChatDocMembershipToRtdb(chatId, afterData, beforeData) {
  const source = afterData || beforeData;
  if (!source || !Array.isArray(source.participantUids) || source.participantUids.length !== 2) {
    return;
  }
  const [uidA, uidB] = source.participantUids.map((u) => String(u || ""));
  if (!SAFE_ID_REGEX.test(uidA) || !SAFE_ID_REGEX.test(uidB) || uidA === uidB) {
    return;
  }

  const isActiveAccepted =
    Boolean(afterData) &&
    afterData.status === "accepted" &&
    (!Array.isArray(afterData.blockedBy) || afterData.blockedBy.length === 0);

  const rtdb = getRtdbInstance();
  const updates = {};
  if (isActiveAccepted) {
    updates[`/acceptedPeers/${uidA}/${uidB}`] = true;
    updates[`/acceptedPeers/${uidB}/${uidA}`] = true;
    updates[`/chatMembers/${chatId}/${uidA}`] = true;
    updates[`/chatMembers/${chatId}/${uidB}`] = true;
  } else {
    updates[`/acceptedPeers/${uidA}/${uidB}`] = null;
    updates[`/acceptedPeers/${uidB}/${uidA}`] = null;
    updates[`/chatMembers/${chatId}/${uidA}`] = null;
    updates[`/chatMembers/${chatId}/${uidB}`] = null;
    updates[`/typing/${chatId}/${uidA}`] = null;
    updates[`/typing/${chatId}/${uidB}`] = null;
  }

  await rtdb.ref().update(updates);
}

/**
 * Mirrors accepted, unblocked 1:1 chat membership into RTDB (/acceptedPeers & /chatMembers)
 * so RTDB security rules can strictly authorize /status/{uid} and /typing/{chatId}/{uid}
 * reads without allowing clients to forge membership.
 */
exports.syncChatMembershipToRtdb = onDocumentWritten(
  {
    document: "chats/{chatId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const chatId = String(event.params.chatId || "");
    if (!SAFE_ID_REGEX.test(chatId)) return;

    const afterData = event.data && event.data.after && event.data.after.exists
      ? event.data.after.data()
      : null;
    const beforeData = event.data && event.data.before && event.data.before.exists
      ? event.data.before.data()
      : null;

    await syncChatDocMembershipToRtdb(chatId, afterData, beforeData);
  }
);

/**
 * HTTPS endpoint to provide ephemeral TURN credentials to authenticated Firebase users.
 * The master Metered API key stays safely in backend environment variables.
 */
exports.getTurnCredentials = onRequest(
  {
    region: DEFAULT_FUNCTION_REGION,
    cors: true,
  },
  async (req, res) => {
    if (req.method !== "GET" && req.method !== "POST") {
      res.status(405).json({ error: "Method Not Allowed" });
      return;
    }

    const authHeader = req.headers.authorization || "";
    if (!authHeader.startsWith("Bearer ")) {
      res.status(401).json({ error: "Unauthorized: Missing Bearer token" });
      return;
    }

    const token = authHeader.split("Bearer ")[1].trim();
    try {
      await admin.auth().verifyIdToken(token);
    } catch (err) {
      res.status(401).json({ error: "Unauthorized: Invalid Firebase ID token" });
      return;
    }

    try {
      const servers = await getOrFetchTurnCredentials();
      res.status(200).json({ servers });
    } catch (err) {
      console.error("Failed to fetch TURN credentials on backend:", err);
      res.status(500).json({ error: "Failed to fetch TURN credentials" });
    }
  }
);
