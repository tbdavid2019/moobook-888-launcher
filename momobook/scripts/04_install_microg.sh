#!/usr/bin/env bash
# Stage 4 (Optional): Install microG Services, Companion, FakeGApps, Vector (LSPosed),
# patched microG Installer Revived, enable Zygisk, bind FakeGApps to system/0, and grant permissions.
#
# Usage:
#   ./momobook/scripts/04_install_microg.sh

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

MICROG_DIR="$DOWNLOADS_DIR/microg"
GMS_APK="$(find "$MICROG_DIR" -maxdepth 1 -name 'com.google.android.gms-*.apk' | head -n1 || true)"
VENDING_APK="$(find "$MICROG_DIR" -maxdepth 1 -name 'com.android.vending-*.apk' | head -n1 || true)"
FAKEGAPPS_APK="$MICROG_DIR/FakeGApps.apk"
VECTOR_ZIP="$(find "$MICROG_DIR" -maxdepth 1 -name 'Vector-*-Release.zip' | head -n1 || true)"
MICROG_ZIP="$MICROG_DIR/microG_Installer_Revived_patched.zip"

for f in "$GMS_APK" "$VENDING_APK" "$FAKEGAPPS_APK" "$VECTOR_ZIP" "$MICROG_ZIP"; do
  [ -s "$f" ] || die "缺少 microG 套件（${f}），請先執行 ./momobook/scripts/00_download_assets.sh --with-microg"
done

require_adb_device
adb_s wait-for-device

log_info "安裝 microG Services、Companion 與 FakeGApps..."
adb_s install -r "$GMS_APK"
adb_s install -r "$VENDING_APK"
adb_s install -r "$FAKEGAPPS_APK"

log_info "安裝 Vector 與修補版 microG Installer Revived 模組並啟用 Zygisk..."
adb_s push "$VECTOR_ZIP" /data/local/tmp/Vector.zip
adb_s push "$MICROG_ZIP" /data/local/tmp/microG_Installer_Revived.zip
adb_s shell "/debug_ramdisk/su -c '
/debug_ramdisk/magisk --install-module /data/local/tmp/Vector.zip
/debug_ramdisk/magisk --install-module /data/local/tmp/microG_Installer_Revived.zip
/debug_ramdisk/magisk --sqlite \"INSERT OR REPLACE INTO settings (key,value) VALUES('\''zygisk'\'', 1)\"
rm -f /data/local/tmp/Vector.zip /data/local/tmp/microG_Installer_Revived.zip
'"

reboot_and_wait() {
  local old_boot_id new_boot_id
  old_boot_id="$(adb_s shell cat /proc/sys/kernel/random/boot_id 2>/dev/null | tr -d '\r\n' || true)"
  adb_s reboot
  sleep 4
  adb_s wait-for-device
  while true; do
    new_boot_id="$(adb_s shell cat /proc/sys/kernel/random/boot_id 2>/dev/null | tr -d '\r\n' || true)"
    if [ -n "$new_boot_id" ] && [ "$new_boot_id" != "$old_boot_id" ] && \
       [ "$(adb_s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" = "1" ]; then
      break
    fi
    sleep 2
  done
}

log_info "第一次重開機以載入 Zygisk 與 Vector..."
reboot_and_wait

log_info "啟用 FakeGApps 並指定系統框架作用域 system/0..."
adb_s shell "/debug_ramdisk/su -c '
/data/adb/modules/zygisk_vector/cli modules enable inc.whew.android.fakegapps
/data/adb/modules/zygisk_vector/cli scope set inc.whew.android.fakegapps system/0
'"

log_info "第二次重開機以掛載 FakeGApps 至 system_server..."
reboot_and_wait

log_info "授予 microG 權限與省電白名單..."
adb_s shell "/debug_ramdisk/su -c '
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION READ_PHONE_STATE GET_ACCOUNTS READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE READ_CONTACTS; do
  pm grant com.google.android.gms android.permission.\$p 2>/dev/null || true
done
dumpsys deviceidle whitelist +com.google.android.gms
'"

log_info "microG 安裝完成！請開啟 microG Settings → 自我檢查 確認全數勾選。"
