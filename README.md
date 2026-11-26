# AntiGravityX

Native Android 16 (API 36) Kotlin + Jetpack Compose optical client for the official Antigravity CLI (`agy acp --stdio`, v1.5.18+), communicating over a strict loopback (`127.0.0.1:47291`) HTTP + WebSocket bridge running inside Termux / Ubuntu ARM64 proot.

## Architecture

```text
+----------------------------------------------------+
| Android 16 App (dev.antigravityx)                  |
|  - AgxTheme (CrystalLight/AlbumWarm/Obsidian/Char) |
|  - ChatScreen, OverviewStatsCard, SessionDrawer    |
|  - StarryEffortSlider, ContextVial, PixelMascots   |
|  - BridgeClient (OkHttp HTTP + WS, X-AGX-Token)    |
+--------------------------+-------------------------+
                           | http://127.0.0.1:47291
                           | ws://127.0.0.1:47291/ws
+--------------------------v-------------------------+
| Local Loopback Bridge (Termux / Ubuntu ARM64 proot)|
|  - bridge/bin/agx-bridge.mjs (0600 hex token)      |
|  - bridge/src/server.mjs (Node 20+ native RFC6455) |
|  - bridge/src/acp-client.mjs -> agy acp --stdio    |
|  - bridge/src/models.mjs     -> agy models         |
|  - bridge/src/stats.mjs      -> transcript.jsonl   |
|  - bridge/src/auth.mjs       -> agy acp --login    |
+----------------------------------------------------+
```

## Quick Start (3 Steps / 3 Buoc Cai Dat)

### Step 1: One-Command Bridge Setup in Termux / Ubuntu Proot
Run the guided setup script once inside Termux (or Ubuntu proot):
```bash
bash /root/workspaces/AntiGravityX/scripts/termux-setup.sh
```
This automatically enables `allow-external-apps=true` in `~/.termux/termux.properties`, installs `~/.antigravityx/termux-start-bridge.sh` (plus Termux:Boot auto-start), binds the loopback bridge to `127.0.0.1:47291`, persists a `0600` token at `~/.gemini/antigravityx/bridge.token` across restarts, and triggers `antigravityx://pair?token=...` (or copies the pairing URI to your clipboard).

### Step 2: Install APK from GitHub Actions
1. Open the repository **Actions** tab and select the latest green **Android 16 APK CI** workflow run.
2. Download the `antigravityx-apk` artifact (`app-debug.apk`) and install it on Android 12-16 (API 31-36).

### Step 3: Connect & Sign In with Google OAuth
1. Open **AntiGravityX** on Android — use **1-Tap Auto-Pair & Wake Termux**, **Copy 1-Line Setup**, or tap **Paste Token** if the pairing link was copied.
2. Tap **Sign in with Google** to launch the official `agy acp --login` flow in Chrome Custom Tabs. No third-party OAuth proxies or token extraction are used.

## Verified Commands

### Bridge Unit Tests (Node 20+, zero external deps)
```bash
node --test bridge/test/*.test.mjs
bash -n scripts/termux-start-bridge.sh
```

### Android Adaptive Icon Staging & CI Checks
```bash
node scripts/gen-launcher-icons.mjs
gradle :app:testDebugUnitTest :app:assembleDebug
```

## Security & Forward Compatibility
- **Loopback Only:** Bridge refuses non-loopback hosts; Android `network_security_config.xml` permits cleartext exclusively for `127.0.0.1` and `localhost`.
- **Zero Secret Logging:** Bearer tokens are stored with `0600` permissions on disk and redacted from error payloads.
- **Forward Compatible (`agy 1.5.19+`):** Unknown JSON-RPC updates route to an `UnknownEvent` fallback card instead of crashing, and models are fetched live from `agy models`.
- **0fps Idle Motion:** All shader/canvas effects freeze cleanly when `TurnState == Idle` or Reduced Motion is enabled.

## Notice
AntiGravityX is an independent open-source mobile UI wrapper for the locally installed official `agy` CLI. The Google Antigravity icon asset is used solely for local client identification; this project is not affiliated with or endorsed by Google.
