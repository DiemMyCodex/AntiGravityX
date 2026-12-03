<div align="center">

<img src="assets/icon/antigravity-icon.svg" alt="AntiGravityX app icon" width="112">

# AntiGravityX

**Android AI coding workspace powered by the AntiGem standalone core, styled with the AntiGravityX identity and Claude Dark theme.**

[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Go](https://img.shields.io/badge/Bridge-Go-00ADD8?style=flat-square&logo=go&logoColor=white)](https://go.dev)
[![License](https://img.shields.io/badge/License-GPLv3-blue?style=flat-square)](LICENSE)

</div>

## Overview

**AntiGravityX** brings multi-agent AI coding (**Antigravity**, **Claude Code**, **OpenCode**, **Codex**, and local on-device models), a native Termux-based Linux environment, code editor, Git client, and agent-controlled browser into a single Android app.

### Key Differences from Upstream
- **Package IDs (10-byte Termux relocation compatible):** `ai.antigrx` (release) and `ai.agxdev1` (debug), allowing side-by-side installation with `ai.antigem` and `com.termux`.
- **Isolated Local Ports:** `1336 / 1337 / 8867` (release) and `1338 / 1339 / 8868` (debug) to avoid port conflicts.
- **Claude Dark Default Theme:** Matte charcoal palette (`#0D0D0D`, `#191918`, `#1F1F1D`, `#242422`) with terracotta accents (`#BC5534` / `#D97757`), `ClaudeSerif` headings, and the 12-ray `ClaudeSunburstGlyph`.
- **AntiGravityX Launcher Icon & Splash:** Adaptive launcher icon sourced from `assets/icon/` with matching `#0D0D0D` splash background.

## Building via GitHub Actions

Push to `main` or trigger **AntiGravityX Android APK CI** (`workflow_dispatch`) to build:
- `antigravityx-debug-apk`: Debug APK (`ai.agxdev1`, includes chroot bridge and bundled `netcap`).
- `antigravityx-release-apk`: Signed Release APK (`ai.antigrx`), built when `KEYSTORE_BASE64` (or `RELEASE_KEYSTORE_BASE64`) is configured in repository secrets.

## Local Build Commands

```bash
chmod +x gradlew scripts/build_all_apks.sh
./scripts/build_all_apks.sh
```

## License & Attribution

Licensed under the [GNU General Public License v3.0](LICENSE). Built on top of the open-source [SantoshKurmi/antigem](https://github.com/SantoshKurmi/antigem) project (`standalone` branch) and [termux/TermuxAm](https://github.com/termux/TermuxAm).
