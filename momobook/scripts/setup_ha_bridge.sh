#!/usr/bin/env bash
# Deploy momoBOOK <-> Home Assistant bridge (`hapost.dex` + `ha-report.sh` + optional `card`)
# onto a rooted momoBOOK running moobook-888-launcher (`local.momobook.dashboard`).
#
# Secrets (`url`, `token`, `pin`) are streamed directly via stdin into root-only `chmod 600`
# files under `/data/adb/momobook-ha/` (never staged in `/data/local/tmp/`).
#
# Usage:
#   ./momobook/scripts/setup_ha_bridge.sh [--card /path/to/card] [--dash 0|15|30|60] [--pin <64-hex-sha256>]

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_common.sh"

CARD_FILE=""
DASH_MINUTES=""
EXPLICIT_PIN=""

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
        0|15|30|60) ;;
        *) die "--dash 僅支援 0|15|30|60（0=使用中更新，15/30/60=立架間隔分鐘）" ;;
      esac
      ;;
    --pin)
      shift
      EXPLICIT_PIN="$(printf '%s' "${1:-}" | tr '[:upper:]' '[:lower:]')"
      case "$EXPLICIT_PIN" in
        *[!0-9a-f]*|'') die "--pin 必須為 64 字元十六進位 SHA-256 指紋" ;;
      esac
      [ "${#EXPLICIT_PIN}" -eq 64 ] || die "--pin 必須為 64 字元十六進位 SHA-256 指紋"
      ;;
    -h|--help)
      echo "Usage: $0 [--card /path/to/card] [--dash 0|15|30|60] [--pin <64-hex-sha256>]"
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

# Portable newest build-tools d8 discovery (BSD/macOS sort lacks GNU -V)
D8_BIN="$(python3 - "$ANDROID_HOME/build-tools" <<'PY'
import os, re, sys
root = sys.argv[1]
if not os.path.isdir(root):
    sys.exit(0)
candidates = []
for entry in os.listdir(root):
    d8 = os.path.join(root, entry, "d8")
    if os.path.isfile(d8) and os.access(d8, os.X_OK):
        key = [int(p) if p.isdigit() else p for p in re.split(r"([0-9]+)", entry)]
        candidates.append((key, d8))
if candidates:
    candidates.sort(key=lambda x: x[0])
    print(candidates[-1][1])
PY
)"
[ -x "$D8_BIN" ] || die "找不到 Android build-tools 的 d8（請確認 ANDROID_HOME=$ANDROID_HOME）"

TMP_DIR="$(mktemp -d)"
cleanup() {
  rm -rf "$TMP_DIR"
  adb_s shell "rm -f /data/local/tmp/hapost.dex /data/local/tmp/ha-report.sh /data/local/tmp/ha-card.conf" >/dev/null 2>&1 || true
  adb_s shell "/debug_ramdisk/su -c 'rm -f /data/adb/momobook-ha/.url.new /data/adb/momobook-ha/.pin.new /data/adb/momobook-ha/.token.new'" >/dev/null 2>&1 || true
}
trap cleanup EXIT

log_info "編譯 HaPost.java -> hapost.dex..."
mkdir -p "$TMP_DIR/classes"
javac --release 8 -encoding UTF-8 -d "$TMP_DIR/classes" "$MOMO_DIR/ha/HaPost.java"
"$D8_BIN" --min-api 24 --output "$TMP_DIR" "$TMP_DIR/classes"/*.class
mv "$TMP_DIR/classes.dex" "$TMP_DIR/hapost.dex"

printf "請輸入 Home Assistant HTTPS 網址（例如 https://192.168.1.10:8123）: "
read -r HA_URL_RAW

# Parse URL with urllib.parse (supports IPv6 literals, uppercase scheme, default port)
PARSED_URL="$(python3 - "$HA_URL_RAW" <<'PY'
import sys, urllib.parse
raw = sys.argv[1].strip().rstrip("/")
u = urllib.parse.urlsplit(raw)
if u.scheme.lower() != "https" or not u.hostname:
    sys.stderr.write("URL must use https:// with a valid hostname\n")
    sys.exit(1)
try:
    port = u.port or 443
except ValueError:
    sys.stderr.write("Invalid port in URL\n")
    sys.exit(1)
norm_host = f"[{u.hostname}]" if ":" in u.hostname else u.hostname
norm_url = f"https://{norm_host}:{port}{u.path}".rstrip("/")
print(f"{norm_url}\t{u.hostname}\t{port}")
PY
)" || die "為了安全傳輸權杖，HA 網址必須是合法的 https:// 網址"

IFS=$'\t' read -r HA_URL HA_HOST HA_PORT <<< "$PARSED_URL"

if [ -n "$EXPLICIT_PIN" ]; then
  HA_PIN="$EXPLICIT_PIN"
  log_info "使用使用者指定的憑證指紋（SHA-256）：$HA_PIN"
else
  log_info "連線 ${HA_HOST}:${HA_PORT} 檢視 TLS 憑證指紋..."
  CERT_INFO="$(python3 - "$HA_HOST" "$HA_PORT" <<'PY'
import hashlib, socket, ssl, sys
host, port = sys.argv[1], int(sys.argv[2])
verified = False
cert_dict = {}
der = None
try:
    ctx = ssl.create_default_context()
    with socket.create_connection((host, port), timeout=10) as sock:
        with ctx.wrap_socket(sock, server_hostname=host) as ssock:
            der = ssock.getpeercert(True)
            cert_dict = ssock.getpeercert(False) or {}
            verified = True
except ssl.SSLError:
    ctx = ssl.create_default_context()
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    with socket.create_connection((host, port), timeout=10) as sock:
        with ctx.wrap_socket(sock, server_hostname=host) as ssock:
            der = ssock.getpeercert(True)
if not der:
    sys.stderr.write("No server certificate received\n")
    sys.exit(1)
pin = hashlib.sha256(der).hexdigest()
subj = ", ".join(f"{k}={v}" for rdn in cert_dict.get("subject", ()) for k, v in rdn) or "(自簽或未驗證主旨)"
print(f"{pin}\t{1 if verified else 0}\t{subj}")
PY
)" || die "無法取得 ${HA_HOST}:${HA_PORT} 的 TLS 憑證"

  IFS=$'\t' read -r HA_PIN CERT_VERIFIED CERT_SUBJECT <<< "$CERT_INFO"
  [ "${#HA_PIN}" -eq 64 ] || die "取得憑證指紋失敗：$HA_PIN"
  echo "----------------------------------------------------------------------"
  echo "主機：${HA_HOST}:${HA_PORT}"
  echo "憑證驗證狀態：$( [ "$CERT_VERIFIED" = "1" ] && echo "系統信任 CA 驗證通過" || echo "自簽／未受系統 CA 信任（請務必手動核對指紋！）" )"
  echo "憑證主旨：${CERT_SUBJECT}"
  echo "SHA-256 指紋：${HA_PIN}"
  echo "----------------------------------------------------------------------"
  printf "請核對上述指紋是否為你的 Home Assistant 伺服器，確認信任並繼續？ [y/N]: "
  read -r CONFIRM_PIN
  case "$CONFIRM_PIN" in
    y|Y|yes|YES) ;;
    *) die "已取消部署（可用 --pin <64位指紋> 傳入事前驗證過的指紋）" ;;
  esac
fi

printf "請貼上 HA 長期存取權杖（輸入不顯示）: "
read -rs HA_TOKEN
echo ""
[ -n "$HA_TOKEN" ] || die "長期存取權杖不可為空"

log_info "以 root-only (chmod 600) 串流寫入暫存憑證與權杖（不經 /data/local/tmp），全數完成後原子切換..."
adb_s shell "/debug_ramdisk/su -c 'umask 077; mkdir -p /data/adb/momobook-ha /data/adb/service.d && chmod 700 /data/adb/momobook-ha && cat > /data/adb/momobook-ha/.url.new'" <<< "$HA_URL"
adb_s shell "/debug_ramdisk/su -c 'umask 077; cat > /data/adb/momobook-ha/.pin.new'" <<< "$HA_PIN"
adb_s shell "/debug_ramdisk/su -c 'umask 077; cat > /data/adb/momobook-ha/.token.new'" <<< "$HA_TOKEN"
unset HA_TOKEN

log_info "推送 hapost.dex 與 ha-report.sh..."
adb_s push "$TMP_DIR/hapost.dex" /data/local/tmp/hapost.dex >/dev/null
adb_s push "$MOMO_DIR/ha/ha-report.sh" /data/local/tmp/ha-report.sh >/dev/null
if [ -n "$CARD_FILE" ]; then
  adb_s push "$CARD_FILE" /data/local/tmp/ha-card.conf >/dev/null
fi

adb_s shell "/debug_ramdisk/su -c '
D=/data/adb/momobook-ha
mv \"\$D/.url.new\" \"\$D/url\" && mv \"\$D/.pin.new\" \"\$D/pin\" && mv \"\$D/.token.new\" \"\$D/token\"
mv /data/local/tmp/hapost.dex /data/local/tmp/ha-report.sh \"\$D/\"
if [ -f /data/local/tmp/ha-card.conf ]; then
  mv /data/local/tmp/ha-card.conf \"\$D/card\"
  chmod 600 \"\$D/card\"
fi
chmod 700 \"\$D\"
chmod 600 \"\$D/url\" \"\$D/token\" \"\$D/pin\"
chmod 644 \"\$D/hapost.dex\"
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

log_info "停止舊有回報程序並啟動開機自動執行服務..."
# Separate su call so the shell command line does not contain the literal target filename
adb_s shell "/debug_ramdisk/su -c 'pkill -f \"/data/adb/momobook-ha/[h]a-report.sh\" 2>/dev/null || true'"
adb_s shell "/debug_ramdisk/su -c '
printf \"%s\n\" \"#!/system/bin/sh\" \"nohup sh /data/adb/momobook-ha/ha-report.sh >/dev/null 2>&1 &\" > /data/adb/service.d/momobook-ha.sh
chmod 755 /data/adb/service.d/momobook-ha.sh
sh /data/adb/service.d/momobook-ha.sh
'"

log_info "完成！可在 moobook-888-launcher 主題 1 選用「HA 狀態卡」小工具，並於「無線傳書 · 閱讀統計 · HA 動態待機」調整待機儀表板樣式。"
