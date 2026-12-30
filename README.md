# KLVPN

Free VPN client for Android — sing-box core, free public servers, no account, no import files.

## Features

- One-tap connect (auto-picks the fastest server)
- Server list from free public sources, with mirrors + cached list + bundled seed list
  so it still works when the list host is blocked
- Saved servers: a server you connected to once is remembered and comes back first
- Ping test per server, sorted fastest-first
- After connecting, the app checks that traffic really flows (exit IP); a dead server is
  dropped automatically and the next one is tried
- Material 3 dark UI

## How it works

- Engine: [sing-box](https://github.com/SagerNet/sing-box) `libbox.aar` (v1.13.12) bundled in `app/libs/`
- Protocols: VLESS (Reality), VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard (WARP)
- Server source: `github.com/Au1rxx/free-vpn-subscriptions` (sing-box JSON, refreshed hourly)
  - tried in order: raw.githubusercontent.com → cdn.jsdelivr.net → raw.gitmirror.com
  - last good list is cached in SharedPreferences
  - `assets/seed.json` is bundled so first launch works offline
- No backend, no analytics, no login

## Download

[Releases → latest → app-debug.apk](https://github.com/kaleedbg-cloud/KLVPN/releases/tag/latest)

Install it, open KLVPN, tap the big button, allow the VPN permission prompt.

## Build

GitHub Actions builds a debug APK on every push to `main` and uploads it to the
`latest` release (Releases → latest).

Local build:

```bash
./gradlew assembleDebug
```

Requires JDK 17 and Android SDK 35.

## Warning

Public servers are run by volunteers and unknown operators. Do not use them for
banking or anything sensitive. VPN use is restricted in some places — follow the
law where you are.
