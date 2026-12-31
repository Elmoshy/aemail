# Æ Mail (`aemail`)

Ultra-lightweight, zero-ads native Android **Gmail** client built for instant 1-click sign-in and zero-battery push notifications.

- **Stack:** Kotlin · Jetpack Compose · Material 3 (Material You + Dark Mode) · Room · Gmail REST API v1 · FCM Push
- **Package ID:** `com.aemail.app`
- **App Name:** `Æ Mail`

## Build APK via GitHub Actions

Every push to `main` (or manual run under **Actions → Build Æ Mail APK**) automatically builds `AE-Mail-debug.apk` and uploads it as an artifact.

## Setup (OAuth + Instant Push)

See [SETUP_GUIDE.md](SETUP_GUIDE.md) for:
1. 1-click Google OAuth2 sign-in (`com.aemail.app` + SHA-1)
2. Zero-battery Push (`Gmail Pub/Sub → push-backend → high-priority FCM`)
