const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");

const DATABASE_ID =
  (process.env.FIRESTORE_DATABASE_ID || "").trim() ||
  "ai-studio-android-mio-5e3fa961-277f-49f2-a353-460e76153863";

function stripWrappingQuotes(value) {
  if (
    (value.startsWith("'") && value.endsWith("'")) ||
    (value.startsWith('"') && value.endsWith('"'))
  ) {
    return value.slice(1, -1).trim();
  }
  return value;
}

function parseServiceAccount() {
  const raw = stripWrappingQuotes((process.env.FIREBASE_SERVICE_ACCOUNT_JSON || "").trim());
  if (!raw) {
    throw new Error("Missing FIREBASE_SERVICE_ACCOUNT_JSON environment variable");
  }

  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch (_err) {
    throw new Error("Invalid JSON in FIREBASE_SERVICE_ACCOUNT_JSON environment variable");
  }

  if (!parsed || typeof parsed !== "object") {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON must be a JSON object");
  }

  if (typeof parsed.private_key === "string" && parsed.private_key.includes("\\n")) {
    parsed.private_key = parsed.private_key.replace(/\\n/g, "\n");
  }

  if (!parsed.project_id || !parsed.client_email || !parsed.private_key) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is missing project_id, client_email, or private_key");
  }

  return parsed;
}

function getConfigStatus() {
  try {
    parseServiceAccount();
    return {
      firebaseConfigured: true,
      firebaseConfigError: null,
      databaseId: DATABASE_ID,
    };
  } catch (err) {
    return {
      firebaseConfigured: false,
      firebaseConfigError: err && err.message ? err.message : "Invalid configuration",
      databaseId: DATABASE_ID,
    };
  }
}

function ensureFirebaseAdmin() {
  if (admin.apps.length > 0) return admin.app();
  const serviceAccount = parseServiceAccount();
  return admin.initializeApp({
    credential: admin.credential.cert(serviceAccount),
  });
}

function getDb() {
  const app = ensureFirebaseAdmin();
  return getFirestore(app, DATABASE_ID);
}

function getFcm() {
  const app = ensureFirebaseAdmin();
  return getMessaging(app);
}

function parseRequestBody(req) {
  const raw = req && req.body;
  if (Buffer.isBuffer(raw)) {
    const text = raw.toString("utf8").trim();
    return text ? JSON.parse(text) : {};
  }
  if (typeof raw === "string") {
    const text = raw.trim();
    return text ? JSON.parse(text) : {};
  }
  if (raw && typeof raw === "object") {
    return raw;
  }
  return {};
}

module.exports = {
  admin,
  DATABASE_ID,
  ensureFirebaseAdmin,
  getDb,
  getFcm,
  getConfigStatus,
  parseRequestBody,
};
