#!/usr/bin/env bash
set -euo pipefail

DEST_ROOT="/sdcard/Documents/AntigravityX"
DEST_WORKSPACES="${DEST_ROOT}/workspaces"
DEST_IMPORT="${DEST_ROOT}/import"
DEST_EXPORTS="${DEST_ROOT}/exports"
BUNDLE_PATH="${DEST_IMPORT}/agx-rootfs-bundle.tar.gz"

TMP_BASE="${TMPDIR:-/tmp}"
STAGE_DIR="${TMP_BASE}/agy-migration-stage"
UBUNTU_BASE_URL="https://cdimage.ubuntu.com/ubuntu-base/releases/26.04/release/ubuntu-base-26.04.1-base-arm64.tar.gz"
UBUNTU_BASE_CACHE="${TMP_BASE}/agy-ubuntu-base-26.04.1.tar.gz"

cleanup() {
  rm -rf "$STAGE_DIR" "${BUNDLE_PATH}.tmp" "${UBUNTU_BASE_CACHE}.tmp"
}
trap cleanup EXIT

log() {
  printf '[export-root-migration] %s\n' "$*"
}

mkdir -p "$DEST_WORKSPACES" "$DEST_IMPORT" "$DEST_EXPORTS"
touch "${DEST_ROOT}/.nomedia" "${DEST_WORKSPACES}/.nomedia" "${DEST_IMPORT}/.nomedia" "${DEST_EXPORTS}/.nomedia"

log "Syncing /root/workspaces -> ${DEST_WORKSPACES} (excluding build/cache/symlinks)..."
if command -v rsync >/dev/null 2>&1; then
  rsync -rt --delete --no-links \
    --exclude='.nomedia' \
    --exclude='.gradle/' --exclude='build/' --exclude='node_modules/' \
    --exclude='.kotlin/' --exclude='__pycache__/' --exclude='.pytest_cache/' \
    --exclude='.mypy_cache/' --exclude='.ruff_cache/' \
    --exclude='ci-artifacts/' --exclude='ci-artifacts-sums/' \
    /root/workspaces/ "${DEST_WORKSPACES}/"
else
  # /sdcard FUSE rejects symlinks/POSIX chmod and races on tar unlink+O_EXCL over existing files.
  python3 - /root/workspaces "$DEST_WORKSPACES" <<'PY'
import os, shutil, sys

src_root, dst_root = sys.argv[1], sys.argv[2]
EXCLUDED = {
    ".gradle", "build", "node_modules", ".kotlin", "__pycache__",
    ".pytest_cache", ".mypy_cache", ".ruff_cache", "ci-artifacts", "ci-artifacts-sums",
}

copied = skipped = 0
for cur_root, dirs, files in os.walk(src_root, followlinks=False):
    dirs[:] = [d for d in dirs if d not in EXCLUDED and not os.path.islink(os.path.join(cur_root, d))]
    rel = os.path.relpath(cur_root, src_root)
    dst_dir = dst_root if rel == "." else os.path.join(dst_root, rel)
    os.makedirs(dst_dir, exist_ok=True)
    for fn in files:
        sp = os.path.join(cur_root, fn)
        if os.path.islink(sp):
            continue
        dp = os.path.join(dst_dir, fn)
        try:
            sst = os.stat(sp)
        except OSError:
            continue
        try:
            dst = os.stat(dp)
            if dst.st_size == sst.st_size and dst.st_mtime >= sst.st_mtime - 2:
                skipped += 1
                continue
        except OSError:
            pass
        shutil.copyfile(sp, dp)
        copied += 1
print(f"[export-root-migration] Workspace sync complete (copied={copied}, unchanged={skipped})")
PY
fi

if [[ -f "$UBUNTU_BASE_CACHE" ]] && gzip -t "$UBUNTU_BASE_CACHE" 2>/dev/null; then
  log "Using cached Ubuntu Base tarball: ${UBUNTU_BASE_CACHE}"
else
  log "Downloading Ubuntu 26.04.1 ARM64 base..."
  curl -fL --retry 3 --retry-delay 2 -o "${UBUNTU_BASE_CACHE}.tmp" "$UBUNTU_BASE_URL"
  gzip -t "${UBUNTU_BASE_CACHE}.tmp"
  mv -f "${UBUNTU_BASE_CACHE}.tmp" "$UBUNTU_BASE_CACHE"
fi

rm -rf "$STAGE_DIR"
mkdir -p "$STAGE_DIR"

log "Extracting Ubuntu base into ${STAGE_DIR}..."
tar --no-same-owner -xzf "$UBUNTU_BASE_CACHE" -C "$STAGE_DIR"

rm -f "${STAGE_DIR}/etc/resolv.conf" "${STAGE_DIR}/etc/hosts"
printf 'nameserver 8.8.8.8\nnameserver 1.1.1.1\n' > "${STAGE_DIR}/etc/resolv.conf"
printf '127.0.0.1 localhost\n' > "${STAGE_DIR}/etc/hosts"

# Copy non-glibc shared library dependencies discovered via ldd, preserving SONAME symlinks.
copy_ldd_deps() {
  local bin="$1"
  [[ -e "$bin" ]] || return 0
  local lib_path real_path base_name dir_name real_dir
  while read -r lib_path; do
    [[ -n "$lib_path" && -e "$lib_path" ]] || continue
    base_name="$(basename "$lib_path")"
    dir_name="$(dirname "$lib_path")"
    real_path="$(readlink -f "$lib_path" || true)"
    case "$base_name" in
      libc.so.*|libm.so.*|libdl.so.*|libpthread.so.*|librt.so.*|libresolv.so.*|ld-linux-aarch64.so.*)
        # Keep Ubuntu 26.04.1 base glibc intact; only copy if missing in target.
        if [[ ! -e "${STAGE_DIR}/usr/lib/aarch64-linux-gnu/${base_name}" && ! -e "${STAGE_DIR}/lib/aarch64-linux-gnu/${base_name}" ]]; then
          mkdir -p "${STAGE_DIR}${dir_name}"
          cp -a "${dir_name}/${base_name}"* "${STAGE_DIR}${dir_name}/"
          if [[ -n "$real_path" && -e "$real_path" ]]; then
            real_dir="$(dirname "$real_path")"
            mkdir -p "${STAGE_DIR}${real_dir}"
            cp -a "$real_path" "${STAGE_DIR}${real_dir}/"
          fi
        fi
        ;;
      *)
        mkdir -p "${STAGE_DIR}${dir_name}"
        cp -a "${dir_name}/${base_name}"* "${STAGE_DIR}${dir_name}/"
        if [[ -n "$real_path" && -e "$real_path" ]]; then
          real_dir="$(dirname "$real_path")"
          mkdir -p "${STAGE_DIR}${real_dir}"
          cp -a "$real_path" "${STAGE_DIR}${real_dir}/"
        fi
        ;;
    esac
  done < <(ldd "$bin" 2>/dev/null | awk '/=> \//{print $3}' | sort -u)
}

log "Copying runtime binaries (node, git, agy), libs, and CA certs..."
mkdir -p "${STAGE_DIR}/usr/bin" "${STAGE_DIR}/usr/lib" "${STAGE_DIR}/usr/lib/aarch64-linux-gnu" "${STAGE_DIR}/etc/ssl/certs"

install -m 0755 /usr/bin/node "${STAGE_DIR}/usr/bin/node"
install -m 0755 /usr/bin/git "${STAGE_DIR}/usr/bin/git"
cp -a /usr/lib/git-core "${STAGE_DIR}/usr/lib/"

# Explicitly ensure C++ runtime libs are present alongside ldd-resolved deps.
cp -a /usr/lib/aarch64-linux-gnu/libstdc++.so.6* "${STAGE_DIR}/usr/lib/aarch64-linux-gnu/"
if [[ ! -e "${STAGE_DIR}/usr/lib/aarch64-linux-gnu/libgcc_s.so.1" && ! -e "${STAGE_DIR}/lib/aarch64-linux-gnu/libgcc_s.so.1" ]]; then
  cp -a /usr/lib/aarch64-linux-gnu/libgcc_s.so.1* "${STAGE_DIR}/usr/lib/aarch64-linux-gnu/"
fi

copy_ldd_deps /usr/bin/node
copy_ldd_deps /usr/bin/git
for git_helper in \
  /usr/lib/git-core/git-remote-https \
  /usr/lib/git-core/git-http-push \
  /usr/lib/git-core/git-http-fetch \
  /usr/lib/git-core/git-daemon; do
  copy_ldd_deps "$git_helper"
done

# Dereference /etc/ssl/certs symlinks so TLS works offline without /usr/share/ca-certificates.
cp -aL /etc/ssl/certs/. "${STAGE_DIR}/etc/ssl/certs/"

mkdir -p \
  "${STAGE_DIR}/root/.local/bin" \
  "${STAGE_DIR}/root/.gemini/config" \
  "${STAGE_DIR}/root/.gemini/antigravity-cli" \
  "${STAGE_DIR}/root/.gemini/antigravityx" \
  "${STAGE_DIR}/root/workspaces" \
  "${STAGE_DIR}/tmp"

chmod 1777 "${STAGE_DIR}/tmp"

if [[ -x /root/.local/bin/agy ]]; then
  install -m 0755 /root/.local/bin/agy "${STAGE_DIR}/root/.local/bin/agy"
  copy_ldd_deps /root/.local/bin/agy
fi
[[ -f /root/.gemini/AGENTS.md ]] && cp -a /root/.gemini/AGENTS.md "${STAGE_DIR}/root/.gemini/AGENTS.md"
[[ -d /root/.gemini/config/skills ]] && cp -a /root/.gemini/config/skills "${STAGE_DIR}/root/.gemini/config/"
[[ -f /root/.gemini/antigravity-cli/settings.json ]] && install -m 0600 /root/.gemini/antigravity-cli/settings.json "${STAGE_DIR}/root/.gemini/antigravity-cli/settings.json"
[[ -f /root/.bashrc ]] && cp -a /root/.bashrc "${STAGE_DIR}/root/.bashrc"
[[ -f /root/.gitconfig ]] && cp -a /root/.gitconfig "${STAGE_DIR}/root/.gitconfig"

# Zero-secret guard before packing.
for forbidden in \
  "${STAGE_DIR}/root/.gemini/antigravity-oauth-token" \
  "${STAGE_DIR}/root/.ssh" \
  "${STAGE_DIR}/root/.cache" \
  "${STAGE_DIR}/root/.gemini/antigravity-cli/brain" \
  "${STAGE_DIR}/root/.gemini/antigravity-cli/conversations" \
  "${STAGE_DIR}/root/.gemini/antigravity-cli/history.jsonl"; do
  if [[ -e "$forbidden" ]]; then
    printf 'ERROR: forbidden path present in staging: %s\n' "$forbidden" >&2
    exit 1
  fi
done
if find "${STAGE_DIR}/root" -maxdepth 4 -name '*.jks' | grep -q .; then
  printf 'ERROR: keystore (.jks) present in staging\n' >&2
  exit 1
fi

log "Packing rootfs bundle -> ${BUNDLE_PATH}..."
tar -C "$STAGE_DIR" -czf "${BUNDLE_PATH}.tmp" .
gzip -t "${BUNDLE_PATH}.tmp"
mv -f "${BUNDLE_PATH}.tmp" "$BUNDLE_PATH"

log "Done. Bundle size: $(du -h "$BUNDLE_PATH" | awk '{print $1}')"
