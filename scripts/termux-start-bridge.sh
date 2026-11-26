#!/usr/bin/env bash
set -euo pipefail

# Idempotent Termux RUN_COMMAND / Termux:Boot launcher for AntiGravityX loopback bridge.
# Starts bridge/bin/agx-bridge.mjs inside Ubuntu ARM64 proot if 127.0.0.1:47291 is not yet listening.
# Supports optional `--pair-token <token>` or `--pair-token-file <path>` (only applied via 0600 file).

AGX_BRIDGE_HOST="127.0.0.1"
AGX_BRIDGE_PORT="${AGX_BRIDGE_PORT:-47291}"
AGX_PROOT_DISTRO="${AGX_PROOT_DISTRO:-ubuntu}"
AGX_LOG_DIR="${HOME}/.antigravityx"
AGX_LOG_FILE="${AGX_LOG_DIR}/bridge.log"
PAIR_TOKEN=""
PAIR_TOKEN_FILE=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --pair-token)
      PAIR_TOKEN="${2:-}"
      shift 2
      ;;
    --pair-token-file)
      PAIR_TOKEN_FILE="${2:-}"
      shift 2
      ;;
    *)
      shift
      ;;
  esac
done

mkdir -p "${AGX_LOG_DIR}"
chmod 700 "${AGX_LOG_DIR}" 2>/dev/null || true

resolve_repo_dir() {
  local candidates=(
    "${AGX_REPO_DIR:-}"
    "/root/workspaces/AntiGravityX"
    "${HOME}/workspaces/AntiGravityX"
    "${HOME}/AntiGravityX"
  )
  local c
  for c in "${candidates[@]}"; do
    if [[ -n "${c}" && -f "${c}/bridge/bin/agx-bridge.mjs" ]]; then
      printf '%s' "${c}"
      return 0
    fi
  done
  printf '%s' "/root/workspaces/AntiGravityX"
}

AGX_REPO_DIR="$(resolve_repo_dir)"
AGX_BRIDGE_ENTRY="${AGX_BRIDGE_ENTRY:-${AGX_REPO_DIR}/bridge/bin/agx-bridge.mjs}"

is_bridge_listening() {
  if command -v curl >/dev/null 2>&1; then
    local code
    code="$(curl -s -o /dev/null -w '%{http_code}' --connect-timeout 1 --max-time 2 "http://${AGX_BRIDGE_HOST}:${AGX_BRIDGE_PORT}/health" 2>/dev/null || true)"
    if [[ "${code}" == "200" || "${code}" == "401" ]]; then
      return 0
    fi
  fi

  if (exec 3<>"/dev/tcp/${AGX_BRIDGE_HOST}/${AGX_BRIDGE_PORT}") 2>/dev/null; then
    exec 3>&-
    return 0
  fi

  return 1
}

wait_for_bridge() {
  local max_tries="${1:-20}"
  local i
  for ((i = 0; i < max_tries; i += 1)); do
    if is_bridge_listening; then
      return 0
    fi
    sleep 0.25
  done
  return 1
}

stage_pair_token_file() {
  local target_token_path="$1"
  local candidate=""
  if [[ -n "${PAIR_TOKEN}" ]]; then
    candidate="${PAIR_TOKEN}"
  elif [[ -n "${PAIR_TOKEN_FILE}" && -f "${PAIR_TOKEN_FILE}" ]]; then
    candidate="$(cat "${PAIR_TOKEN_FILE}" 2>/dev/null || true)"
    rm -f "${PAIR_TOKEN_FILE}" 2>/dev/null || true
  fi
  candidate="$(printf '%s' "${candidate}" | tr -d '[:space:]')"
  if [[ "${#candidate}" -ge 32 ]]; then
    local dir
    dir="$(dirname "${target_token_path}")"
    mkdir -p "${dir}"
    chmod 700 "${dir}" 2>/dev/null || true
    umask 077
    printf '%s\n' "${candidate}" > "${target_token_path}"
    chmod 600 "${target_token_path}" 2>/dev/null || true
  fi
}

if is_bridge_listening; then
  exit 0
fi

# Case 1: Already running inside Ubuntu proot (or Linux environment with node + bridge entry)
if [[ -f "${AGX_BRIDGE_ENTRY}" ]] && command -v node >/dev/null 2>&1; then
  stage_pair_token_file "${AGX_TOKEN_PATH:-${HOME}/.gemini/antigravityx/bridge.token}"
  nohup env AGX_BRIDGE_PORT="${AGX_BRIDGE_PORT}" node "${AGX_BRIDGE_ENTRY}" >>"${AGX_LOG_FILE}" 2>&1 </dev/null &
  if wait_for_bridge 24; then
    exit 0
  fi
  echo "AntiGravityX bridge failed to bind ${AGX_BRIDGE_HOST}:${AGX_BRIDGE_PORT} (check ${AGX_LOG_FILE})" >&2
  exit 1
fi

# Case 2: Running on Termux host -> enter Ubuntu proot-distro and start bridge
if command -v proot-distro >/dev/null 2>&1; then
  PROOT_PAIR_EXPORT=""
  if [[ -n "${PAIR_TOKEN}" ]]; then
    stage_pair_token_file "${AGX_LOG_DIR}/pending-pair.token"
    PROOT_PAIR_EXPORT="AGX_PAIR_FLAG='--pair-token-file ${AGX_LOG_DIR}/pending-pair.token'"
  elif [[ -n "${PAIR_TOKEN_FILE}" && -f "${PAIR_TOKEN_FILE}" ]]; then
    PROOT_PAIR_EXPORT="AGX_PAIR_FLAG='--pair-token-file ${PAIR_TOKEN_FILE}'"
  fi

  nohup proot-distro login "${AGX_PROOT_DISTRO}" --shared-tmp -- bash -lc \
    "export AGX_BRIDGE_PORT='${AGX_BRIDGE_PORT}'; ${PROOT_PAIR_EXPORT}; exec node '${AGX_BRIDGE_ENTRY}' \${AGX_PAIR_FLAG:-}" \
    >>"${AGX_LOG_FILE}" 2>&1 </dev/null &
  if wait_for_bridge 40; then
    exit 0
  fi
  echo "AntiGravityX bridge failed to start inside proot-distro '${AGX_PROOT_DISTRO}' (check ${AGX_LOG_FILE})" >&2
  exit 1
fi

echo "Neither local '${AGX_BRIDGE_ENTRY}' + node nor 'proot-distro' found." >&2
exit 1
