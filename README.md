# FreeIP

Android application ID: `ir.freeip`

## Current v1 scope
- Reads the public egress IP using ipify, with Cloudflare trace as fallback.
- Basic checks: Google, Cloudflare, GitHub.
- Full checks: Basic + Telegram, WhatsApp Web, Instagram.
- Runs checks once per tap and stops; stores up to 40 IP test sessions locally.
- Provides a manual LTE/3G change guide.

## Important limitations
- A successful HTTP response only confirms that the tested endpoint responded. It does not prove that the corresponding mobile app can log in, send messages, or load all content.
- Android 13 does not grant ordinary apps permission to change preferred radio technology. Automatic LTE/3G switching is not implemented in this initial commit.
- The “IP new / check again” button reads the current public IP; change the network manually first using the guide.

## Build
GitHub Actions builds a debug APK on every push to `main`. Download it from the workflow run's Artifacts section.
