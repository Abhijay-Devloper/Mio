const crypto = require("node:crypto");
const {
  admin,
  ensureFirebaseAdmin,
  getDb,
  parseRequestBody,
} = require("../lib/firebaseAdmin");

const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;
const SAFE_PUBLIC_ID_REGEX = /^[a-zA-Z0-9_./-]{1,256}$/;
const DEFAULT_CLOUD_NAME = "mmx0gyph";

function cleanString(value, maxLen = 256) {
  if (typeof value !== "string") return "";
  return value.trim().slice(0, maxLen);
}

function toMillis(ts) {
  if (!ts) return 0;
  if (typeof ts.toMillis === "function") return ts.toMillis();
  if (ts instanceof Date) return ts.getTime();
  if (typeof ts === "number" && Number.isFinite(ts)) return ts;
  if (typeof ts._seconds === "number") return ts._seconds * 1000;
  return 0;
}

async function destroyCloudinaryAsset(publicId) {
  const cloudName =
    cleanString(process.env.CLOUDINARY_CLOUD_NAME, 64) || DEFAULT_CLOUD_NAME;
  const apiKey = cleanString(process.env.CLOUDINARY_API_KEY, 128);
  const apiSecret = cleanString(process.env.CLOUDINARY_API_SECRET, 256);

  if (!apiKey || !apiSecret) {
    const err = new Error(
      "Missing CLOUDINARY_API_KEY or CLOUDINARY_API_SECRET environment variable"
    );
    err.statusCode = 500;
    throw err;
  }

  const timestamp = Math.floor(Date.now() / 1000);
  // Cloudinary signature expects sorted params (excluding file, cloud_name, resource_type, api_key) + apiSecret
  const stringToSign = `invalidate=true&public_id=${publicId}&timestamp=${timestamp}${apiSecret}`;
  const signature = crypto
    .createHash("sha1")
    .update(stringToSign)
    .digest("hex");

  const form = new URLSearchParams();
  form.set("public_id", publicId);
  form.set("timestamp", String(timestamp));
  form.set("api_key", apiKey);
  form.set("invalidate", "true");
  form.set("signature", signature);

  const response = await fetch(
    `https://api.cloudinary.com/v1_1/${encodeURIComponent(cloudName)}/image/destroy`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/x-www-form-urlencoded",
      },
      body: form.toString(),
    }
  );

  const payload = await response.json().catch(() => ({}));
  if (!response.ok) {
    const err = new Error(
      (payload && payload.error && payload.error.message) ||
        `Cloudinary destroy failed with HTTP ${response.status}`
    );
    err.statusCode = 502;
    throw err;
  }

  return payload;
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

  let callerUid;
  try {
    const decoded = await admin.auth().verifyIdToken(authHeader.slice(7).trim());
    callerUid = decoded && decoded.uid ? String(decoded.uid) : "";
    if (!SAFE_ID_REGEX.test(callerUid)) {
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

  const storyId = cleanString(body.storyId, 128);
  const requestedPublicId = cleanString(body.cloudinaryPublicId, 256);

  if (!SAFE_ID_REGEX.test(storyId)) {
    res.status(400).json({ error: "Invalid storyId" });
    return;
  }

  if (
    requestedPublicId &&
    (!SAFE_PUBLIC_ID_REGEX.test(requestedPublicId) ||
      requestedPublicId.includes(".."))
  ) {
    res.status(400).json({ error: "Invalid cloudinaryPublicId" });
    return;
  }

  const db = getDb();

  try {
    const storyRef = db.collection("stories").doc(storyId);
    const storySnap = await storyRef.get();
    let targetPublicId = requestedPublicId;
    let deletedFirestore = false;

    if (storySnap.exists) {
      const data = storySnap.data() || {};
      const ownerUid = cleanString(data.ownerUid, 128);
      const storedPublicId = cleanString(data.cloudinaryPublicId, 256);
      const expiresAtMs = toMillis(data.expiresAt);
      const isOwner = ownerUid === callerUid;
      const isExpired = expiresAtMs > 0 && Date.now() >= expiresAtMs;

      if (!isOwner && !isExpired) {
        res.status(403).json({ error: "Forbidden: story is still active" });
        return;
      }

      if (!isOwner && isExpired) {
        // Verify caller is allowed to view/clean up this owner's expired story
        const [ownerBlocksCaller, callerBlocksOwner, ownerProfileSnap] =
          await Promise.all([
            db
              .collection("users")
              .doc(ownerUid)
              .collection("blocks")
              .doc(callerUid)
              .get(),
            db
              .collection("users")
              .doc(callerUid)
              .collection("blocks")
              .doc(ownerUid)
              .get(),
            db.collection("publicProfiles").doc(ownerUid).get(),
          ]);

        if (ownerBlocksCaller.exists || callerBlocksOwner.exists) {
          res.status(403).json({ error: "Forbidden" });
          return;
        }

        const isPrivate =
          ownerProfileSnap.exists &&
          ownerProfileSnap.data() &&
          ownerProfileSnap.data().isPrivate === true;

        if (isPrivate) {
          const chatId =
            callerUid < ownerUid
              ? `${callerUid}_${ownerUid}`
              : `${ownerUid}_${callerUid}`;
          const chatSnap = await db.collection("chats").doc(chatId).get();
          const chatData = chatSnap.exists ? chatSnap.data() || {} : {};
          const blockedBy = Array.isArray(chatData.blockedBy)
            ? chatData.blockedBy
            : [];
          if (
            !chatSnap.exists ||
            chatData.status !== "accepted" ||
            blockedBy.length > 0
          ) {
            res.status(403).json({ error: "Forbidden" });
            return;
          }
        }
      }

      if (storedPublicId) {
        if (targetPublicId && targetPublicId !== storedPublicId) {
          res.status(400).json({ error: "Mismatched cloudinaryPublicId" });
          return;
        }
        targetPublicId = storedPublicId;
      }

      await storyRef.delete();
      deletedFirestore = true;
    } else if (targetPublicId) {
      // Client deleted Firestore doc first; ensure no other user has an active story pointing to this asset
      const activeRefs = await db
        .collection("stories")
        .where("cloudinaryPublicId", "==", targetPublicId)
        .limit(1)
        .get();

      if (!activeRefs.empty) {
        const refData = activeRefs.docs[0].data() || {};
        const refOwner = cleanString(refData.ownerUid, 128);
        const refExpiresAtMs = toMillis(refData.expiresAt);
        const refExpired = refExpiresAtMs > 0 && Date.now() >= refExpiresAtMs;
        if (refOwner !== callerUid && !refExpired) {
          res.status(403).json({ error: "Asset belongs to another active story" });
          return;
        }
      }
    }

    let cloudinaryResult = null;
    if (targetPublicId) {
      cloudinaryResult = await destroyCloudinaryAsset(targetPublicId);
    }

    res.status(200).json({
      ok: true,
      storyId,
      deletedFirestore,
      cloudinaryResult:
        cloudinaryResult && cloudinaryResult.result
          ? cloudinaryResult.result
          : "skipped",
    });
  } catch (err) {
    const status = err && err.statusCode ? err.statusCode : 502;
    res.status(status).json({
      error: err && err.message ? err.message : "Failed to delete story asset",
    });
  }
};
