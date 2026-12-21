#!/usr/bin/env bash
# Stage 1: Verify ADB unlock, detect active slot, dump package list,
# boot RAM-only patched SPL Loader in Maskrom, and back up all critical partitions.
#
# Usage:
#   ./momobook/scripts/01_backup_device.sh

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

require_cmd rkdeveloptool
require_cmd shasum
require_cmd python3

require_adb_device
detect_slot
detect_panel_type
detect_firmware_guard

SPL_PATCHED="${MOMO_CUSTOM_LOADER:-$DOWNLOADS_DIR/rk356x_spl_loader_patched.bin}"
[ -s "$SPL_PATCHED" ] || die "找不到 ${SPL_PATCHED}，請先執行 ./momobook/scripts/00_download_assets.sh"

if [ "$PANEL_TYPE" = "color" ] && [ -z "${MOMO_CUSTOM_LOADER:-}" ]; then
  log_warn "彩色版 momoBOOK (A06)：將使用通用 RAM-only SPL Loader（只載入記憶體不寫入 eMMC）；若 Loader 不相容，請改用對應 A06 loader 並設定 MOMO_CUSTOM_LOADER。"
fi

TIMESTAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_DIR="$BACKUPS_DIR/${SERIAL}-${TIMESTAMP}"
mkdir -p "$BACKUP_DIR"

log_info "備份套件清單與裝置資訊至 $BACKUP_DIR"
printf '%s\n' "$SERIAL" > "$BACKUP_DIR/serial.txt"
printf '%s\n' "$PANEL_TYPE" > "$BACKUP_DIR/panel_type.txt"
adb_s shell getprop ro.fota.version | tr -d '\r' > "$BACKUP_DIR/fota_version.txt"
adb_s shell getprop ro.boot.slot_suffix | tr -d '\r' > "$BACKUP_DIR/slot_suffix.txt"
adb_s shell pm list packages -f > "$BACKUP_DIR/backup_packages_with_paths.txt"
adb_s shell pm list packages > "$BACKUP_DIR/backup_packages.txt"

IN_MASKROM=0
on_backup_exit() {
  local rc=$?
  if [ "$rc" -ne 0 ] && [ "$IN_MASKROM" -eq 1 ]; then
    log_warn "備份流程在 Maskrom/Loader 階段中斷（exit=${rc}）。"
    log_warn "嘗試執行 rkdeveloptool reboot 退出；若 USB 無回應，請長按實體電源鍵約 15～20 秒強制重啟。"
    rkdeveloptool reboot >/dev/null 2>&1 || true
  fi
}
trap on_backup_exit EXIT

log_info "重啟至 Rockchip Loader 模式..."
adb_s reboot loader
IN_MASKROM=1
wait_for_rk_mode "Loader" 30

log_info "切換至 Maskrom 模式並於 RAM 載入修補版 SPL Loader（不寫入 U-Boot）..."
rkdeveloptool reboot-maskrom
wait_for_rk_mode "Maskrom" 30
rkdeveloptool boot "$SPL_PATCHED"
sleep 3

log_info "讀取分區表與備份關鍵分區..."
(
  cd "$BACKUP_DIR"
  rkdeveloptool list-partitions > partitions.txt
  for part in security uboot_a uboot_b waveform trust_a trust_b misc dtbo_a dtbo_b vbmeta_a vbmeta_b boot_a boot_b baseparameter; do
    if grep -qw "$part" partitions.txt; then
      log_info "讀取分區：$part"
      rkdeveloptool read-partition "$part" "${part}.img"
    else
      if [ "$part" = "boot_a" ] || [ "$part" = "boot_b" ]; then
        die "分區表缺少關鍵分區：${part}（請檢查 partitions.txt）"
      fi
      log_warn "分區表未包含可選分區 ${part}，略過。"
    fi
  done

  log_info "二次讀取當前槽位 ${BOOT_PART} 以驗證可重複性..."
  rkdeveloptool read-partition "$BOOT_PART" "${BOOT_PART}_read2.img"

  verify_android_boot_magic "boot_a.img"
  verify_android_boot_magic "boot_b.img"
  verify_android_boot_magic "${BOOT_PART}_read2.img"

  sz1="$(wc -c < "${BOOT_PART}.img" | tr -d ' ')"
  sz2="$(wc -c < "${BOOT_PART}_read2.img" | tr -d ' ')"
  sz_a="$(wc -c < "boot_a.img" | tr -d ' ')"
  sz_b="$(wc -c < "boot_b.img" | tr -d ' ')"
  # Require >= 32 MiB (past the 0xCC wall), 512-byte sector aligned, and identical across reads/slots.
  [ "$sz1" -ge 33554432 ] && [ "$((sz1 % 512))" -eq 0 ] && [ "$sz1" = "$sz2" ] && [ "$sz_a" = "$sz_b" ] || \
    die "${BOOT_PART} 備份大小異常或不一致 (boot_a=$sz_a, boot_b=$sz_b, read2=$sz2)"
  sha1="$(shasum -a 256 "${BOOT_PART}.img" | awk '{print $1}')"
  sha2="$(shasum -a 256 "${BOOT_PART}_read2.img" | awk '{print $1}')"
  [ "$sha1" = "$sha2" ] || die "${BOOT_PART} 兩次讀取 SHA-256 不一致 ($sha1 vs $sha2)"
  rm -f "${BOOT_PART}_read2.img"

  shasum -a 256 *.img > partitions_sha256.txt
)

ln -sfn "$BACKUP_DIR" "$BACKUPS_DIR/latest"
log_info "備份與 ANDROID! 檔頭驗證完成：$BACKUP_DIR"
log_info "重開機回 Android..."
rkdeveloptool reboot
IN_MASKROM=0
