#!/usr/bin/env bash
# Final verification checklist for a provisioned momoBOOK device.

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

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
BUILD_TYPE="$(adb_s shell getprop ro.build.type | tr -d '\r\n')"
LAUNCHER_PKG="$(adb_s shell getprop ro.launcher.package.name | tr -d '\r\n')"
HOME_RES="$(adb_s shell 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | tail -n1 | tr -d '\r\n')"
DEFAULT_HOMES="$(adb_s shell 'cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT' | grep -E '^[[:space:]]*[^[:space:]]+/' | sed 's/^[[:space:]]*//' | grep -v '^com\.android\.settings/\.FallbackHome$' | tr -d '\r' || true)"
DEFAULT_HOME_COUNT="$(printf '%s\n' "$DEFAULT_HOMES" | sed '/^$/d' | wc -l | tr -d ' ')"
[ "$BUILD_TYPE" = "userdebug" ] || { log_warn "驗收失敗：ro.build.type='$BUILD_TYPE'（預期 userdebug）"; FAILS=$((FAILS + 1)); }
[ -z "$LAUNCHER_PKG" ] || { log_warn "驗收失敗：ro.launcher.package.name='$LAUNCHER_PKG'（預期已清除）"; FAILS=$((FAILS + 1)); }
if printf '%s' "$HOME_RES" | grep -q 'ResolverActivity' || [ "$DEFAULT_HOME_COUNT" -gt 1 ]; then
  log_warn "驗收失敗：預設 HOME 解析衝突（${HOME_RES}）或偵測到多個第三方 CATEGORY_DEFAULT 桌面（$DEFAULT_HOME_COUNT 個）！切勿關閉 USB 偵錯："
  printf '%s\n' "$DEFAULT_HOMES" >&2
  FAILS=$((FAILS + 1))
elif [ "$HOME_RES" != "local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity" ]; then
  log_warn "驗收提醒：預設 HOME 目前為 '$HOME_RES'（尚未指向 molauncher）"
fi
[ "$FAILS" -eq 0 ] || die "整機驗收發現 $FAILS 項關鍵異常，請先修復後再關閉 USB 偵錯。"
log_info "整機驗收關鍵項目全數通過！"
