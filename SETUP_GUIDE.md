# Æ Mail Setup Guide (1-Click Gmail + Zero-Battery Push)

**Æ Mail** is a lightweight, zero-ads native Android Gmail client built with **Kotlin + Jetpack Compose + Material 3 + Room + Gmail REST API v1 + FCM Push**.

---

## 1) Build the APK (GitHub Actions — Easiest)

1. Push to `main` on GitHub (`Elmoshy/aemail`).
2. Open the **Actions** tab → **Build Æ Mail APK** → download **`AE-Mail-debug-apk`**.
3. Install `AE-Mail-debug.apk` on your phone.

*(Or open this folder directly in Android Studio.)*

---

## 2) Enable 1-Click Google Sign-In (No Password Entry)

1. Open [Google Cloud Console](https://console.cloud.google.com/) and create a free project (e.g., `AE Mail`).
2. Go to **APIs & Services → Library** and enable **Gmail API**.
3. Go to **APIs & Services → OAuth consent screen**:
   - Choose **External** → fill app name (`Æ Mail`) and your email.
   - Under **Scopes**, add: `https://www.googleapis.com/auth/gmail.modify`.
   - Under **Test users**, add your own Gmail address.
4. Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID**:
   - Type: **Android**
   - Package name: `com.aemail.app`
   - SHA-1 fingerprint: get it from your debug keystore (`keytool -list -v -keystore ~/.android/debug.keystore`) or Android Studio's `signingReport`.
5. Open **Æ Mail** on your phone and tap **Sign in with Google**!

---

## 3) Enable Instant Zero-Battery Push (`Gmail Pub/Sub → FCM`)

1. Open [Firebase Console](https://console.firebase.google.com/) and link your Google Cloud project.
2. Add an **Android app** with package name `com.aemail.app`.
3. Download **`google-services.json`** into `app/google-services.json` *(note: keep it gitignored)*.
4. In `app/build.gradle.kts`, uncomment:
   ```kotlin
   alias(libs.plugins.google.services)
   ```
5. In Google Cloud **Pub/Sub**:
   - Create a topic (e.g., `gmail-push`).
   - Grant **Publisher** role to `gmail-api-push@system.gserviceaccount.com`.
6. Deploy `push-backend/` to **Google Cloud Run** (Free Tier) with:
   - `GOOGLE_APPLICATION_CREDENTIALS` pointing to your Firebase Admin service account JSON.
   - `FCM_DEVICE_TOKEN` set to your phone's Æ Mail FCM token.
7. Point your Pub/Sub push subscription URL to `https://<your-cloud-run-url>/pubsub`.
8. Call Gmail's `users.watch` API once (and renew every 6 days via Cloud Scheduler free tier):
   ```json
   POST https://gmail.googleapis.com/gmail/v1/users/me/watch
   {
     "topicName": "projects/<PROJECT_ID>/topics/gmail-push",
     "labelIds": ["INBOX"]
   }
   ```
