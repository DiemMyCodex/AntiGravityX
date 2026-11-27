#!/usr/bin/env bash
set -euo pipefail

# One-command setup for Termux / Ubuntu ARM64 proot:
# 1) Enables allow-external-apps=true in ~/.termux/termux.properties (preserving existing settings)
# 2) Installs ~/.antigravityx/termux-start-bridge.sh (+ optional Termux:Boot auto-start)
# 3) Starts the loopback bridge and launches antigravityx://pair deep-link (or copies URI to clipboard)

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
if [[ -d "/data/data/com.termux/files/home" ]]; then
  TERMUX_HOME="/data/data/com.termux/files/home"
else
  TERMUX_HOME="${HOME}"
fi
AGX_LOCAL_DIR="${TERMUX_HOME}/.antigravityx"
AGX_LAUNCHER="${AGX_LOCAL_DIR}/termux-start-bridge.sh"
TERMUX_DIR="${TERMUX_HOME}/.termux"
TERMUX_PROPS="${TERMUX_DIR}/termux.properties"
TERMUX_BOOT_DIR="${TERMUX_DIR}/boot"
TOKEN_FILE="${AGX_TOKEN_PATH:-${HOME}/.gemini/antigravityx/bridge.token}"

echo "== AntiGravityX Quick Termux Setup =="

# 1. Configure Termux RUN_COMMAND permission if on Termux or ~/.termux exists
if [[ -d "/data/data/com.termux" || -d "${TERMUX_DIR}" ]]; then
  mkdir -p "${TERMUX_DIR}"
  if [[ -f "${TERMUX_PROPS}" ]]; then
    if grep -qE '^\s*#?\s*allow-external-apps\s*=' "${TERMUX_PROPS}"; then
      sed -i -E 's/^\s*#?\s*allow-external-apps\s*=.*/allow-external-apps=true/' "${TERMUX_PROPS}"
    else
      printf '\nallow-external-apps=true\n' >> "${TERMUX_PROPS}"
    fi
  else
    printf 'allow-external-apps=true\n' > "${TERMUX_PROPS}"
  fi
  chmod 600 "${TERMUX_PROPS}" 2>/dev/null || true

  if command -v termux-reload-settings >/dev/null 2>&1; then
    termux-reload-settings || true
  fi
  echo "[1/4] Enabled allow-external-apps=true in ${TERMUX_PROPS}"

  mkdir -p "${TERMUX_BOOT_DIR}"
  cat > "${TERMUX_BOOT_DIR}/antigravityx-bridge.sh" <<EOF
#!/data/data/com.termux/files/usr/bin/bash
exec "${AGX_LAUNCHER}"
EOF
  chmod +x "${TERMUX_BOOT_DIR}/antigravityx-bridge.sh"
  echo "[2/4] Installed Termux:Boot auto-start script"
else
  echo "[1/4] Non-Termux Linux detected; skipping ~/.termux/termux.properties"
  echo "[2/4] Skipping Termux:Boot script"
fi

# 2. Install launcher script
mkdir -p "${AGX_LOCAL_DIR}"
chmod 700 "${AGX_LOCAL_DIR}" 2>/dev/null || true
cp "${REPO_DIR}/scripts/termux-start-bridge.sh" "${AGX_LAUNCHER}"
chmod +x "${AGX_LAUNCHER}"
echo "[3/4] Installed ${AGX_LAUNCHER}"

# 3. Start bridge if not already listening
AGX_REPO_DIR="${REPO_DIR}" "${AGX_LAUNCHER}"
echo "[4/4] Loopback bridge active on 127.0.0.1:${AGX_BRIDGE_PORT:-47291}"

# 4. Pair seamlessly via deep link or clipboard without echoing raw token in logs
PROOT_TOKEN="${HOME}/.gemini/antigravityx/bridge.token"
if [[ ! -f "${TOKEN_FILE}" && -f "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/ubuntu/root/.gemini/antigravityx/bridge.token" ]]; then
  TOKEN_FILE="/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/ubuntu/root/.gemini/antigravityx/bridge.token"
elif [[ ! -f "${TOKEN_FILE}" && -f "${PROOT_TOKEN}" ]]; then
  TOKEN_FILE="${PROOT_TOKEN}"
fi

if [[ -f "${TOKEN_FILE}" ]]; then
  RAW_TOKEN="$(tr -d '[:space:]' < "${TOKEN_FILE}")"
  if [[ -n "${RAW_TOKEN}" ]]; then
    PAIR_URI="antigravityx://pair?token=${RAW_TOKEN}"
    if command -v termux-clipboard-set >/dev/null 2>&1; then
      printf '%s' "${PAIR_URI}" | termux-clipboard-set || true
      echo "Pairing link copied to Android clipboard. Return to AntiGravityX and tap Paste/Auto-Pair."
    fi
    if command -v termux-open-url >/dev/null 2>&1; then
      termux-open-url "${PAIR_URI}" >/dev/null 2>&1 || true
      echo "Launched AntiGravityX pairing deep-link."
    else
      echo "Token stored securely at ${TOKEN_FILE} (mode 0600)."
    fi
  fi
fi
