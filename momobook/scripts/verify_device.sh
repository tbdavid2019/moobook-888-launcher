#!/usr/bin/env bash
# Final verification checklist for a provisioned momoBOOK device.
#
# Usage:
#   ./momobook/scripts/verify_device.sh [--allow-default-fonts]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

ALLOW_DEFAULT_FONTS=0
for arg in "$@"; do
  case "$arg" in
    --allow-default-fonts) ALLOW_DEFAULT_FONTS=1 ;;
    -h|--help)
      echo "Usage: $0 [--allow-default-fonts]"
      exit 0
      ;;
    *) die "未知參數：$arg" ;;
  esac
done

require_adb_device
detect_panel_type

log_info "執行 momoBOOK 整機驗收檢查（PANEL_TYPE=${PANEL_TYPE}）..."
adb_s shell "
echo '--- Slot, Firmware & Panel ---'
echo slot=\$(getprop ro.boot.slot_suffix)
echo fota=\$(getprop ro.fota.version)
echo build_type=\$(getprop ro.build.type)
echo launcher_pkg=[\$(getprop ro.launcher.package.name)]
echo rkcfa_lib=\$(if [ -f /vendor/lib64/librkcfa.so ] || [ -f /vendor/lib/librkcfa.so ]; then echo present; else echo absent; fi)
echo rkcfa_contgain=\$(getprop persist.vendor.rkcfa.contgain)
echo '--- Root, Magisk & Modules ---'
/debug_ramdisk/su -c 'id; /debug_ramdisk/magisk -v; ls /data/adb/modules; free -m'
echo '--- WebView ---'
dumpsys webviewupdate | grep -E 'Current WebView package|Valid package'
echo '--- Default HOME ---'
cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT
echo '--- Disabled Packages ---'
pm list packages -d --user 0
echo '--- Installed 3rd-party Packages ---'
pm list packages -3
"

FAILS=0
SU_ID="$(adb_s shell "/debug_ramdisk/su -c id" 2>/dev/null | tr -d '\r\n' || true)"
echo "$SU_ID" | grep -q 'uid=0(root)' || { log_warn "驗收失敗：su Root 授權異常（$SU_ID）"; FAILS=$((FAILS + 1)); }

BUILD_TYPE="$(adb_s shell getprop ro.build.type | tr -d '\r\n')"
LAUNCHER_PKG="$(adb_s shell getprop ro.launcher.package.name | tr -d '\r\n')"
[ "$BUILD_TYPE" = "userdebug" ] || { log_warn "驗收失敗：ro.build.type='$BUILD_TYPE'（預期 userdebug）"; FAILS=$((FAILS + 1)); }
[ -z "$LAUNCHER_PKG" ] || { log_warn "驗收失敗：ro.launcher.package.name='$LAUNCHER_PKG'（預期已清除）"; FAILS=$((FAILS + 1)); }

MOD_STATUS="$(adb_s shell "/debug_ramdisk/su -c '
for m in momo_open_zram momo_webview; do
  if [ ! -d \"/data/adb/modules/\$m\" ] || [ -f \"/data/adb/modules/\$m/disable\" ]; then
    echo \"MISSING:\$m\"
  fi
done
if [ -d /data/adb/modules/momo_fonts ] && [ ! -f /data/adb/modules/momo_fonts/disable ] && [ -s /system/fonts/NotoSansTC-VF.ttf ]; then
  echo \"FONTS_OK\"
else
  echo \"FONTS_MISSING\"
fi
'" 2>/dev/null | tr -d '\r' || true)"

for miss in $(printf '%s\n' "$MOD_STATUS" | grep '^MISSING:' || true); do
  log_warn "驗收失敗：必要 Magisk 模組未啟用或缺失（${miss#MISSING:}）"
  FAILS=$((FAILS + 1))
done

if ! printf '%s\n' "$MOD_STATUS" | grep -q '^FONTS_OK$'; then
  if [ "$ALLOW_DEFAULT_FONTS" -eq 1 ]; then
    log_warn "驗收提醒：尚未部署多字重 momo_fonts（已指定 --allow-default-fonts 跳過）。"
  else
    log_warn "驗收失敗：尚未部署或掛載多字重 momo_fonts（/system/fonts/NotoSansTC-VF.ttf）。請執行 ./momobook/scripts/install_system_fonts.sh（若刻意略過可加 --allow-default-fonts）。"
    FAILS=$((FAILS + 1));
  fi
fi

SWAP_TOTAL="$(adb_s shell "free -m | awk '/^Swap:/{print \$2}'" 2>/dev/null | tr -d '\r\n' || true)"
if [ -z "$SWAP_TOTAL" ] || [ "$SWAP_TOTAL" -lt 1000 ] 2>/dev/null; then
  log_warn "驗收失敗：ZRAM Swap 未正常開啟（Swap=${SWAP_TOTAL:-0} MiB，預期 ~1536 MiB）"
  FAILS=$((FAILS + 1))
fi

WEBVIEW_CUR="$(adb_s shell "dumpsys webviewupdate | grep 'Current WebView package'" 2>/dev/null | tr -d '\r' || true)"
if [ -z "$WEBVIEW_CUR" ] || printf '%s' "$WEBVIEW_CUR" | grep -qE '83\.0\.4103|null'; then
  log_warn "驗收失敗：系統 WebView 尚未切換為 Cromite 模組（${WEBVIEW_CUR:-empty}）"
  FAILS=$((FAILS + 1))
fi

DISABLED_PKGS="$(adb_s shell "pm list packages -d --user 0" 2>/dev/null | tr -d '\r' || true)"
ALL_PKGS="$(adb_s shell "pm list packages" 2>/dev/null | tr -d '\r' || true)"
if printf '%s\n' "$DISABLED_PKGS" | grep -q '^package:com\.moan\.momoeinkreader$'; then
  log_warn "驗收失敗：原廠 com.moan.momoeinkreader 不可停用！請立即執行 pm default-state --user 0 com.moan.momoeinkreader"
  FAILS=$((FAILS + 1))
fi
for ota_pkg in com.abupdate.fota_demo_iot android.rockchip.update.service; do
  if printf '%s\n' "$ALL_PKGS" | grep -q "^package:${ota_pkg}$"; then
    if ! printf '%s\n' "$DISABLED_PKGS" | grep -q "^package:${ota_pkg}$"; then
      log_warn "驗收失敗：原廠 OTA 服務尚未停用（${ota_pkg}）"
      FAILS=$((FAILS + 1))
    fi
  fi
done

REFRESH_TYPE="$(adb_s shell "getprop persist.sys.mogu.refresh_type" 2>/dev/null | tr -d '\r\n' || true)"
RKCFA_DECOLOR="$(adb_s shell "getprop persist.vendor.rkcfa.decolor" 2>/dev/null | tr -d '\r\n' || true)"
[ "$REFRESH_TYPE" != "4" ] || { log_warn "驗收失敗：persist.sys.mogu.refresh_type=4（危險禁區，會凍結螢幕）"; FAILS=$((FAILS + 1)); }
[ "$RKCFA_DECOLOR" != "1" ] || { log_warn "驗收失敗：persist.vendor.rkcfa.decolor=1（危險禁區，會強制彩色轉黑白）"; FAILS=$((FAILS + 1)); }

HOME_RES="$(adb_s shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | tail -n1 | tr -d '\r\n')"
DEFAULT_HOMES="$(adb_s shell 'cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | grep -E '^[[:space:]]*[^[:space:]]+/' | sed 's/^[[:space:]]*//' | grep -v '^com\.android\.settings/\.FallbackHome$' | tr -d '\r' || true)"
DEFAULT_HOME_COUNT="$(printf '%s\n' "$DEFAULT_HOMES" | sed '/^$/d' | wc -l | tr -d ' ')"
if printf '%s' "$HOME_RES" | grep -q 'ResolverActivity' || [ "$DEFAULT_HOME_COUNT" -gt 1 ]; then
  log_warn "驗收失敗：預設 HOME 解析衝突（${HOME_RES}）或偵測到多個第三方 CATEGORY_DEFAULT 桌面（$DEFAULT_HOME_COUNT 個）！切勿關閉 USB 偵錯："
  printf '%s\n' "$DEFAULT_HOMES" >&2
  FAILS=$((FAILS + 1))
elif [ "$HOME_RES" != "local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity" ]; then
  log_warn "驗收失敗：預設 HOME 目前為 '$HOME_RES'（預期 local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity）"
  FAILS=$((FAILS + 1))
fi
[ "$FAILS" -eq 0 ] || die "整機驗收發現 $FAILS 項關鍵異常，請先修復後再關閉 USB 偵錯。"
log_info "整機驗收關鍵項目全數通過！"
