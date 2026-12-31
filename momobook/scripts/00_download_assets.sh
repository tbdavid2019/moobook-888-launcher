#!/usr/bin/env bash
# Download and prepare open-source tools, firmware loaders, App Store (Aurora Store),
# reading apps (KOReader, Readest, EinkBro), and optional microG packages.
#
# Usage:
#   ./momobook/scripts/00_download_assets.sh [--with-microg] [--koreader-tw | --koreader-upstream]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

require_cmd curl
require_cmd python3
require_cmd unzip
require_cmd git

WITH_MICROG=0
KOREADER_ARG=""
for arg in "$@"; do
  case "$arg" in
    --with-microg) WITH_MICROG=1 ;;
    --koreader-tw)
      [ "$KOREADER_ARG" != "upstream" ] || die "--koreader-tw 與 --koreader-upstream 不可同時指定"
      KOREADER_ARG="tw"
      ;;
    --koreader-upstream)
      [ "$KOREADER_ARG" != "tw" ] || die "--koreader-tw 與 --koreader-upstream 不可同時指定"
      KOREADER_ARG="upstream"
      ;;
    -h|--help)
      echo "Usage: $0 [--with-microg] [--koreader-tw | --koreader-upstream]"
      exit 0
      ;;
    *) die "未知參數：$arg" ;;
  esac
done

mkdir -p "$DOWNLOADS_DIR/apks" "$DOWNLOADS_DIR/extra_apks" "$DOWNLOADS_DIR/magisk_files"

# 1. RK356x SPL Loader & RAM-only 0xCC patch
SPL_RAW="$DOWNLOADS_DIR/rk356x_spl_loader_ddr1056_v1.10.111.bin"
SPL_PATCHED="$DOWNLOADS_DIR/rk356x_spl_loader_patched.bin"
download_file \
  "https://dl.radxa.com/rock3/images/loader/rock-3b/rk356x_spl_loader_ddr1056_v1.10.111.bin" \
  "$SPL_RAW"
python3 "$MOMO_DIR/scripts/patch_rk356x_spl_loader.py" "$SPL_RAW" "$SPL_PATCHED"

# 2. Magisk (tested v30.7; override with MAGISK_TAG if desired)
MAGISK_TAG="${MAGISK_TAG:-v30.7}"
MAGISK_APK="$DOWNLOADS_DIR/apks/Magisk-${MAGISK_TAG}.apk"
MAGISK_URL="$(github_release_asset_url "topjohnwu/Magisk" "$MAGISK_TAG" '^Magisk-.*\.apk$')"
download_file "$MAGISK_URL" "$MAGISK_APK"

log_info "解壓 Magisk 核心檔案至 $DOWNLOADS_DIR/magisk_files/"
TMP_MAGISK="$(mktemp -d)"
trap 'rm -rf "$TMP_MAGISK"' EXIT
unzip -q -o "$MAGISK_APK" "assets/boot_patch.sh" "assets/util_functions.sh" "assets/stub.apk" "lib/arm64-v8a/*" -d "$TMP_MAGISK"
cp "$TMP_MAGISK/assets/boot_patch.sh" "$TMP_MAGISK/assets/util_functions.sh" "$TMP_MAGISK/assets/stub.apk" "$DOWNLOADS_DIR/magisk_files/"
cp "$TMP_MAGISK/lib/arm64-v8a/libmagisk.so" "$DOWNLOADS_DIR/magisk_files/magisk"
cp "$TMP_MAGISK/lib/arm64-v8a/libmagisk.so" "$DOWNLOADS_DIR/magisk_files/magisk64"
cp "$TMP_MAGISK/lib/arm64-v8a/libmagiskboot.so" "$DOWNLOADS_DIR/magisk_files/magiskboot"
cp "$TMP_MAGISK/lib/arm64-v8a/libmagiskinit.so" "$DOWNLOADS_DIR/magisk_files/magiskinit"
cp "$TMP_MAGISK/lib/arm64-v8a/libbusybox.so" "$DOWNLOADS_DIR/magisk_files/busybox"
cp "$TMP_MAGISK/lib/arm64-v8a/libinit-ld.so" "$DOWNLOADS_DIR/magisk_files/init-ld"
cp "$TMP_MAGISK/lib/arm64-v8a/libmagiskpolicy.so" "$DOWNLOADS_DIR/magisk_files/magiskpolicy"
chmod 755 "$DOWNLOADS_DIR/magisk_files/"*

# 3. Cromite SystemWebView
WEBVIEW_URL="$(github_release_asset_url "uazo/cromite" "latest" '^arm64_SystemWebView\.apk$')"
download_file "$WEBVIEW_URL" "$DOWNLOADS_DIR/arm64_SystemWebView.apk"

# 4. App Store: Aurora Store (F-Droid)
AURORA_VER="$(curl -fsSL https://f-droid.org/api/v1/packages/com.aurora.store | python3 -c '
import json, sys
d = json.load(sys.stdin)
pkgs = d.get("packages", [])
print(pkgs[0]["versionCode"] if pkgs else d.get("suggestedVersionCode", 77))
' || echo "77")"
download_file "https://f-droid.org/repo/com.aurora.store_${AURORA_VER}.apk" \
  "$DOWNLOADS_DIR/apks/com.aurora.store_${AURORA_VER}.apk"

# 5. Open-source E-Ink & reading apps (KOReader TW / upstream fallback, Readest, EinkBro)
resolve_koreader_release "${KOREADER_ARG:-${KOREADER_FLAVOR:-auto}}"
KOREADER_DEST="$DOWNLOADS_DIR/apks/$(basename "$KOREADER_RESOLVED_URL")"
download_file "$KOREADER_RESOLVED_URL" "$KOREADER_DEST"
if [ -s "$KOREADER_DEST" ]; then
  shopt -s nullglob
  for old_ko in "$DOWNLOADS_DIR/apks/"koreader-android-*.apk; do
    if [ "$old_ko" != "$KOREADER_DEST" ]; then
      log_info "移除舊版／不同分支 KOReader APK（避免簽章衝突）：$(basename "$old_ko")"
      rm -f "$old_ko"
    fi
  done
  shopt -u nullglob
fi

READEST_URL="$(github_release_asset_url "readest/readest" "latest" '^Readest_.*_arm64\.apk$' '\.sig$')"
download_file "$READEST_URL" "$DOWNLOADS_DIR/apks/$(basename "$READEST_URL")"

EINKBRO_URL="$(github_release_asset_url "plateaukao/einkbro" "latest" '^app-arm64-v8a-release\.apk$')"
download_file "$EINKBRO_URL" "$DOWNLOADS_DIR/apks/einkbro-arm64-release.apk"

# 6. KOReader Dropbox sync plugin
if [ ! -d "$DOWNLOADS_DIR/dropboxsync.koplugin/.git" ]; then
  log_info "Clone dropboxsync.koplugin"
  git clone --depth 1 https://github.com/zoyahav/dropboxsync.koplugin.git "$DOWNLOADS_DIR/dropboxsync.koplugin"
else
  log_info "已存在（跳過 clone）：$DOWNLOADS_DIR/dropboxsync.koplugin"
fi

# 7. Optional microG + Zygisk / Vector / FakeGApps
if [ "$WITH_MICROG" -eq 1 ]; then
  mkdir -p "$DOWNLOADS_DIR/microg"
  GMS_URL="$(github_release_asset_url "microg/GmsCore" "latest" '^com\.google\.android\.gms-[0-9]+\.apk$' '(-hw|\.asc)$')"
  VENDING_URL="$(github_release_asset_url "microg/GmsCore" "latest" '^com\.android\.vending-[0-9]+\.apk$' '(-hw|\.asc)$')"
  MICROG_ZIP_URL="$(github_release_asset_url "nift4/microg_installer_revived" "latest" '^microG_Installer_Revived\.zip$')"
  VECTOR_URL="$(github_release_asset_url "JingMatrix/Vector" "latest" '^Vector-.*-Release\.zip$')"
  FAKEGAPPS_URL="$(github_release_asset_url "whew-inc/FakeGApps" "latest" '^app-release\.apk$')"

  download_file "$GMS_URL" "$DOWNLOADS_DIR/microg/$(basename "$GMS_URL")"
  download_file "$VENDING_URL" "$DOWNLOADS_DIR/microg/$(basename "$VENDING_URL")"
  download_file "$MICROG_ZIP_URL" "$DOWNLOADS_DIR/microg/microG_Installer_Revived.zip"
  download_file "$VECTOR_URL" "$DOWNLOADS_DIR/microg/$(basename "$VECTOR_URL")"
  download_file "$FAKEGAPPS_URL" "$DOWNLOADS_DIR/microg/FakeGApps.apk"

  python3 "$MOMO_DIR/scripts/patch_microg_installer.py" \
    "$DOWNLOADS_DIR/microg/microG_Installer_Revived.zip" \
    "$DOWNLOADS_DIR/microg/microG_Installer_Revived_patched.zip"
fi

log_info "所有開源軟體與工具下載完成！存放於：$DOWNLOADS_DIR"
