#!/usr/bin/env bash
# Re-install an existing app's split APKs in-place with installerPackageName=com.android.vending
# to bypass Google PairIP "Check that Google Play is enabled" checks for Aurora Store installs.
#
# Usage:
#   ./momobook/scripts/fix_pairip_installer.sh <package_name>
#   Example: ./momobook/scripts/fix_pairip_installer.sh com.onyx.galaxy.global.booxreader

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

PKG="${1:-}"
[ -n "$PKG" ] || die "用法：$0 <package_name>（例如 com.onyx.galaxy.global.booxreader）"

require_adb_device

log_info "以 -i com.android.vending 原地重裝 $PKG 的分割 APK..."
adb_s shell "/debug_ramdisk/su -c '
FIRST_PATH=\$(pm path $PKG | head -n1 | cut -d: -f2)
[ -n \"\$FIRST_PATH\" ] || { echo \"找不到套件 $PKG\" >&2; exit 1; }
DIR=\$(dirname \"\$FIRST_PATH\")
SID=\$(pm install-create -r -i com.android.vending | grep -oE \"[0-9]+\")
for f in \"\$DIR\"/*.apk; do
  SZ=\$(stat -c %s \"\$f\")
  cat \"\$f\" | pm install-write -S \$SZ \$SID \"\$(basename \"\$f\")\" -
done
pm install-commit \$SID
'"

log_info "完成！現在可嘗試重新開啟 ${PKG}。"
