# FreeIP 1.1

Android application ID: `ir.freeip`

## Features
- Dark interface.
- Public IP lookup using ipify, with Cloudflare trace fallback.
- Basic checks: Google, Cloudflare and GitHub.
- Full checks: Basic + Telegram, WhatsApp Web and Instagram.
- Automatic search loop: checks endpoints, then waits for a changed public IP or a manual Continue action before retrying.
- Stop button cancels the running search.
- Opens Android's Internet connectivity panel to let the user manually toggle mobile data.
- Stores up to 40 test sessions locally.

## Android limitation
A normal third-party app on Android 13 cannot silently switch mobile data off and on. FreeIP does not claim to do this. The user must toggle mobile data in Android settings. Automatic retry occurs when a changed public IP is detected; if the carrier assigns the same IP, use the in-app Continue button.

For best results, turn Wi-Fi off and use mobile data while testing. The Android connectivity panel may vary by device and manufacturer.

## WhatsApp test meaning
The WhatsApp Web test is considered successful only for HTTP 2xx/3xx responses. This verifies that the tested web endpoint responded; it does not prove that the WhatsApp app can log in, send messages, or load all content.

## Build
GitHub Actions builds a debug APK on every push to `main`. Download the artifact from the latest successful workflow run.
