const {
  admin,
  ensureFirebaseAdmin,
  getDb,
} = require("../lib/firebaseAdmin");

const CHATS_PAGE_SIZE = 100;
const MESSAGES_BATCH_SIZE = 200;
const MAX_CHATS_PER_RUN = 500;
const MAX_DELETES_PER_RUN = 2000;

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return;
  }

  if (req.method !== "GET" && req.method !== "POST") {
    res.status(405).json({ error: "Method Not Allowed" });
    return;
  }

  const cronSecret = (process.env.CRON_SECRET || "").trim();
  if (cronSecret) {
    const authHeader = req.headers.authorization || "";
    if (authHeader !== `Bearer ${cronSecret}`) {
      res.status(401).json({ error: "Unauthorized" });
      return;
    }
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

  const db = getDb();
  const nowTimestamp = admin.firestore.Timestamp.now();

  let scannedChats = 0;
  let deletedMessages = 0;
  let lastChatDoc = null;

  try {
    while (scannedChats < MAX_CHATS_PER_RUN && deletedMessages < MAX_DELETES_PER_RUN) {
      let chatsQuery = db.collection("chats").limit(CHATS_PAGE_SIZE);
      if (lastChatDoc) {
        chatsQuery = chatsQuery.startAfter(lastChatDoc);
      }
      const chatsSnap = await chatsQuery.get();
      if (chatsSnap.empty) break;

      for (const chatDoc of chatsSnap.docs) {
        scannedChats += 1;
        while (deletedMessages < MAX_DELETES_PER_RUN) {
          const remainingBudget = MAX_DELETES_PER_RUN - deletedMessages;
          const batchLimit = Math.min(MESSAGES_BATCH_SIZE, remainingBudget);
          const expiredSnap = await chatDoc.ref
            .collection("messages")
            .where("expiresAt", "<=", nowTimestamp)
            .limit(batchLimit)
            .get();

          if (expiredSnap.empty) break;

          const batch = db.batch();
          for (const msgDoc of expiredSnap.docs) {
            batch.delete(msgDoc.ref);
          }
          await batch.commit();
          deletedMessages += expiredSnap.size;

          if (expiredSnap.size < batchLimit) break;
        }
        if (deletedMessages >= MAX_DELETES_PER_RUN) break;
      }

      if (chatsSnap.size < CHATS_PAGE_SIZE) break;
      lastChatDoc = chatsSnap.docs[chatsSnap.docs.length - 1];
    }

    res.status(200).json({
      ok: true,
      scannedChats,
      deletedMessages,
      truncated: deletedMessages >= MAX_DELETES_PER_RUN || scannedChats >= MAX_CHATS_PER_RUN,
    });
  } catch (err) {
    res.status(500).json({
      error: "Failed to clean up expired messages",
      detail: err && err.message ? err.message : "Unknown error",
    });
  }
};
