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

### Step 1: Start Local Bridge in Termux / Ubuntu Proot
1. Copy `scripts/termux-start-bridge.sh` into `~/.antigravityx/termux-start-bridge.sh` in Termux and mark executable (`chmod +x`).
2. Ensure `allow-external-apps=true` is enabled in `~/.termux/termux.properties` (so the Android app can wake the bridge via `com.termux.RUN_COMMAND`).
3. Start the bridge inside Ubuntu proot (or tap **Wake Termux** in the app):
   ```bash
   node bridge/bin/agx-bridge.mjs
   ```
   The bridge binds strictly to `127.0.0.1:47291` and writes a 32-byte random session token (mode `0600`) to `~/.gemini/antigravityx/bridge.token`.

### Step 2: Install APK from GitHub Actions
1. Open the repository **Actions** tab and select the latest green **Android 16 APK CI** workflow run.
2. Download the `antigravityx-debug-apk` artifact (`app-debug.apk`) and install it on Android 12-16 (API 31-36).

### Step 3: Connect & Sign In with Google OAuth
1. Open **AntiGravityX** on Android.
2. If prompted for the local session token, paste the contents of `~/.gemini/antigravityx/bridge.token`.
3. Tap **Sign in with Google** to launch the official `agy acp --login` flow in Chrome Custom Tabs. No third-party OAuth proxies or token extraction are used.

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
