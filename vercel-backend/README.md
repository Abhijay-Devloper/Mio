# Mio Vercel Backend (Push Notifications & TURN Relay)

This standalone **Node.js 22.x** Vercel backend lets Mio wake killed or locked Android devices with high-priority **Firebase Cloud Messaging (FCM)** push notifications and fetch **ephemeral TURN relay credentials** — without needing Firebase Blaze plan or a terminal/CLI.

## 1. Environment Variables in Vercel Dashboard
In your **Vercel Project → Settings → Environment Variables**, add:

- `FIREBASE_SERVICE_ACCOUNT_JSON`: The full JSON contents downloaded from **Firebase Console → Project Settings → Service Accounts → Generate new private key**.
- `FIRESTORE_DATABASE_ID`: `ai-studio-android-mio-5e3fa961-277f-49f2-a353-460e76153863`
- `CLOUDINARY_CLOUD_NAME`: `mmx0gyph` *(used by `/api/delete-story` to erase expired/deleted story images)*
- `CLOUDINARY_API_KEY`: Your Cloudinary API Key *(server-side only)*
- `CLOUDINARY_API_SECRET`: Your Cloudinary API Secret *(server-side only; never placed in Android)*
- `METERED_API_KEY` *(optional, for TURN relay calls)*: Your Metered API key.
- `METERED_APP_DOMAIN` *(optional)*: Your Metered domain (e.g. `mio.metered.live`).
- `CRON_SECRET` *(optional, recommended)*: Secret token automatically sent by Vercel Cron when running the daily `/api/cleanup-messages` job (purges undelivered relay messages older than 7 days).

## 2. Deploy in Vercel (No Terminal Needed)
1. Push/sync this repo to GitHub.
2. In **Vercel Dashboard → Project Settings → Build and Deployment**:
   - **Root Directory**: set to `vercel-backend`
   - **Node.js Version**: set to `22.x`
3. Under **Deployment Protection**, ensure **Vercel Authentication** is disabled (or use your unrestricted Production domain) so Android requests are not blocked with HTTP `401`.
4. Trigger **Deploy / Redeploy** in Vercel Dashboard.
5. Open `https://YOUR-VERCEL-PROJECT.vercel.app/` in any browser — verify it returns:
   `{"ok":true,"service":"mio-vercel-backend","endpoints":{"notify":"/api/notify","turn":"/api/turn"},"firebaseConfigured":true,...}`

## 3. Firebase Console Check (Spark Plan)
In **Firebase Console → Project Settings → Cloud Messaging**, verify **Firebase Cloud Messaging API (V1)** is enabled (it uses the Service Account above — free on Spark plan).

## 4. Connect Mio Android App (Secrets Panel in AI Studio)
In **AI Studio → Secrets** (or `.env`), set:
```
BACKEND_PUSH_URL=https://YOUR-VERCEL-PROJECT.vercel.app/api/notify
BACKEND_TURN_FUNCTION_URL=https://YOUR-VERCEL-PROJECT.vercel.app/api/turn
```
