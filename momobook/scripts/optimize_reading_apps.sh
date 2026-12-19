#!/usr/bin/env bash
# Optional post-install optimization script for momoBOOK (Mono & Color):
#   - Pushes momotune.sh to /data/local/tmp/
#   - Applies HyRead Cromite WebView PartitionAllocDanglingPtr crash fix
#   - Runs AOT speed compilation on installed reading apps (+7~12% faster cold start)
#   - Optionally enables page-turn boost (CPU 1104MHz / GPU 600MHz)
#   - Optionally disables 7 unused preloaded services (~45MB RAM saved)
#   - Optionally installs volume-key page turn or experimental gesture scripts
#   - Optionally deploys StressTest .replace Magisk module
#
# Usage:
#   ./momobook/scripts/optimize_reading_apps.sh [--with-fast] [--disable-bloat] [--with-keys] [--hide-stresstest] [--setup-koreader] [--contrast 80]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

WITH_FAST=0
DISABLE_BLOAT=0
WITH_KEYS=0
HIDE_STRESSTEST=0
SETUP_KOREADER=0
CONTRAST=""

while [ $# -gt 0 ]; do
  case "$1" in
    --with-fast) WITH_FAST=1 ;;
    --disable-bloat) DISABLE_BLOAT=1 ;;
    --with-keys) WITH_KEYS=1 ;;
    --hide-stresstest) HIDE_STRESSTEST=1 ;;
    --setup-koreader) SETUP_KOREADER=1 ;;
    --contrast)
      shift
      CONTRAST="${1:-}"
      [ -n "$CONTRAST" ] || die "--contrast 需要數值（32-128）"
      ;;
    -h|--help)
      echo "Usage: $0 [--with-fast] [--disable-bloat] [--with-keys] [--hide-stresstest] [--setup-koreader] [--contrast 80]"
      exit 0
      ;;
    *) die "未知參數：$1" ;;
  esac
  shift
done

require_adb_device
detect_panel_type

log_info "推送 momotune.sh 至裝置 /data/local/tmp/momotune.sh..."
adb_s push "$MOMO_DIR/scripts/momotune.sh" /data/local/tmp/momotune.sh >/dev/null
adb_s shell "chmod 755 /data/local/tmp/momotune.sh"

READERS=(
  "com.hyread.reader.v3"
  "tw.ebookservice.voler"
  "tw.edu.nlpi.reader"
  "com.readmoo.mooreader.v2"
  "com.moan.momoeinkreader"
  "org.koreader.launcher"
  "com.bilingify.readest"
  "com.amazon.kindle"
)

for pkg in "${READERS[@]}"; do
  if adb_s shell pm path "$pkg" >/dev/null 2>&1; then
    log_info "進行 speed 預先編譯：$pkg"
    adb_s shell "cmd package compile -m speed -f $pkg" >/dev/null 2>&1 || true
  fi
done

if adb_s shell pm path com.hyread.reader.v3 >/dev/null 2>&1; then
  log_info "套用 HyRead Cromite WebView DanglingPtr 修復..."
  adb_s shell "MOMO_PANEL_TYPE=$PANEL_TYPE sh /data/local/tmp/momotune.sh hyread-fix on"
fi

if [ "$WITH_FAST" -eq 1 ]; then
  log_info "開啟翻頁加速（CPU >= 1104 MHz / GPU >= 600 MHz）..."
  adb_s shell "/debug_ramdisk/su -c 'MOMO_PANEL_TYPE=$PANEL_TYPE sh /data/local/tmp/momotune.sh fast on'"
fi

if [ "$DISABLE_BLOAT" -eq 1 ]; then
  log_info "停用 7 個無用預載背景服務..."
  adb_s shell "MOMO_PANEL_TYPE=$PANEL_TYPE sh /data/local/tmp/momotune.sh bloat disable"
fi

if [ -n "$CONTRAST" ]; then
  if [ "$PANEL_TYPE" = "color" ]; then
    log_info "設定彩色版 RKCFA 對比：$CONTRAST"
    adb_s shell "/debug_ramdisk/su -c 'MOMO_PANEL_TYPE=color sh /data/local/tmp/momotune.sh contrast $CONTRAST'"
  else
    log_warn "目前為黑白版 ($PANEL_TYPE)，自動略過彩色專屬 --contrast 設定。"
  fi
fi

if [ "$WITH_KEYS" -eq 1 ]; then
  log_info "安裝實體音量鍵翻頁（gpio-keys 熱重映）..."
  adb_s push "$MOMO_DIR/tweaks/keys/gpio-keys.kl" /data/local/tmp/gpio-keys.kl >/dev/null
  adb_s push "$MOMO_DIR/tweaks/keys/momo-keys.sh" /data/local/tmp/momo-keys.sh >/dev/null
  adb_s shell "/debug_ramdisk/su -c 'pkill -f \"/data/adb/service.d/[m]omo-keys.sh\" 2>/dev/null || true'"
  adb_s shell "/debug_ramdisk/su -c '
    mkdir -p /data/system/devices/keylayout /data/adb/service.d
    cp /data/local/tmp/gpio-keys.kl /data/system/devices/keylayout/gpio-keys.kl
    chown -R system:system /data/system/devices
    chmod 644 /data/system/devices/keylayout/gpio-keys.kl
    restorecon -R /data/system/devices
    cp /data/local/tmp/momo-keys.sh /data/adb/service.d/momo-keys.sh
    chmod 755 /data/adb/service.d/momo-keys.sh
    echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/unbind 2>/dev/null || true
    sleep 1
    echo gpio-keys > /sys/bus/platform/drivers/gpio-keys/bind 2>/dev/null || true
    nohup sh /data/adb/service.d/momo-keys.sh >/dev/null 2>&1 &
  '"
fi

if [ "$HIDE_STRESSTEST" -eq 1 ]; then
  log_info "部署 Magisk 模組隱藏工廠常駐 App (StressTest)..."
  adb_s shell "rm -rf /data/local/tmp/momo_hide_stresstest"
  adb_s push "$MOMO_DIR/modules/momo_hide_stresstest" /data/local/tmp/momo_hide_stresstest >/dev/null
  adb_s shell "/debug_ramdisk/su -c '
    rm -rf /data/adb/modules/momo_hide_stresstest
    cp -a /data/local/tmp/momo_hide_stresstest /data/adb/modules/
    chown -R 0:0 /data/adb/modules/momo_hide_stresstest
    chmod 755 /data/adb/modules/momo_hide_stresstest /data/adb/modules/momo_hide_stresstest/system /data/adb/modules/momo_hide_stresstest/system/priv-app /data/adb/modules/momo_hide_stresstest/system/priv-app/StressTest
    chmod 644 /data/adb/modules/momo_hide_stresstest/module.prop /data/adb/modules/momo_hide_stresstest/system/priv-app/StressTest/.replace
    rm -rf /data/local/tmp/momo_hide_stresstest
  '"
  log_warn "StressTest 隱藏模組需重新開機後生效。"
fi

if [ "$SETUP_KOREADER" -eq 1 ]; then
  log_info "設定 KOReader 繁中字型與 .txt 段落重排..."
  adb_s shell "am force-stop org.koreader.launcher" >/dev/null 2>&1 || true
  adb_s shell "mkdir -p /sdcard/koreader/fonts"
  adb_s push "$REPO_ROOT/app/src/main/res/font/huninn.ttf" /sdcard/koreader/fonts/jf-openhuninn-2.1.ttf >/dev/null
  adb_s push "$REPO_ROOT/app/src/main/res/font/iansui.ttf" /sdcard/koreader/fonts/Iansui-Regular.ttf >/dev/null
  # If HyRead is installed, also copy its bundled SIL OFL 1.1 Source Han Serif TC (never copy commercial DF* fonts)
  adb_s shell "/debug_ramdisk/su -c '
    if [ -f /data/data/com.hyread.reader.v3/files/source_han_regular.otf ]; then
      cp /data/data/com.hyread.reader.v3/files/source_han_regular.otf /sdcard/koreader/fonts/
    fi
  '" >/dev/null 2>&1 || true
  adb_s shell '
    CFG=/sdcard/koreader/settings.reader.lua
    if [ ! -f "$CFG" ]; then
      printf "%s\n" "return {" "}" > "$CFG"
    fi
    insert_lua_kv() {
      key="$1"; line="$2"
      grep -q "$key" "$CFG" && return 0
      TMP="${CFG}.tmp"
      inserted=0
      while IFS= read -r l || [ -n "$l" ]; do
        printf "%s\n" "$l"
        if [ "$inserted" -eq 0 ] && [ "$l" = "return {" ]; then
          printf "    %s\n" "$line"
          inserted=1
        fi
      done < "$CFG" > "$TMP" && mv "$TMP" "$CFG"
    }
    insert_lua_kv "txt_preformatted" "[\"txt_preformatted\"] = 0,"
    insert_lua_kv "text_lang_fallback" "[\"text_lang_fallback\"] = \"zh-TW\","
    if [ -f /sdcard/koreader/fonts/source_han_regular.otf ]; then
      insert_lua_kv "cre_font" "[\"cre_font\"] = \"Source Han Serif TC\","
    fi
  '
fi

log_info "最佳化腳本執行完成！"
