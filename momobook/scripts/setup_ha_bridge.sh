#!/usr/bin/env bash
# Deploy momoBOOK <-> Home Assistant bridge (`hapost.dex` + `ha-report.sh` + optional `card`)
# onto a rooted momoBOOK running moobook-888-launcher (`local.momobook.dashboard`).
#
# Secrets (`url`, `token`, `pin`) are written only to a temp dir, pushed to `/data/adb/momobook-ha/`
# (chmod 600, root-only), and deleted from the host immediately on exit.
#
# Usage:
#   ./momobook/scripts/setup_ha_bridge.sh [--card /path/to/card] [--dash 0|15|30|60]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

CARD_FILE=""
DASH_MINUTES=""

while [ $# -gt 0 ]; do
  case "$1" in
    --card)
      shift
      CARD_FILE="${1:-}"
      [ -f "$CARD_FILE" ] || die "找不到指定的 card 設定檔：$CARD_FILE"
      ;;
    --dash)
      shift
      DASH_MINUTES="${1:-}"
      case "$DASH_MINUTES" in
        ''|*[!0-9]*) die "--dash 需為非負整數（0=使用中更新，15/30/60=立架間隔分鐘）" ;;
      esac
      ;;
    -h|--help)
      echo "Usage: $0 [--card /path/to/card] [--dash 0|15|30|60]"
      exit 0
      ;;
    *) die "未知參數：$1" ;;
  esac
  shift
done

require_adb_device
require_cmd javac
require_cmd python3

ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
[ -d "$ANDROID_HOME" ] || ANDROID_HOME="$HOME/Library/Android/sdk"
D8_BIN="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name d8 2>/dev/null | sort -V | tail -n1 || true)"
[ -x "$D8_BIN" ] || die "找不到 Android build-tools 的 d8（請確認 ANDROID_HOME=$ANDROID_HOME）"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

log_info "編譯 HaPost.java -> hapost.dex..."
mkdir -p "$TMP_DIR/classes"
javac --release 8 -encoding UTF-8 -d "$TMP_DIR/classes" "$MOMO_DIR/ha/HaPost.java"
"$D8_BIN" --min-api 24 --output "$TMP_DIR" "$TMP_DIR/classes"/*.class
mv "$TMP_DIR/classes.dex" "$TMP_DIR/hapost.dex"

printf "請輸入 Home Assistant HTTPS 網址（例如 https://192.168.1.10:8123）: "
read -r HA_URL
HA_URL="${HA_URL%/}"
case "$HA_URL" in
  https://*) ;;
  *) die "為了安全傳輸權杖，HA 網址必須使用 https:// 開頭" ;;
esac

HOST_PORT="${HA_URL#https://}"
HOST_PORT="${HOST_PORT%%/*}"
HA_HOST="${HOST_PORT%%:*}"
if printf '%s' "$HOST_PORT" | grep -q ':'; then
  HA_PORT="${HOST_PORT##*:}"
else
  HA_PORT="443"
fi

log_info "擷取 ${HA_HOST}:${HA_PORT} 的 TLS 憑證 DER SHA-256 指紋..."
HA_PIN="$(python3 - "$HA_HOST" "$HA_PORT" <<'PY'
import hashlib, socket, ssl, sys
host, port = sys.argv[1], int(sys.argv[2])
ctx = ssl.create_default_context()
ctx.check_hostname = False
ctx.verify_mode = ssl.CERT_NONE
with socket.create_connection((host, port), timeout=10) as sock:
    with ctx.wrap_socket(sock, server_hostname=host) as ssock:
        der = ssock.getpeercert(True)
print(hashlib.sha256(der).hexdigest())
PY
)"
[ "${#HA_PIN}" -eq 64 ] || die "取得憑證指紋失敗：$HA_PIN"
log_info "憑證指紋（SHA-256）：$HA_PIN"

printf "請貼上 HA 長期存取權杖（輸入不顯示）: "
read -rs HA_TOKEN
echo ""
[ -n "$HA_TOKEN" ] || die "長期存取權杖不可為空"

printf '%s\n' "$HA_URL" > "$TMP_DIR/url"
printf '%s\n' "$HA_TOKEN" > "$TMP_DIR/token"
printf '%s\n' "$HA_PIN" > "$TMP_DIR/pin"

log_info "推送檔案到閱讀器 /data/adb/momobook-ha/..."
for f in url token pin hapost.dex; do
  adb_s push "$TMP_DIR/$f" "/data/local/tmp/$f" >/dev/null
done
adb_s push "$MOMO_DIR/ha/ha-report.sh" /data/local/tmp/ha-report.sh >/dev/null
if [ -n "$CARD_FILE" ]; then
  adb_s push "$CARD_FILE" /data/local/tmp/ha-card.conf >/dev/null
fi

adb_s shell "/debug_ramdisk/su -c '
D=/data/adb/momobook-ha
mkdir -p \"\$D\" /data/adb/service.d
mv /data/local/tmp/url /data/local/tmp/token /data/local/tmp/pin /data/local/tmp/hapost.dex /data/local/tmp/ha-report.sh \"\$D/\"
if [ -f /data/local/tmp/ha-card.conf ]; then
  mv /data/local/tmp/ha-card.conf \"\$D/card\"
  chmod 600 \"\$D/card\"
fi
chmod 700 \"\$D\"
chmod 600 \"\$D/url\" \"\$D/token\" \"\$D/pin\"
chmod 755 \"\$D/ha-report.sh\"
if [ -n \"${DASH_MINUTES}\" ]; then
  echo \"${DASH_MINUTES}\" > \"\$D/dash\"
fi
'"

log_info "測試 HA 憑證釘選與 REST API 連線..."
if adb_s shell "/debug_ramdisk/su -c 'CLASSPATH=/data/adb/momobook-ha/hapost.dex app_process /system/bin HaPost /data/adb/momobook-ha sensor.momobook_test \"{\\\"state\\\":\\\"ok\\\"}\"'"; then
  log_info "HA 連線測試成功！"
else
  log_warn "HA 連線測試未回傳 200/201，請檢查網址、權杖與防火牆設定。"
fi

log_info "安裝開機自動執行服務並啟動 ha-report.sh..."
adb_s shell "/debug_ramdisk/su -c '
pkill -f \"/data/adb/momobook-ha/[h]a-report.sh\" 2>/dev/null || true
printf \"%s\n\" \"#!/system/bin/sh\" \"nohup sh /data/adb/momobook-ha/ha-report.sh >/dev/null 2>&1 &\" > /data/adb/service.d/momobook-ha.sh
chmod 755 /data/adb/service.d/momobook-ha.sh
sh /data/adb/service.d/momobook-ha.sh
'"

log_info "完成！可在 moobook-888-launcher 主題 1 選用「HA 狀態卡」小工具，並於「無線傳書 · 閱讀統計 · HA 動態待機」調整待機儀表板樣式。"
