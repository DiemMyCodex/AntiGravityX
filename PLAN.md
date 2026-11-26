# AntiGravityX — Kế Hoạch Thực Thi & DAG Tickets Cho `/swarm`

> Tài liệu bám sát [spec.md](./spec.md). Mọi ticket cùng Wave có `Owned Files` rời nhau 100% (0 xung đột file khi chạy `/swarm` song song). Toàn bộ build APK Android 16 chạy trên GitHub Actions CI.

## Tổng Quan Kiến Trúc & Lộ Trình Wave

```text
Wave 0 (Foundation - 2 worker song song)
  [T-01] Bridge ACP Core ───────────┐
  [T-02] Android 16 Gradle + Icon + CI ─┐
                                    │   │
Wave 1 (Core Logic - 3 worker song song)│
  [T-03] Bridge Stats/Auth/WS ◄─────┘   │
  [T-04] Android Data/WS/Termux ◄───────┤
  [T-05] Optical Theme/Motion ◄─────────┘
                 │            │
Wave 2 (Obsidian-Prism UI - 3 worker song song)
  [T-06] Starry Slider & Model Sheet ◄── [T-04, T-05]
  [T-07] 512K Vial & Pixel Mascots  ◄─── [T-04, T-05]
  [T-08] Overview Stats & Drawer    ◄─── [T-04, T-05]
                 │
Wave 3 (Chat Workspace - 1 worker)
  [T-09] Chat Screen, Tool/Diff & Approval ◄── [T-04, T-05, T-06, T-07]
                 │
Wave 4 (Fan-In & GitHub CI APK - 1 owner duy nhất)
  [T-10] ViewModel, MainActivity, Push & CI Green ◄── [T-03, T-08, T-09]
```

---

## Danh Sách Tickets (DAG-Ordered, Disjoint Ownership)

### Wave 0 — Nền Tảng (Chạy song song: `T-01`, `T-02`)

```markdown
[T-01] Bridge ACP Core & Live Model Parser | Depends On: None
Owned Files: bridge/package.json, bridge/src/acp-client.mjs, bridge/src/models.mjs, bridge/test/acp-client.test.mjs
Scope:
- Khởi tạo Node ESM package `bridge/package.json` (zero heavy deps hoặc chỉ dùng `ws`).
- `acp-client.mjs`: spawn `agy acp --stdio`, đóng khung JSON-RPC 2.0 theo dòng NDJSON, hỗ trợ `initialize`, `session/list`, `session/new`, `session/load`, `session/prompt`, `session/cancel`, trả lời `session/request_permission`, đẩy notification `session/update` (và fallback `unknown.event` cho event mới ở bản `1.5.19+`), tự ngủ child process sau 15 phút idle.
- `models.mjs`: chạy `agy models` và parse động thành `{ id, label, family, effort, badge }`.
- Unit test mock stdio + parser test trong `bridge/test/acp-client.test.mjs`.
Done-Check: node --test bridge/test/acp-client.test.mjs
```

```markdown
[T-02] Android 16 Gradle Scaffold, Adaptive Icon & GitHub APK CI | Depends On: None
Owned Files: settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradle/wrapper/gradle-wrapper.properties, gradlew, app/build.gradle.kts, app/proguard-rules.pro, app/src/main/AndroidManifest.xml, app/src/main/res/xml/network_security_config.xml, app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml, app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml, app/src/main/res/values/colors.xml, app/src/main/res/values/strings.xml, app/src/main/res/values/themes.xml, scripts/gen-launcher-icons.mjs, .github/workflows/android-apk.yml
Scope:
- Cấu hình Gradle 8.11+, AGP 8.9+, Kotlin 2.1+, Compose Compiler plugin, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 31` (Android 12+ tới Android 16).
- Khai báo dependencies trong `gradle/libs.versions.toml`: Compose BOM, Material3, OkHttp, Kotlinx Serialization JSON, Kotlinx Collections Immutable, AndroidX Browser (Chrome Custom Tabs), Lifecycle ViewModel Compose, JUnit4.
- `AndroidManifest.xml`: bật `network_security_config.xml` (chỉ cho cleartext `127.0.0.1`), khai báo quyền Termux `com.termux.permission.RUN_COMMAND`, `INTERNET`, dùng adaptive icon từ `assets/icon/antigravity-logo.png`.
- `scripts/gen-launcher-icons.mjs` + step trong CI tạo đầy đủ `mipmap-mdpi..xxxhdpi/ic_launcher_foreground.png` sắc nét từ `assets/icon/antigravity-icon.svg` (`rsvg-convert` trên runner Ubuntu CI) hoặc fallback `assets/icon/antigravity-logo.png`.
- `.github/workflows/android-apk.yml`: `chmod +x gradlew`, `actions/setup-java@v4` (JDK 17 Temurin), `gradle/actions/setup-gradle@v4`, chạy `./gradlew :app:testDebugUnitTest :app:assembleDebug`, ký release nếu có GitHub Secrets (`KEYSTORE_BASE64`), upload `.apk` qua `actions/upload-artifact@v4` với `if-no-files-found: error`.
Done-Check: node scripts/gen-launcher-icons.mjs && python3 -c "import yaml; yaml.safe_load(open('.github/workflows/android-apk.yml'))"
```

---

### Wave 1 — Lõi Dữ Liệu & Hệ Thiết Kế (Chạy song song: `T-03`, `T-04`, `T-05`)

```markdown
[T-03] Bridge Stats Aggregator, OAuth Launcher & Loopback Server | Depends On: [T-01]
Owned Files: bridge/src/stats.mjs, bridge/src/auth.mjs, bridge/src/server.mjs, bridge/bin/agx-bridge.mjs, bridge/test/stats.test.mjs, bridge/test/server.test.mjs, scripts/termux-start-bridge.sh
Scope:
- `stats.mjs`: quét `~/.gemini/antigravity-cli/brain/*/transcript.jsonl`, tính số thật: `conversations`, `messages`, `totalTokens`, `activeDays`, `cacheHitRate` (`cache_read_tokens / (input_tokens + cache_read_tokens)`), `topModel`, `heatmap` theo ngày và `bookEquivalent` (~38,900 tokens/cuốn Animal Farm).
- `auth.mjs`: chạy `agy acp --login`, bắt URL đăng nhập Google trả về cho app Android mở Chrome Custom Tabs (không lưu/in raw token).
- `server.mjs` + `bin/agx-bridge.mjs`: bind duy nhất `127.0.0.1:47291`, sinh token ngẫu nhiên 32-byte lưu file mode `0600`, expose `/health`, `/models`, `/stats`, `/auth/login` và `/ws`.
- `scripts/termux-start-bridge.sh`: script idempotent cho Termux `RUN_COMMAND` / `Termux:Boot` khởi động bridge trong Ubuntu proot nếu chưa chạy.
Done-Check: node --test bridge/test/*.test.mjs && bash -n scripts/termux-start-bridge.sh
```

```markdown
[T-04] Android Domain Models, Bridge Client & Termux/OAuth Helpers | Depends On: [T-02]
Owned Files: app/src/main/java/dev/antigravityx/model/AgxModels.kt, app/src/main/java/dev/antigravityx/data/BridgeClient.kt, app/src/main/java/dev/antigravityx/data/TermuxLauncher.kt, app/src/main/java/dev/antigravityx/data/OAuthTabHelper.kt, app/src/test/java/dev/antigravityx/data/BridgeProtocolTest.kt
Scope:
- `AgxModels.kt`: toàn bộ `@Immutable` data class + `ImmutableList` cho `ConnectionState`, `TurnState`, `ChatMessage`, `ToolCallItem`, `PermissionRequest`, `ModelInfo`, `EffortLevel`, `OverviewStats`, `HeatmapCell`, `SessionSummary`.
- `BridgeClient.kt`: OkHttp HTTP + WebSocket client chạy trên `Dispatchers.IO`, tự reconnect exponential backoff, parse JSON phòng thủ (`ignoreUnknownKeys = true`, fallback `UnknownEvent` khi `agy` update).
- `TermuxLauncher.kt`: gửi Intent `com.termux.RUN_COMMAND` kích hoạt `termux-start-bridge.sh` chạy nền.
- `OAuthTabHelper.kt`: mở URL OAuth Google bằng `CustomTabsIntent`.
- `BridgeProtocolTest.kt`: JUnit4 test parse JSON payload thật của `/health`, `/models`, `/stats` và WS events kể cả unknown event.
Done-Check: rg -q "@Immutable" app/src/main/java/dev/antigravityx/model/AgxModels.kt && rg -q "127.0.0.1" app/src/main/java/dev/antigravityx/data/BridgeClient.kt
```

```markdown
[T-05] Optical Design Tokens, 4 Themes & Damped-Spring Motion Engine | Depends On: [T-02]
Owned Files: app/src/main/java/dev/antigravityx/ui/theme/AgxTokens.kt, app/src/main/java/dev/antigravityx/ui/theme/AgxTheme.kt, app/src/main/java/dev/antigravityx/ui/motion/SpringSpec.kt, app/src/main/java/dev/antigravityx/ui/components/OpticalSurface.kt
Scope:
- 4 bộ màu chuẩn Optical UI lấy cảm hứng từ Obsidian Prism (WCAG AA contrast): `CrystalLight` (mặc định như ảnh chụp), `AlbumWarm`, `ObsidianDark`, `CharcoalWarm`.
- `SpringSpec.kt`: preset `spring(dampingRatio = 0.80f, stiffness = 480f)`, helper kiểm tra reduced-motion (Android Animator Duration Scale == 0f).
- `OpticalSurface.kt`: surface kính mờ dùng `graphicsLayer` + `RenderEffect` blur trên Android 12+ (clamp radius `.coerceAtLeast(0.dp)`), nền gradient pastel có tùy chỉnh độ mờ.
Done-Check: rg -q "CrystalLight" app/src/main/java/dev/antigravityx/ui/theme/AgxTheme.kt && rg -q "graphicsLayer" app/src/main/java/dev/antigravityx/ui/components/OpticalSurface.kt
```

---

### Wave 2 — Các Component Đặc Trưng Kiểu Obsidian Prism (Chạy song song: `T-06`, `T-07`, `T-08`)

```markdown
[T-06] Starry Purple Reasoning Slider & Live Model Picker Sheet | Depends On: [T-04, T-05]
Owned Files: app/src/main/java/dev/antigravityx/ui/components/StarryEffortSlider.kt, app/src/main/java/dev/antigravityx/ui/components/ModelPickerSheet.kt
Scope:
- `StarryEffortSlider.kt`: thanh trượt màu tím dải ngân hà có hạt sao lấp lánh (AGSL `RuntimeShader` trên Android 13+/16, fallback Canvas mượt; **idle = 0fps**, chỉ twinkle khi đang kéo hoặc vừa mở sheet), kéo mượt giữa `Low / Medium / High / XHigh / Max`, rung `HapticFeedbackType.TextHandleMove` qua mỗi nấc, nút kéo >=48dp.
- `ModelPickerSheet.kt`: bottom sheet kiểu dropdown trong ảnh — icon hình học vector (0 emoji), tên model động từ `BridgeClient`, pill trạng thái (`New`, `Leaving Soon`, `Notice`), tích chọn và gắn `StarryEffortSlider` + nút `View Usage` ở đáy.
Done-Check: rg -q "RuntimeShader|drawCircle" app/src/main/java/dev/antigravityx/ui/components/StarryEffortSlider.kt && rg -q "HapticFeedback" app/src/main/java/dev/antigravityx/ui/components/StarryEffortSlider.kt
```

```markdown
[T-07] 512K Liquid Context Vial & Idle-0fps Pixel Mascots | Depends On: [T-04, T-05]
Owned Files: app/src/main/java/dev/antigravityx/ui/components/ContextVial.kt, app/src/main/java/dev/antigravityx/ui/components/PixelMascotBar.kt
Scope:
- `ContextVial.kt`: ống nghiệm thủy tinh nhỏ cạnh ô nhập liệu hiển thị % context (trên mốc 512K), sóng chất lỏng dao động nhẹ khi đang nhận token, **đóng băng 0fps khi idle**, chạm vào mở popover phân tách input/cache/output tokens.
- `PixelMascotBar.kt`: vẽ 3 pixel mascots (mèo tím, robot cam, cua mini) bằng lưới `drawRect` sắc nét ngồi trên mép trên ô chat, nhún nhảy theo `TurnState` (`Thinking`/`Streaming`) và tự dừng về **0fps** khi `Idle` hoặc bật reduced-motion.
Done-Check: rg -q "drawRect" app/src/main/java/dev/antigravityx/ui/components/PixelMascotBar.kt && rg -q "isActive|isStreaming" app/src/main/java/dev/antigravityx/ui/components/ContextVial.kt
```

```markdown
[T-08] Overview Stats Dashboard, Heatmap, Session Drawer & Settings | Depends On: [T-04, T-05]
Owned Files: app/src/main/java/dev/antigravityx/ui/screens/OverviewStatsCard.kt, app/src/main/java/dev/antigravityx/ui/screens/SessionDrawer.kt, app/src/main/java/dev/antigravityx/ui/screens/SettingsSheet.kt
Scope:
- `OverviewStatsCard.kt`: bố cục mobile-first 2 cột x 3 hàng cho 6 thẻ số liệu thật (`Hội thoại`, `Tin nhắn`, `Tổng Token`, `Ngày hoạt động`, `Cache Hit %`, `Model hay dùng nhất`), lọc `Tất cả / 30 ngày / 7 ngày`, biểu đồ Heatmap và dòng quy đổi số cuốn sách.
- `SessionDrawer.kt`: ngăn kéo vuốt từ mép trái (`ModalDrawerSheet`) gồm `Hội thoại mới`, danh sách `Sessions` thật từ `session/list` kèm thời gian cập nhật, nhóm theo thư mục dự án, nút mở `Cài đặt` ở đáy.
- `SettingsSheet.kt`: chọn 4 theme optical, bật/tắt Reduced Motion, hiển thị phiên bản `agy` đang chạy, trạng thái kết nối Bridge (`127.0.0.1`), nút đăng nhập lại Google OAuth và nút chạy kiểm tra update.
Done-Check: rg -q "cacheHitRate" app/src/main/java/dev/antigravityx/ui/screens/OverviewStatsCard.kt && rg -q "ModalDrawerSheet" app/src/main/java/dev/antigravityx/ui/screens/SessionDrawer.kt
```

---

### Wave 3 — Màn Hình Chat & Tool Approval (1 worker: `T-09`)

```markdown
[T-09] Chat Timeline, Tool/Diff Cards, Approval Dialog & Composer | Depends On: [T-04, T-05, T-06, T-07]
Owned Files: app/src/main/java/dev/antigravityx/ui/screens/ChatScreen.kt, app/src/main/java/dev/antigravityx/ui/components/ToolCallCard.kt, app/src/main/java/dev/antigravityx/ui/components/PermissionDialog.kt, app/src/main/java/dev/antigravityx/ui/components/ComposerBar.kt
Scope:
- `ChatScreen.kt`: khi chưa có tin nhắn hiển thị lời chào + `OverviewStatsCard`; khi có hội thoại hiển thị `LazyColumn(key = { it.id })` với khối Thinking thu gọn được, streaming text tách ở leaf composable tránh recompose toàn danh sách, và `imePadding()` chuẩn Android 16.
- `ToolCallCard.kt`: card gọn hiển thị trạng thái `read_file` / `edit_file` (highlight diff +/-) / `write_file` / `run_command` và fallback card cho `UnknownEvent`.
- `PermissionDialog.kt`: modal sheet cho phép duyệt `Approve Once`, `Approve Session`, hoặc `Deny` khi `agy` xin quyền sửa file / chạy lệnh.
- `ComposerBar.kt`: thanh nhập liệu nổi glassmorphism gắn `PixelMascotBar` trên nóc, `ContextVial`, chip chọn model (mở `ModelPickerSheet`), nút chế độ (`Default`/`Auto`/`Plan`), nút Gửi/Dừng (`>=48dp`).
Done-Check: rg -q "LazyColumn" app/src/main/java/dev/antigravityx/ui/screens/ChatScreen.kt && rg -q "imePadding" app/src/main/java/dev/antigravityx/ui/screens/ChatScreen.kt
```

---

### Wave 4 — Fan-In Tích Hợp & Build APK Trên GitHub Actions (1 owner duy nhất: `T-10`)

```markdown
[T-10] Fan-In ViewModel, MainActivity Wiring & GitHub Actions APK Gate | Depends On: [T-03, T-08, T-09]
Owned Files: app/src/main/java/dev/antigravityx/viewmodel/AgxViewModel.kt, app/src/main/java/dev/antigravityx/MainActivity.kt, README.md
Scope:
- `AgxViewModel.kt`: nối toàn bộ `BridgeClient`, `TermuxLauncher`, `OAuthTabHelper` thành unidirectional `StateFlow` phục vụ `ChatScreen`, `SessionDrawer`, `ModelPickerSheet`, `SettingsSheet`, `OverviewStatsCard`.
- `MainActivity.kt`: bật `enableEdgeToEdge()`, đọc token/cổng cầu nối, tự xử lý trạng thái `Disconnected` (1 chạm đánh thức Termux), `AuthRequired` (mở Chrome Custom Tabs), và `Ready`.
- `README.md`: hướng dẫn cài đặt 3 bước trên Termux + tải APK từ GitHub Actions Artifact.
- Kiểm tra tổng thể, init git + tạo repo GitHub (`DiemMyCodex/AntiGravityX` private hoặc theo lựa chọn user), push code, theo dõi GitHub Actions workflow `.github/workflows/android-apk.yml` cho tới khi xanh 100% và sinh file `.apk` artifact.
Done-Check: node --test bridge/test/*.test.mjs && bash ~/workspaces/opencode-skills/github-apk-ci-debugger/scripts/ci-doctor.sh . && python3 -c "import yaml; yaml.safe_load(open('.github/workflows/android-apk.yml'))"
```

---

## Kiểm Tra Chống Trùng File Trước Khi Chạy `/swarm`

| Wave | Tickets Song Song | Giao Tập `Owned Files` | Chu Trình DAG |
|---|---|---|---|
| Wave 0 | `T-01`, `T-02` | Rỗng (`bridge/*` vs root Gradle/`app/res`/`.github`) | Không |
| Wave 1 | `T-03`, `T-04`, `T-05` | Rỗng (`bridge/*` vs `model/data` vs `ui/theme/motion`) | Không |
| Wave 2 | `T-06`, `T-07`, `T-08` | Rỗng (`Slider/Picker` vs `Vial/Mascot` vs `Overview/Drawer/Settings`) | Không |
| Wave 3 | `T-09` | 1 worker | Không |
| Wave 4 | `T-10` | 1 worker (Fan-In cuối) | Không |

---

## Prompt Mẫu Để Copy Chạy `/swarm` Ngay

Sau khi mày gõ `/swarm`, dán đoạn này để Coordinator tự phân chia worker chạy song song theo từng Wave:

```text
Đọc /root/workspaces/AntiGravityX/spec.md và /root/workspaces/AntiGravityX/PLAN.md.
Thực thi đầy đủ các ticket [T-01] đến [T-10] đúng theo DAG Wave 0 -> Wave 4.
Luật cứng:
1. Mỗi worker chỉ được sửa đúng danh sách Owned Files của ticket mình, tuyệt đối không đụng file ngoài phạm vi.
2. Chạy Done-Check của từng ticket trước khi báo hoàn thành Wave và mở khóa Wave kế tiếp.
3. Không dùng emoji trong UI, không bind 0.0.0.0, không hardcode token/secret, mọi animation Canvas/AGSL phải đóng băng 0fps khi Idle.
4. Ở [T-10], sau khi chạy sạch test bridge và ci-doctor.sh, hỏi xác nhận repo private/public rồi push lên GitHub và theo dõi workflow android-apk.yml đến khi build ra file .apk xanh 100%.
```
