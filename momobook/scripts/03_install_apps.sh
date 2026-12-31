#!/usr/bin/env bash
# Stage 3: Build molauncher, install App Store (Aurora Store) & full app suite
# (Magisk, molauncher, KOReader + Dropbox plugin, Readest, EinkBro, plus any extra APKs),
# set molauncher as default HOME, grant widget binding, and disable factory OTA popup.
#
# Usage:
#   ./momobook/scripts/03_install_apps.sh [--rebuild]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

REBUILD=0
for arg in "$@"; do
  case "$arg" in
    --rebuild) REBUILD=1 ;;
    -h|--help)
      echo "Usage: $0 [--rebuild]"
      exit 0
      ;;
    *) die "未知參數：$arg" ;;
  esac
done

require_adb_device
detect_panel_type
adb_s wait-for-device
until [ "$(adb_s shell getprop sys.boot_completed | tr -d '\r\n')" = "1" ]; do
  sleep 2
done

BUILD_TYPE="$(adb_s shell getprop ro.build.type | tr -d '\r\n')"
if [ "$BUILD_TYPE" != "userdebug" ]; then
  die "ro.build.type='$BUILD_TYPE'（預期 userdebug）。請先執行 02_root_and_modules.sh 並重開機解除安裝鎖。"
fi

# 1. Build molauncher from repo root
LAUNCHER_APK="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [ "$REBUILD" -eq 1 ] || [ ! -s "$LAUNCHER_APK" ]; then
  log_info "編譯 molauncher APK..."
  export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
  [ -d "$ANDROID_HOME" ] || export ANDROID_HOME="$HOME/Library/Android/sdk"
  (cd "$REPO_ROOT" && ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug)
fi
[ -s "$LAUNCHER_APK" ] || die "找不到編譯輸出：$LAUNCHER_APK"

# 2. Install molauncher
log_info "安裝 molauncher（閱讀桌面）..."
adb_s install -r "$LAUNCHER_APK"

# 3. Install downloaded App Store (Aurora Store), Magisk, KOReader, Readest, EinkBro
shopt -s nullglob
KO_APKS=("$DOWNLOADS_DIR/apks/"koreader-android-*.apk)
APKS=("$DOWNLOADS_DIR/apks/"*.apk "$DOWNLOADS_DIR/extra_apks/"*.apk)
shopt -u nullglob
[ "${#APKS[@]}" -gt 0 ] || die "找不到 APK，請先執行 ./momobook/scripts/00_download_assets.sh"
if [ "${#KO_APKS[@]}" -gt 1 ]; then
  die "偵測到多個 KOReader APK（簽章或版本不同會互撞），請先清理 downloads/apks/koreader-android-*.apk 或重跑 ./momobook/scripts/00_download_assets.sh"
fi

for apk in "${APKS[@]}"; do
  apk_name="$(basename "$apk")"
  log_info "安裝 APK：${apk_name}"
  install_rc=0
  install_out="$(adb_s install -r "$apk" 2>&1)" || install_rc=$?
  printf '%s\n' "$install_out"
  if [ "$install_rc" -ne 0 ]; then
    case "$apk_name" in
      koreader-android-*)
        if printf '%s' "$install_out" | grep -qE 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|INSTALL_FAILED_VERSION_DOWNGRADE|signatures do not match'; then
          log_warn "偵測到裝置已安裝不同簽章或版本相衝的 KOReader（台灣版與主線版切換常見狀況），先備份 /sdcard/koreader 設定並卸載舊版 APK（書庫與閱讀進度保留）..."
          adb_s shell 'if [ -d /sdcard/koreader ]; then rm -rf /sdcard/koreader_backup_before_switch && mkdir -p /sdcard/koreader_backup_before_switch && ([ ! -f /sdcard/koreader/settings.reader.lua ] || cp /sdcard/koreader/settings.reader.lua /sdcard/koreader_backup_before_switch/) && ([ ! -d /sdcard/koreader/settings ] || cp -r /sdcard/koreader/settings /sdcard/koreader_backup_before_switch/); fi' || true
          adb_s shell "am force-stop org.koreader.launcher" >/dev/null 2>&1 || true
          adb_s uninstall org.koreader.launcher
          adb_s install "$apk"
          continue
        fi
        ;;
    esac
    die "安裝 APK 失敗：${apk_name}（exit=${install_rc}）"
  fi
done

# 4. Install KOReader Dropbox sync plugin if present
DROPBOX_PLUGIN_SRC="$DOWNLOADS_DIR/dropboxsync.koplugin/dropboxsync.koplugin"
if [ -d "$DROPBOX_PLUGIN_SRC" ]; then
  log_info "部署 KOReader dropboxsync.koplugin..."
  adb_s shell "mkdir -p /sdcard/koreader/plugins/dropboxsync.koplugin"
  adb_s push "$DROPBOX_PLUGIN_SRC/." /sdcard/koreader/plugins/dropboxsync.koplugin/
  adb_s shell "am force-stop org.koreader.launcher" || true
fi

# 5. Configure default HOME, widget/storage/secure permissions, and disable factory OTA popup
log_info "設定 molauncher 為預設主畫面、授權小工具/檔案/設定權限並停用原廠 FOTA 更新彈窗..."
adb_s shell "/debug_ramdisk/su -c '
cmd package set-home-activity local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity
appwidget grantbind --package local.momobook.dashboard --user 0
pm grant local.momobook.dashboard android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true
appops set local.momobook.dashboard MANAGE_EXTERNAL_STORAGE allow 2>/dev/null || true
appops set local.momobook.dashboard GET_USAGE_STATS allow 2>/dev/null || true
DASH_UID=\$(stat -c %u /data/data/local.momobook.dashboard 2>/dev/null || true)
if [ -n \"\$DASH_UID\" ] && [ -x /debug_ramdisk/magisk ]; then
  /debug_ramdisk/magisk --sqlite \"INSERT OR REPLACE INTO policies (uid,policy,until,logging,notification) VALUES(\$DASH_UID,2,0,1,0)\" 2>/dev/null || true
fi
pm disable-user --user 0 com.abupdate.fota_demo_iot
pm disable-user --user 0 android.rockchip.update.service 2>/dev/null || true
am force-stop com.abupdate.fota_demo_iot
'"

# Verify default HOME resolution:
# Only multiple third-party CATEGORY_DEFAULT HOME launchers (causing ResolverActivity) crash system_server.
# Factory com.moan.momoeinkreader/.HomeActivity has no CATEGORY_DEFAULT and must NOT be disabled;
# com.android.settings/.FallbackHome is Android's standard boot fallback and is benign.
HOME_RESOLVED="$(adb_s shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | tail -n1 | tr -d '\r')"
DEFAULT_HOMES="$(adb_s shell 'cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | grep -E '^[[:space:]]*[^[:space:]]+/' | sed 's/^[[:space:]]*//' | grep -v '^com\.android\.settings/\.FallbackHome$' | tr -d '\r' || true)"
DEFAULT_HOME_COUNT="$(printf '%s\n' "$DEFAULT_HOMES" | sed '/^$/d' | wc -l | tr -d ' ')"

if printf '%s' "$HOME_RESOLVED" | grep -q 'ResolverActivity' || [ "$DEFAULT_HOME_COUNT" -gt 1 ]; then
  log_warn "偵測到預設 HOME 解析衝突（${HOME_RESOLVED}）或同時啟用多個第三方 CATEGORY_DEFAULT 桌面！"
  log_warn "momoBOOK 同時啟用兩個第三方 HOME 桌面會觸發 ResolverActivity 導致 system_server 反覆重啟："
  printf '%s\n' "$DEFAULT_HOMES" >&2
  log_warn "請保持 USB 偵錯開啟，停用其他第三方桌面後再重新執行 ./momobook/scripts/03_install_apps.sh（切勿停用原廠 com.moan.momoeinkreader）："
  while IFS= read -r act; do
    pkg="${act%%/*}"
    [ -n "$pkg" ] && [ "$pkg" != "local.momobook.dashboard" ] && log_warn "  adb -s ${SERIAL} shell pm disable-user --user 0 $pkg"
  done <<< "$DEFAULT_HOMES"
  die "因偵測到多桌面 HOME 衝突已中止，請先停用衝突的第三方桌面後重試，切勿在未解決前重開機或關閉 USB 偵錯。"
elif [ "$HOME_RESOLVED" != "local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity" ]; then
  log_warn "預設 HOME 尚未指向 molauncher（目前解析為：${HOME_RESOLVED}），請檢查 momo_open_zram 是否已生效並重新執行 set-home-activity。"
else
  log_info "預設 HOME 驗證通過：$HOME_RESOLVED"
fi

# 6. Apply HyRead Cromite WebView DanglingPtr crash fix & Readmoo app-link if installed
if adb_s shell pm path com.hyread.reader.v3 >/dev/null 2>&1; then
  log_info "偵測到 HyRead，套用 Cromite WebView PartitionAllocDanglingPtr 閃退修復並進行 speed 編譯..."
  adb_s shell 'echo "_ --disable-features=PartitionAllocDanglingPtr" > /data/local/tmp/webview-command-line && chmod 644 /data/local/tmp/webview-command-line'
  adb_s shell am set-debug-app --persistent com.hyread.reader.v3
  adb_s shell cmd package compile -m speed -f com.hyread.reader.v3 >/dev/null 2>&1 || true
fi
if adb_s shell pm path com.readmoo.mooreader.v2 >/dev/null 2>&1; then
  log_info "偵測到讀墨 Readmoo，設定 App Link（免 GMS 登入導回）..."
  adb_s shell pm set-app-link com.readmoo.mooreader.v2 always >/dev/null 2>&1 || true
fi

cat <<'EOF'

======================================================================
核心桌面與 App Store／開源閱讀套件已安裝完成！

接下來（依需求在裝置上或透過指令處理）：
  1. 商店 App（Kindle / HyRead / BooxReader 等）：
     在桌面開啟「Aurora Store」（匿名或 Google 登入）即可直接搜尋安裝。
     - 若部分 App 啟動出現 Google Play 檢查（PairIP），請執行：
       ./momobook/scripts/fix_pairip_installer.sh <package_name>
  2. 若需要完整 GMS 替代環境（microG + Zygisk / Vector / FakeGApps）：
     ./momobook/scripts/04_install_microg.sh
  3. 整機驗收檢查（請保持 USB 偵錯開啟，直到確認按 Home 與重開機一次皆正常後再關閉）：
     ./momobook/scripts/verify_device.sh
======================================================================
EOF
