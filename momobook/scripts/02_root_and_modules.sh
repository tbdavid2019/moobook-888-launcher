#!/usr/bin/env bash
# Stage 2: Patch active slot boot image with Magisk + overlay.d/momo.rc,
# flash & SHA-256 verify in Maskrom, populate /data/adb/magisk/,
# and deploy momo_open_zram + momo_webview modules.
#
# Usage:
#   ./momobook/scripts/02_root_and_modules.sh

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

require_cmd rkdeveloptool
require_cmd shasum
require_cmd python3

SPL_PATCHED="${MOMO_CUSTOM_LOADER:-$DOWNLOADS_DIR/rk356x_spl_loader_patched.bin}"
MAGISK_FILES="$DOWNLOADS_DIR/magisk_files"
WEBVIEW_APK="$DOWNLOADS_DIR/arm64_SystemWebView.apk"
[ -s "$SPL_PATCHED" ] || die "找不到 ${SPL_PATCHED}，請先執行 ./momobook/scripts/00_download_assets.sh"
[ -x "$MAGISK_FILES/magiskboot" ] || die "找不到解壓後的 ${MAGISK_FILES}，請先執行 ./momobook/scripts/00_download_assets.sh"
[ -s "$WEBVIEW_APK" ] || die "找不到 ${WEBVIEW_APK}，請先執行 ./momobook/scripts/00_download_assets.sh"

require_adb_device
detect_slot
detect_panel_type
detect_firmware_guard

if [ "$PANEL_TYPE" = "color" ] && [ -z "${MOMO_CUSTOM_LOADER:-}" ]; then
  log_warn "彩色版 momoBOOK (A06)：使用通用 RAM-only SPL Loader（只載入記憶體不寫入 eMMC）；若 Loader 不相容，請改用 LZ-cpu326/momobook-open 的 A06 loader 並設定 MOMO_CUSTOM_LOADER。"
fi

BACKUP_DIR="${MOMO_BACKUP_DIR:-$BACKUPS_DIR/latest}"
[ -d "$BACKUP_DIR" ] || die "找不到備份目錄（請先執行 01_backup_device.sh 或指定 MOMO_BACKUP_DIR）。"
BACKUP_DIR="$(cd "$BACKUP_DIR" && pwd)"

# Guard against cross-device / cross-firmware / cross-slot boot flashing!
CURRENT_FOTA="$(adb_s shell getprop ro.fota.version | tr -d '\r\n')"
if [ "${MOMO_FORCE_BACKUP_MISMATCH:-0}" != "1" ]; then
  if [ -f "$BACKUP_DIR/serial.txt" ]; then
    BAK_SERIAL="$(tr -d '\r\n' < "$BACKUP_DIR/serial.txt")"
    [ "$BAK_SERIAL" = "$SERIAL" ] || die "備份序號 ($BAK_SERIAL) 與目前連線裝置 ($SERIAL) 不符！請先對此機執行 01_backup_device.sh，切勿跨機刷寫 boot。"
  else
    # Fallback check against directory basename (<SERIAL>-<TIMESTAMP>)
    case "$(basename "$BACKUP_DIR")" in
      "${SERIAL}-"*) ;;
      *) die "備份目錄 ($(basename "$BACKUP_DIR")) 缺少 serial.txt 且名稱與目前裝置序號 ($SERIAL) 不符！請先重新執行 01_backup_device.sh。" ;;
    esac
  fi
  if [ -f "$BACKUP_DIR/panel_type.txt" ]; then
    BAK_PANEL="$(tr -d '\r\n' < "$BACKUP_DIR/panel_type.txt")"
    [ "$BAK_PANEL" = "$PANEL_TYPE" ] || die "備份面板類型 ($BAK_PANEL) 與目前裝置 ($PANEL_TYPE) 不符！禁止跨黑白／彩色機刷寫 boot。"
  else
    log_warn "舊版備份缺少 panel_type.txt，略過面板比對（建議確認該備份確屬此台 $PANEL_TYPE 裝置）。"
  fi
  if [ -f "$BACKUP_DIR/fota_version.txt" ]; then
    BAK_FOTA="$(tr -d '\r\n' < "$BACKUP_DIR/fota_version.txt")"
    [ "$BAK_FOTA" = "$CURRENT_FOTA" ] || die "備份韌體版本 ($BAK_FOTA) 與目前裝置 ($CURRENT_FOTA) 不符！禁止跨韌體版本刷寫 boot。"
  else
    log_warn "舊版備份缺少 fota_version.txt，略過韌體比對（目前裝置韌體：${CURRENT_FOTA}）。"
  fi
  if [ -f "$BACKUP_DIR/slot_suffix.txt" ]; then
    BAK_SLOT="$(tr -d '\r\n' < "$BACKUP_DIR/slot_suffix.txt")"
    [ "$BAK_SLOT" = "$SLOT" ] || die "備份槽位 ($BAK_SLOT) 與目前槽位 ($SLOT) 不符！請重新備份目前槽位後再刷寫。"
  fi
fi

RAW_BOOT="$BACKUP_DIR/${BOOT_PART}.img"
verify_android_boot_magic "$RAW_BOOT"
if [ -f "$BACKUP_DIR/partitions_sha256.txt" ]; then
  BAK_BOOT_SHA="$(awk -v f="${BOOT_PART}.img" '$2 == f {print $1}' "$BACKUP_DIR/partitions_sha256.txt" | head -n1)"
  if [ -n "$BAK_BOOT_SHA" ]; then
    CUR_BOOT_SHA="$(shasum -a 256 "$RAW_BOOT" | awk '{print $1}')"
    [ "$BAK_BOOT_SHA" = "$CUR_BOOT_SHA" ] || die "$RAW_BOOT 與 partitions_sha256.txt 雜湊不符（檔案可能已損毀）！請重新執行 01_backup_device.sh。"
  fi
fi

log_info "使用備份映像：$RAW_BOOT"
adb_s wait-for-device
adb_s shell "rm -rf /data/local/tmp/magisk_patch && mkdir -p /data/local/tmp/magisk_patch"
adb_s push "$MAGISK_FILES/." /data/local/tmp/magisk_patch/
adb_s push "$RAW_BOOT" /data/local/tmp/magisk_patch/boot.img
adb_s push "$MOMO_DIR/overlay.d/momo.rc" /data/local/tmp/magisk_patch/momo.rc

log_info "在實機修補 boot.img 並注入 overlay.d/momo.rc..."
adb_s shell "cd /data/local/tmp/magisk_patch && chmod 755 * && \
  BOOTMODE=true KEEPVERITY=true KEEPFORCEENCRYPT=false sh boot_patch.sh boot.img && \
  ./magiskboot cpio ramdisk.cpio 'add 0644 overlay.d/momo.rc momo.rc' && \
  ./magiskboot repack boot.img new-boot.img"

PATCHED_BOOT="$BACKUP_DIR/${BOOT_PART}_magisk.img"
VERIFY_BOOT="$BACKUP_DIR/${BOOT_PART}_verify.img"
adb_s pull /data/local/tmp/magisk_patch/new-boot.img "$PATCHED_BOOT"
verify_android_boot_magic "$PATCHED_BOOT"
EXPECTED_SHA="$(shasum -a 256 "$PATCHED_BOOT" | awk '{print $1}')"

if [ "${MOMO_AUTO_CONFIRM:-0}" != "1" ]; then
  echo "" >&2
  echo "======================================================================" >&2
  echo "準備寫入 eMMC（請確認以下刷寫資訊）：" >&2
  echo "  面板類型   : $PANEL_TYPE" >&2
  echo "  目標分區   : $BOOT_PART (slot=$SLOT)" >&2
  echo "  修補映像   : $PATCHED_BOOT" >&2
  echo "  映像 SHA256: $EXPECTED_SHA" >&2
  echo "  原廠備份   : $RAW_BOOT" >&2
  echo "======================================================================" >&2
  if [ -t 0 ]; then
    printf "確認寫入 ${BOOT_PART}？[y/N]: " >&2
    read -r confirm_flash
    case "$confirm_flash" in
      y|Y|yes|YES) ;;
      *) die "使用者取消刷寫。" ;;
    esac
  else
    die "非互動模式下寫入 eMMC 需明確設定 MOMO_AUTO_CONFIRM=1。"
  fi
fi

log_info "進入 Maskrom 刷寫 $BOOT_PART 並讀回驗證 SHA-256..."
adb_s reboot loader
wait_for_rk_mode "Loader" 30
rkdeveloptool reboot-maskrom
wait_for_rk_mode "Maskrom" 30
rkdeveloptool boot "$SPL_PATCHED"
sleep 3

rkdeveloptool write-partition "$BOOT_PART" "$PATCHED_BOOT"
rkdeveloptool read-partition "$BOOT_PART" "$VERIFY_BOOT"
ACTUAL_SHA="$(shasum -a 256 "$VERIFY_BOOT" | awk '{print $1}')"

if [ "$EXPECTED_SHA" != "$ACTUAL_SHA" ]; then
  die "寫回驗證失敗！EXPECTED=$EXPECTED_SHA ACTUAL=${ACTUAL_SHA}（請勿重開機，先重新 write-partition）。"
fi
log_info "SHA-256 驗證一致：${ACTUAL_SHA}，重開機中..."
rkdeveloptool reboot

log_info "等待裝置開機完成..."
adb_s wait-for-device
until [ "$(adb_s shell getprop sys.boot_completed | tr -d '\r\n')" = "1" ]; do
  sleep 2
done

SU_ID=""
for _ in $(seq 1 15); do
  SU_ID="$(adb_s shell "/debug_ramdisk/su -c id" 2>/dev/null | tr -d '\r' || true)"
  if echo "$SU_ID" | grep -q "uid=0(root)"; then
    break
  fi
  sleep 2
done
echo "$SU_ID" | grep -q "uid=0(root)" || die "Root 驗證失敗（等待 overlay.d/momo.rc 授權逾時）：$SU_ID"
log_info "Root 驗證成功：$SU_ID"

log_info "補齊 /data/adb/magisk/ 並部署 momo_open_zram 與 momo_webview 模組..."
adb_s shell "rm -rf /data/local/tmp/magisk_env /data/local/tmp/momo_modules && mkdir -p /data/local/tmp/magisk_env /data/local/tmp/momo_modules"
adb_s push "$MAGISK_FILES/." /data/local/tmp/magisk_env/
adb_s push "$MOMO_DIR/modules/momo_open_zram" /data/local/tmp/momo_modules/
adb_s push "$MOMO_DIR/modules/momo_webview" /data/local/tmp/momo_modules/
adb_s push "$WEBVIEW_APK" /data/local/tmp/momo_modules/momo_webview/webview.apk

adb_s shell "/debug_ramdisk/su -c '
mkdir -p /data/adb/magisk /data/adb/modules
cp -a /data/local/tmp/magisk_env/* /data/adb/magisk/
chown -R 0:0 /data/adb/magisk
chmod 755 /data/adb/magisk/*
[ -f /data/adb/magisk/stub.apk ] && chmod 644 /data/adb/magisk/stub.apk || true
/debug_ramdisk/magisk --restorecon

mkdir -p /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/oat
mv /data/local/tmp/momo_modules/momo_webview/webview.apk /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/webview.apk
touch /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/oat/.replace

rm -rf /data/adb/modules/momo_open_zram /data/adb/modules/momo_webview
cp -a /data/local/tmp/momo_modules/momo_open_zram /data/adb/modules/
cp -a /data/local/tmp/momo_modules/momo_webview /data/adb/modules/
chown -R 0:0 /data/adb/modules/momo_open_zram /data/adb/modules/momo_webview
chmod 755 /data/adb/modules/momo_open_zram /data/adb/modules/momo_open_zram/post-fs-data.sh /data/adb/modules/momo_open_zram/service.sh
chmod 644 /data/adb/modules/momo_open_zram/module.prop
chmod 755 /data/adb/modules/momo_webview /data/adb/modules/momo_webview/system /data/adb/modules/momo_webview/system/product /data/adb/modules/momo_webview/system/product/app /data/adb/modules/momo_webview/system/product/app/webview /data/adb/modules/momo_webview/system/product/app/webview/oat
chmod 644 /data/adb/modules/momo_webview/module.prop /data/adb/modules/momo_webview/system/product/app/webview/webview.apk /data/adb/modules/momo_webview/system/product/app/webview/oat/.replace
rm -rf /data/system/package_cache/* /data/local/tmp/magisk_env /data/local/tmp/momo_modules /data/local/tmp/magisk_patch
'"

log_info "模組部署完成，重開機套用解除安裝鎖、ZRAM 與新 WebView..."
adb_s reboot
