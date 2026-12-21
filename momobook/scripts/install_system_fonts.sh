#!/usr/bin/env bash
# Deploy a Magisk system font module (momo_fonts) that replaces momoBOOK's single-weight
# NotoSansCJK-Regular.ttc (zh-Hant,zh-Bopo) with full multi-weight Noto Sans TC (SIL OFL 1.1).
#
# Usage:
#   ./momobook/scripts/install_system_fonts.sh [--no-reboot]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

require_cmd curl
require_cmd python3

NO_REBOOT=0
for arg in "$@"; do
  case "$arg" in
    --no-reboot) NO_REBOOT=1 ;;
    -h|--help) echo "Usage: $0 [--no-reboot]"; exit 0 ;;
    *) die "未知參數：${arg}" ;;
  esac
done

require_adb_device

SU_CHECK="$(adb_s shell "/debug_ramdisk/su -c 'id && [ -d /data/adb/modules ] && echo MODULES_OK'" 2>/dev/null | tr -d '\r' || true)"
echo "$SU_CHECK" | grep -q 'uid=0(root)' || die "尚未取得 Magisk Root（/debug_ramdisk/su 失敗），請先完成 ./momobook/scripts/02_root_and_modules.sh。"
echo "$SU_CHECK" | grep -q 'MODULES_OK' || die "找不到 /data/adb/modules，請先完成 ./momobook/scripts/02_root_and_modules.sh 並重開機。"

FONT_URL="https://github.com/google/fonts/raw/main/ofl/notosanstc/NotoSansTC%5Bwght%5D.ttf"
FONT_LOCAL="$DOWNLOADS_DIR/NotoSansTC-VF.ttf"
download_file "$FONT_URL" "$FONT_LOCAL"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

log_info "從實機讀取原始 /system/etc/fonts.xml..."
adb_s pull /system/etc/fonts.xml "$TMP_DIR/fonts_orig.xml" >/dev/null
[ -s "$TMP_DIR/fonts_orig.xml" ] || die "無法讀取 /system/etc/fonts.xml"

log_info "產生支援 Regular/Medium/SemiBold/Bold/Black 的 fonts.xml..."
python3 - "$TMP_DIR/fonts_orig.xml" "$TMP_DIR/fonts.xml" <<'PY'
import re, sys

src, dst = sys.argv[1], sys.argv[2]
xml = open(src, "r", encoding="utf-8").read()

replacement = '''<family lang="zh-Hant,zh-Bopo">
        <font weight="400" style="normal">NotoSansTC-VF.ttf
            <axis tag="wght" stylevalue="400" />
        </font>
        <font weight="500" style="normal">NotoSansTC-VF.ttf
            <axis tag="wght" stylevalue="500" />
        </font>
        <font weight="600" style="normal">NotoSansTC-VF.ttf
            <axis tag="wght" stylevalue="600" />
        </font>
        <font weight="700" style="normal">NotoSansTC-VF.ttf
            <axis tag="wght" stylevalue="700" />
        </font>
        <font weight="900" style="normal">NotoSansTC-VF.ttf
            <axis tag="wght" stylevalue="900" />
        </font>
        <font weight="400" style="normal" index="3" fallbackFor="serif">NotoSerifCJK-Regular.ttc</font>
    </family>'''

pattern = re.compile(r'<family\s+lang="zh-Hant,zh-Bopo">.*?</family>', re.DOTALL)
if not pattern.search(xml):
    sys.stderr.write("ERROR: zh-Hant,zh-Bopo family not found in fonts.xml\n")
    sys.exit(1)

updated = pattern.sub(replacement, xml, count=1)
open(dst, "w", encoding="utf-8", newline="\n").write(updated)
PY

log_info "推送並安裝 Magisk 系統字型模組 momo_fonts..."
adb_s shell "rm -rf /data/local/tmp/momo_fonts && mkdir -p /data/local/tmp/momo_fonts/system/etc /data/local/tmp/momo_fonts/system/fonts"
adb_s push "$MOMO_DIR/modules/momo_fonts/module.prop" /data/local/tmp/momo_fonts/module.prop >/dev/null
adb_s push "$TMP_DIR/fonts.xml" /data/local/tmp/momo_fonts/system/etc/fonts.xml >/dev/null
adb_s push "$FONT_LOCAL" /data/local/tmp/momo_fonts/system/fonts/NotoSansTC-VF.ttf >/dev/null

adb_s shell "/debug_ramdisk/su -c '
rm -rf /data/adb/modules/momo_fonts
cp -a /data/local/tmp/momo_fonts /data/adb/modules/
chown -R 0:0 /data/adb/modules/momo_fonts
chmod 755 /data/adb/modules/momo_fonts /data/adb/modules/momo_fonts/system /data/adb/modules/momo_fonts/system/etc /data/adb/modules/momo_fonts/system/fonts
chmod 644 /data/adb/modules/momo_fonts/module.prop /data/adb/modules/momo_fonts/system/etc/fonts.xml /data/adb/modules/momo_fonts/system/fonts/NotoSansTC-VF.ttf
chcon -R u:object_r:system_file:s0 /data/adb/modules/momo_fonts/system
rm -rf /data/local/tmp/momo_fonts
'"

if [ "$NO_REBOOT" -eq 0 ]; then
  log_info "重開機讓系統字型模組生效..."
  OLD_BOOT_ID="$(adb_s shell cat /proc/sys/kernel/random/boot_id | tr -d '\r\n')"
  adb_s reboot
  sleep 5
  adb_s wait-for-device
  until [ "$(adb_s shell cat /proc/sys/kernel/random/boot_id 2>/dev/null | tr -d '\r\n')" != "$OLD_BOOT_ID" ] && [ "$(adb_s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" = "1" ]; do
    sleep 2
  done
  log_info "已重開機完成，momo_fonts 系統多字重繁中字型已啟用！"
else
  log_warn "已部署 momo_fonts，請重新開機後生效。"
fi
