# Spec: AntiGravityX (Android 16 Optical UI for Antigravity CLI)

## 1. Goal & Non-Goals
- **Goal:** Build **AntiGravityX**, a native Android 16 (API 36) Kotlin + Jetpack Compose client with Obsidian-Prism-inspired Optical UI and damped-spring motion, powered locally by the official `agy acp --stdio` binary (`v1.5.18+`) inside Termux/Ubuntu ARM64 proot via a loopback WebSocket/HTTP bridge (`127.0.0.1`), built 100% via GitHub Actions CI APK workflow.
- **Core Capabilities:** Official Google OAuth via `agy acp --login` (opened in Chrome Custom Tabs), full Antigravity tool execution (`read`/`write`/`edit`/`run_command`) with interactive Approve/Deny cards, live model picker from `agy models`, starry purple reasoning slider (`low|medium|high|xhigh|max`), 512K liquid context vial, idle-0fps pixel mascots, real Overview stats + heatmap from `~/.gemini/antigravity-cli/brain/*/transcript.jsonl`, and official Google Antigravity adaptive launcher icon.
- **Non-Goals:** No patching/forking `agy` binary, no third-party OAuth proxies or token extraction, no bundling Ubuntu rootfs inside APK, no `0.0.0.0` LAN binding, no hardcoded model lists, no emoji in UI.

## 2. File Impact Map
| File | Action | Single Responsibility |
|---|---|---|
| `bridge/package.json` | create | Bridge Node ESM package metadata & test script |
| `bridge/src/acp-client.mjs` | create | Spawn/manage `agy acp --stdio`, JSON-RPC 2.0 framing, idle auto-sleep |
| `bridge/src/models.mjs` | create | Parse live `agy models` into family groups and effort tiers |
| `bridge/src/stats.mjs` | create | Aggregate Overview stats, real cache hit %, and daily heatmap from transcripts |
| `bridge/src/auth.mjs` | create | Trigger `agy acp --login`, extract OAuth URL safely (redact tokens) |
| `bridge/src/server.mjs` | create | Loopback `127.0.0.1:47291` HTTP+WS server with per-session Bearer token |
| `bridge/bin/agx-bridge.mjs` | create | CLI entrypoint with PID/token file (`0600`) and graceful shutdown |
| `scripts/termux-start-bridge.sh` | create | Termux `RUN_COMMAND` / `Termux:Boot` idempotent launcher into Ubuntu proot |
| `scripts/gen-launcher-icons.mjs` | create | Verify/stage adaptive launcher assets from `assets/icon/antigravity-logo.png` |
| `app/build.gradle.kts` & root Gradle files | create | Android 16 (`compileSdk=36`, `targetSdk=36`, `minSdk=31`), Compose BOM, OkHttp, Kotlinx Serialization, Immutable Collections |
| `app/src/main/AndroidManifest.xml` | create | Loopback-only network security config, Termux `RUN_COMMAND` permission, adaptive icon |
| `app/src/main/java/dev/antigravityx/model/AgxModels.kt` | create | `@Immutable` domain models, UI state machine, ACP event sealed hierarchy |
| `app/src/main/java/dev/antigravityx/data/BridgeClient.kt` | create | OkHttp WS/HTTP client, exponential backoff reconnect, defensive JSON parsing |
| `app/src/main/java/dev/antigravityx/data/TermuxLauncher.kt` | create | Dispatch Termux `RUN_COMMAND` intent to wake local bridge |
| `app/src/main/java/dev/antigravityx/data/OAuthTabHelper.kt` | create | Launch Google OAuth URL in Chrome Custom Tabs |
| `app/src/main/java/dev/antigravityx/ui/theme/AgxTokens.kt` | create | Centralized spacing, typography, elevation, and 4 optical color palettes |
| `app/src/main/java/dev/antigravityx/ui/theme/AgxTheme.kt` | create | Theme provider (`ObsidianDark`, `CharcoalWarm`, `CrystalLight`, `AlbumWarm`) |
| `app/src/main/java/dev/antigravityx/ui/motion/SpringSpec.kt` | create | Damped-spring presets (`stiffness=480f`, `dampingRatio=0.80f`) + reduced-motion gate |
| `app/src/main/java/dev/antigravityx/ui/components/OpticalSurface.kt` | create | GPU-only glass container (`graphicsLayer`, `RenderEffect` blur on API 31+) |
| `app/src/main/java/dev/antigravityx/ui/components/StarryEffortSlider.kt` | create | Purple starry reasoning slider (`Low..Max`) with AGSL/Canvas stars + haptics |
| `app/src/main/java/dev/antigravityx/ui/components/ModelPickerSheet.kt` | create | Bottom sheet displaying live models, status pills, and effort slider |
| `app/src/main/java/dev/antigravityx/ui/components/ContextVial.kt` | create | 512K liquid context vial (shallow-water wave while active, 0fps when idle) |
| `app/src/main/java/dev/antigravityx/ui/components/PixelMascotBar.kt` | create | Vector/pixel-grid mascots on composer top edge (react to typing/thinking, 0fps idle) |
| `app/src/main/java/dev/antigravityx/ui/screens/OverviewStatsCard.kt` | create | 2x3 metric cards (Conversations, Messages, Tokens, Active Days, Cache Hit %, Top Model) + Heatmap |
| `app/src/main/java/dev/antigravityx/ui/screens/SessionDrawer.kt` | create | Left swipe drawer for Projects, Sessions (`session/list`), New Chat, Settings |
| `app/src/main/java/dev/antigravityx/ui/screens/SettingsSheet.kt` | create | Theme switcher, Wallpaper opacity, Reduced Motion, Bridge status & `agy update` trigger |
| `app/src/main/java/dev/antigravityx/ui/screens/ChatScreen.kt` | create | `LazyColumn(key = { it.id })` chat stream, collapsible thoughts, overview header |
| `app/src/main/java/dev/antigravityx/ui/components/ToolCallCard.kt` | create | Expandable tool execution & unified diff card + unknown-event fallback |
| `app/src/main/java/dev/antigravityx/ui/components/PermissionDialog.kt` | create | Interactive Approve Once / Approve Session / Deny sheet for ACP permission requests |
| `app/src/main/java/dev/antigravityx/ui/components/ComposerBar.kt` | create | Floating glass input bar integrating PixelMascotBar, ContextVial, Model chip, Send/Stop |
| `app/src/main/java/dev/antigravityx/viewmodel/AgxViewModel.kt` | create | Unidirectional `StateFlow` reducer binding `BridgeClient` and UI actions |
| `app/src/main/java/dev/antigravityx/MainActivity.kt` | create | Edge-to-edge Android 16 activity host wiring `AgxTheme`, Drawer, Chat, OAuth |
| `.github/workflows/android-apk.yml` | create | Cached JDK 17 + Gradle + Android SDK 36 CI workflow uploading debug & signed release APK |

## 3. Data Contracts & State
- **Verified ACP JSON-RPC (`agy acp --stdio` v1.5.18):**
  - `initialize` -> `{ protocolVersion: 1, agentInfo: { name, version }, agentCapabilities: { loadSession, promptCapabilities: { image, embeddedContext }, sessionCapabilities: { resume, close, load, list, additionalDirectories } }, authMethods: [{ id: "oauth-personal", ... }] }`
  - `session/list` -> `{ sessions: [{ sessionId, cwd, title, updatedAt }] }`
  - `session/new`, `session/load`, `session/prompt`, `session/cancel`, plus server notifications `session/update` and tool approval `session/request_permission`.
- **Bridge HTTP/WS (`http://127.0.0.1:47291`, header `X-AGX-Token: <hex64>`):**
  - `GET /health` -> `{ ok: boolean, agyVersion: string, protocolVersion: number, authenticated: boolean }`
  - `GET /models` -> `{ models: [{ id, label, family, effort, badge }] }`
  - `GET /stats?days=30` -> `{ conversations: number, messages: number, totalTokens: number, activeDays: number, cacheHitRate: number, topModel: string, heatmap: [{ date: "YYYY-MM-DD", tokens: number, level: 0..4 }], bookEquivalent: number }` (computed from `transcript.jsonl` fields `input_tokens`, `cache_read_tokens`, `output_tokens`, `model`, `created_at`).
  - `POST /auth/login` -> `{ status: "pending", url: string }` (captures official `agy acp --login` URL).
  - `WS /ws?token=<hex64>`:
    - Client -> Bridge: `session.list | session.new | session.load | session.prompt | session.cancel | permission.respond | session.config`
    - Bridge -> Client: `state.sync | thought.delta | text.delta | tool.call | tool.result | permission.request | context.usage | turn.done | unknown.event | error`
- **State Machine:** `ConnectionState`: `Disconnected -> WakingTermux -> Connecting -> AuthRequired(url) | Ready | Error(code)`. `TurnState`: `Idle -> Thinking -> Streaming | WaitingApproval -> Idle | Error(msg)`.

## 4. Edge Cases & Constraints
- **Forward Compatibility (`agy 1.5.19+`):** Never crash on unknown JSON-RPC methods or fields; route unrecognized ACP updates to `unknown.event` fallback card and read models dynamically via `agy models`.
- **Security & Loopback Boundary:** Bridge binds strictly to `127.0.0.1`; token file `~/.gemini/antigravityx/bridge.token` created with mode `0600`; Android `network_security_config.xml` permits cleartext ONLY for `127.0.0.1`; zero secret logging.
- **Battery & 120fps Motion:** Animate ONLY `graphicsLayer` / `offset { }`; clamp radii with `.coerceAtLeast(0.dp)`; freeze all Canvas/AGSL animations to **0fps** when `TurnState == Idle` and keyboard inactive; honor Android Animator Duration Scale (reduced-motion fallback); bridge auto-terminates idle `agy` child process after 15 minutes.
- **Mobile Ergonomics:** Zero horizontal overflow at `375dp`, tap targets `>=48dp`, WCAG AA contrast across all 4 presets, Android 16 edge-to-edge IME insets (`imePadding()`), zero emoji anywhere in UI.

## 5. Verification Gate
- **Bridge local tests (Termux/proot):** `node --test bridge/test/*.test.mjs` -> 100% pass.
- **CI & YAML lint (local):** `bash ~/workspaces/opencode-skills/github-apk-ci-debugger/scripts/ci-doctor.sh . && python3 -c "import yaml; yaml.safe_load(open('.github/workflows/android-apk.yml'))"` -> exit 0.
- **Static hygiene check:** `rg -n "0\.0\.0\.0|ALLOW_ALL" bridge/ app/` returns 0 matches.
- **GitHub Actions CI (100% remote Android 16 build):** `./gradlew :app:testDebugUnitTest :app:assembleDebug` green on `ubuntu-latest` + `actions/upload-artifact@v4` uploads `app/build/outputs/apk/debug/app-debug.apk`.
