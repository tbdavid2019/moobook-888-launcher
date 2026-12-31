#!/usr/bin/env bash
# Shared helper functions for momoBOOK provisioning scripts.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MOMO_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$MOMO_DIR/.." && pwd)"
DOWNLOADS_DIR="${MOMO_DOWNLOADS_DIR:-$REPO_ROOT/downloads}"
BACKUPS_DIR="${MOMO_BACKUPS_DIR:-$REPO_ROOT/backups}"

log_info() { printf '[INFO] %s\n' "$*"; }
log_warn() { printf '[WARN] %s\n' "$*" >&2; }
log_err()  { printf '[ERR ] %s\n' "$*" >&2; }

die() {
  log_err "$*"
  exit 1
}

require_cmd() {
  local cmd="$1"
  command -v "$cmd" >/dev/null 2>&1 || die "找不到指令 '$cmd'，請先依 momobook/README.md 安裝 macOS 工具。"
}

print_unlock_instructions() {
  cat >&2 <<'EOF'

======================================================================
尚未偵測到已授權的 momoBOOK ADB 裝置！
請先教導／引導人類在實機完成「解鎖並開啟開發者／ADB 權限」：

  1. 提醒備份：系統重置會清除機內所有書檔與設定，先確認無未備份檔案。
  2. 在 momoBOOK 開啟「設定 → 系統重置」。
  3. 重開機停在歡迎畫面時，【絕對不要點「開始」】。
  4. 依序點擊螢幕角落：「右上 → 左下 → 右下」，再重複一次（共兩次）
     進入工程模式（MMI1 / MMI2）。
  5. 插上支援資料傳輸的 USB 線，若螢幕彈出「允許 USB 偵錯」請點選允許。

完成後再重新執行，或確認 `adb devices -l` 顯示狀態為 `device`。
======================================================================
EOF
}

require_adb_device() {
  require_cmd adb
  local devices
  devices="$(adb devices | awk 'NR>1 && $2=="device" {print $1}')"

  if [ -n "${ADB_SERIAL:-}" ]; then
    if ! printf '%s\n' "$devices" | grep -qx "$ADB_SERIAL"; then
      print_unlock_instructions
      die "指定的 ADB_SERIAL=$ADB_SERIAL 目前未連線或未授權。"
    fi
    SERIAL="$ADB_SERIAL"
  else
    local count
    count="$(printf '%s\n' "$devices" | sed '/^$/d' | wc -l | tr -d ' ')"
    if [ "$count" -eq 0 ]; then
      print_unlock_instructions
      die "目前沒有任何狀態為 device 的 ADB 裝置。"
    elif [ "$count" -gt 1 ]; then
      adb devices -l >&2
      die "偵測到多台 ADB 裝置，請先設定環境變數 export ADB_SERIAL=<序號> 再執行。"
    fi
    SERIAL="$(printf '%s\n' "$devices" | head -n1)"
  fi

  export SERIAL
  log_info "已連線裝置 SERIAL=$SERIAL"
}

adb_s() {
  adb -s "$SERIAL" "$@"
}

detect_slot() {
  SLOT="$(adb_s shell getprop ro.boot.slot_suffix | tr -d '\r\n')"
  if [ "$SLOT" != "_a" ] && [ "$SLOT" != "_b" ]; then
    die "無法識別的開機槽位 ro.boot.slot_suffix='$SLOT'（預期為 _a 或 _b）"
  fi
  export SLOT
  export BOOT_PART="boot${SLOT}"
  log_info "當前開機槽位 SLOT=${SLOT}（目標分區 ${BOOT_PART}）"
}

# Detect Monochrome (EPD108 A03) vs Color (ME0701-C-N A06 / Kaleido 3).
# If auto-detection cannot determine the panel type, prompt the user interactively.
detect_panel_type() {
  if [ -n "${MOMO_PANEL_TYPE:-}" ]; then
    case "${MOMO_PANEL_TYPE}" in
      monochrome|mono) PANEL_TYPE="monochrome" ;;
      color|kaleido3) PANEL_TYPE="color" ;;
      *) die "無效的 MOMO_PANEL_TYPE='${MOMO_PANEL_TYPE}'（僅支援 monochrome 或 color）" ;;
    esac
    export PANEL_TYPE
    log_info "使用指定面板類型 PANEL_TYPE=$PANEL_TYPE"
    return 0
  fi

  local has_rkcfa color_sat fota model waveform
  has_rkcfa="$(adb_s shell 'if [ -f /vendor/lib64/librkcfa.so ] || [ -f /vendor/lib/librkcfa.so ]; then echo 1; else echo 0; fi' | tr -d '\r\n')"
  color_sat="$(adb_s shell 'getprop persist.sys.mogu.color_saturation' | tr -d '\r\n')"
  fota="$(adb_s shell 'getprop ro.fota.version' | tr -d '\r\n')"
  model="$(adb_s shell 'getprop ro.product.model' | tr -d '\r\n')"
  waveform="$(adb_s shell 'cat /sys/devices/platform/ebc-dev/waveform_version 2>/dev/null || true' | tr -d '\r\n')"

  local combined color_signal=0 mono_signal=0
  combined="$(printf '%s %s %s' "$model" "$fota" "$waveform" | tr '[:upper:]' '[:lower:]')"
  if [ "$has_rkcfa" = "1" ] || printf '%s' "$combined" | grep -qE 'me0701-c|_a06_|ec070kc1|kaleido|color'; then
    color_signal=1
  fi
  if [ -n "$color_sat" ] && [ "$color_sat" != "0" ]; then
    color_signal=1
  fi
  if printf '%s' "$combined" | grep -qE '_a03_|ed070'; then
    mono_signal=1
  fi

  if [ "$color_signal" -eq 1 ] && [ "$mono_signal" -eq 0 ]; then
    PANEL_TYPE="color"
    export PANEL_TYPE
    log_info "自動偵測為【彩色版 momoBOOK】(rkcfa=$has_rkcfa, sat=$color_sat, fota=$fota, waveform=$waveform)"
    return 0
  fi

  if [ "$mono_signal" -eq 1 ] && [ "$color_signal" -eq 0 ]; then
    PANEL_TYPE="monochrome"
    export PANEL_TYPE
    log_info "自動偵測為【黑白版 momoBOOK】(fota=$fota, waveform=$waveform)"
    return 0
  fi

  if [ "$color_signal" -eq 1 ] && [ "$mono_signal" -eq 1 ]; then
    log_warn "面板偵測訊號衝突：color_signal=$color_signal（rkcfa=$has_rkcfa, sat=$color_sat），同時又出現 mono_signal=$mono_signal（model=$model, fota=$fota, waveform=$waveform）！"
  fi

  if [ -t 0 ]; then
    echo "" >&2
    echo "======================================================================" >&2
    echo "無法明確判定這台裝置是「黑白版」還是「彩色版」(model=$model, fota=$fota, rkcfa=$has_rkcfa, sat=$color_sat)" >&2
    echo "  1) 黑白版 momoBOOK (EPD108 A03)" >&2
    echo "  2) 彩色版 momoBOOK (ME0701-C-N A06 / Kaleido 3)" >&2
    printf "請選擇 [1/2]: " >&2
    local ans
    read -r ans
    case "$ans" in
      1) PANEL_TYPE="monochrome" ;;
      2) PANEL_TYPE="color" ;;
      *) die "未選擇有效的面板類型，已中止。" ;;
    esac
    export PANEL_TYPE
    log_info "使用者確認面板類型：PANEL_TYPE=$PANEL_TYPE"
  else
    die "無法明確區分黑白版或彩色版（model=$model, fota=${fota}, rkcfa=${has_rkcfa}, sat=${color_sat}），請先人工確認實機面板後設定 MOMO_PANEL_TYPE=monochrome 或 MOMO_PANEL_TYPE=color 重試。"
  fi
}

# Check firmware version gates (V02 lacks ADB in MMI; >V06 lacks public verification).
detect_firmware_guard() {
  local fota ver_num
  fota="$(adb_s shell 'getprop ro.fota.version' | tr -d '\r\n')"
  log_info "目前韌體版本：${fota:-未知}"
  if printf '%s' "$fota" | grep -qiE '_V0?2($|_)'; then
    die "偵測到 V02 韌體：V02 工程模式不開 ADB，請先透過原廠 OTA 更新至 V05 後再進行改機。"
  fi
  ver_num="$(printf '%s' "$fota" | sed -nE 's/.*_V0*([0-9]+).*/\1/p')"
  if [ -n "$ver_num" ] && [ "$ver_num" -gt 6 ]; then
    log_warn "偵測到高於 V06 的韌體 ($fota)，尚無公開實測紀錄！建議先備份並確認分區表。"
    if [ -t 0 ]; then
      printf "確定仍要繼續嗎？[y/N]: " >&2
      local yn
      read -r yn
      case "$yn" in
        y|Y|yes|YES) ;;
        *) die "已依安全護欄中止。" ;;
      esac
    else
      die "非互動模式下遇到高於 V06 之未知韌體 ($fota)，為防變磚已中止。"
    fi
  fi
}

wait_for_rk_mode() {
  local expected="$1"
  local timeout="${2:-30}"
  local elapsed=0
  while [ "$elapsed" -lt "$timeout" ]; do
    if rkdeveloptool list 2>/dev/null | grep -qi "$expected"; then
      log_info "rkdeveloptool 已偵測到 $expected 模式"
      return 0
    fi
    sleep 1
    elapsed=$((elapsed + 1))
  done
  log_err "等待 $expected 模式逾時（${timeout}s）。若裝置卡在 Loader 無回應，請長按實體電源鍵 15～20 秒強制重啟後重試。"
  return 1
}

github_release_asset_url() {
  local repo="$1"
  local tag="${2:-latest}"
  local pattern="$3"
  local exclude="${4:-}"
  local api_url
  if [ "$tag" = "latest" ]; then
    api_url="https://api.github.com/repos/${repo}/releases/latest"
  else
    api_url="https://api.github.com/repos/${repo}/releases/tags/${tag}"
  fi

  curl -fsSL "$api_url" | python3 -c '
import json, re, sys
pattern = sys.argv[1]
exclude = sys.argv[2]
data = json.load(sys.stdin)
for asset in data.get("assets", []):
    name = asset.get("name", "")
    if re.search(pattern, name) and (not exclude or not re.search(exclude, name)):
        print(asset["browser_download_url"])
        sys.exit(0)
sys.exit(1)
' "$pattern" "$exclude"
}

download_file() {
  local url="$1"
  local dest="$2"
  mkdir -p "$(dirname "$dest")"
  if [ -s "$dest" ]; then
    log_info "已存在（跳過下載）：$dest"
    return 0
  fi
  log_info "下載 $url -> $dest"
  curl -fL --retry 3 --retry-delay 2 -o "${dest}.part" "$url"
  mv "${dest}.part" "$dest"
}

verify_android_boot_magic() {
  local img="$1"
  [ -s "$img" ] || die "找不到 boot 映像檔：$img"
  local magic
  magic="$(python3 -c 'import sys; f=open(sys.argv[1],"rb"); print(f.read(8).decode("latin1"))' "$img")"
  if [ "$magic" != "ANDROID!" ]; then
    die "檔案 $img 檔頭不是 ANDROID!（實際為 '$magic'），可能未解除 32MB 0xCC 遮蔽，禁止繼續！"
  fi
}

# Parse GitHub release JSON from stdin and emit pipe-separated metadata:
#   tag_name|published_date|age_days|asset_url
parse_github_release_asset() {
  local pattern="$1"
  local exclude="${2:-}"
  local now_iso="${3:-}"
  python3 -c '
import datetime, json, re, sys

pattern = sys.argv[1]
exclude = sys.argv[2]
now_iso = sys.argv[3]

data = json.load(sys.stdin)
tag = (data.get("tag_name") or "").strip()
published_at = (data.get("published_at") or data.get("created_at") or "").strip()

age_days = -1
pub_date = ""
if published_at:
    pub_dt = datetime.datetime.fromisoformat(published_at.replace("Z", "+00:00"))
    pub_date = pub_dt.astimezone(datetime.timezone.utc).strftime("%Y-%m-%d")
    if now_iso:
        now_dt = datetime.datetime.fromisoformat(now_iso.replace("Z", "+00:00"))
    else:
        now_dt = datetime.datetime.now(datetime.timezone.utc)
    age_days = max(0, int((now_dt - pub_dt).total_seconds() // 86400))

matched_url = ""
for asset in data.get("assets", []):
    name = asset.get("name", "")
    if re.search(pattern, name) and (not exclude or not re.search(exclude, name)):
        matched_url = asset.get("browser_download_url", "")
        break

if not matched_url:
    sys.exit(1)

print(f"{tag}|{pub_date}|{age_days}|{matched_url}")
' "$pattern" "$exclude" "$now_iso"
}

# Resolve KOReader ARM64 APK release:
#   Default (auto): prefer aminztw/koreader-tw; if latest release is older than
#   KOREADER_TW_MAX_AGE_DAYS (default: 60 days / ~2 months) or unavailable,
#   automatically fall back to upstream koreader/koreader.
resolve_koreader_release() {
  local flavor="${1:-${KOREADER_FLAVOR:-auto}}"
  local max_age_days="${KOREADER_TW_MAX_AGE_DAYS:-60}"
  local tw_repo="${KOREADER_TW_REPO:-aminztw/koreader-tw}"
  local upstream_repo="${KOREADER_UPSTREAM_REPO:-koreader/koreader}"
  local now_iso="${KOREADER_NOW_ISO:-}"

  case "$max_age_days" in
    ''|*[!0-9]*) die "KOREADER_TW_MAX_AGE_DAYS 必須為非負整數（目前為 '${max_age_days}'）" ;;
  esac

  KOREADER_RESOLVED_URL=""
  KOREADER_RESOLVED_REPO=""
  KOREADER_RESOLVED_TAG=""
  KOREADER_RESOLVED_DATE=""
  KOREADER_RESOLVED_AGE_DAYS=""
  KOREADER_RESOLVED_FLAVOR=""

  local meta=""
  if [ "$flavor" = "auto" ] || [ "$flavor" = "tw" ]; then
    local tw_json=""
    if [ -n "${KOREADER_TW_JSON_FILE:-}" ]; then
      tw_json="$(cat "$KOREADER_TW_JSON_FILE" 2>/dev/null || true)"
    else
      tw_json="$(curl -fsSL "https://api.github.com/repos/${tw_repo}/releases/latest" 2>/dev/null || true)"
    fi

    if [ -n "$tw_json" ]; then
      meta="$(printf '%s' "$tw_json" | parse_github_release_asset '^koreader-android-arm64-v.*\.apk$' '' "$now_iso" 2>/dev/null || true)"
      if [ -z "$meta" ]; then
        meta="$(printf '%s' "$tw_json" | parse_github_release_asset '^koreader-android-arm64-.*\.apk$' '' "$now_iso" 2>/dev/null || true)"
      fi
    fi

    if [ -n "$meta" ]; then
      local old_ifs="$IFS"
      IFS='|'
      read -r KOREADER_RESOLVED_TAG KOREADER_RESOLVED_DATE KOREADER_RESOLVED_AGE_DAYS KOREADER_RESOLVED_URL <<EOF
$meta
EOF
      IFS="$old_ifs"

      if [ "$flavor" = "auto" ] && [ -z "$KOREADER_RESOLVED_DATE" ]; then
        log_warn "${tw_repo} 發行資訊缺少發佈日期，自動換回主線版本 ${upstream_repo}！"
        KOREADER_RESOLVED_URL=""
      elif [ "$flavor" = "auto" ] && [ "$KOREADER_RESOLVED_AGE_DAYS" -gt "$max_age_days" ]; then
        log_warn "${tw_repo} 最新版本（${KOREADER_RESOLVED_TAG}，發佈於 ${KOREADER_RESOLVED_DATE}，距今 ${KOREADER_RESOLVED_AGE_DAYS} 天）已超過 ${max_age_days} 天未更新，自動換回主線版本 ${upstream_repo}！"
        KOREADER_RESOLVED_URL=""
      else
        KOREADER_RESOLVED_REPO="$tw_repo"
        KOREADER_RESOLVED_FLAVOR="tw"
        if [ -n "$KOREADER_RESOLVED_AGE_DAYS" ] && [ "$KOREADER_RESOLVED_AGE_DAYS" -gt "$max_age_days" ]; then
          log_warn "依指定強制使用 ${tw_repo} ${KOREADER_RESOLVED_TAG}（發佈於 ${KOREADER_RESOLVED_DATE}，距今 ${KOREADER_RESOLVED_AGE_DAYS} 天，已超過 ${max_age_days} 天門檻）。"
        else
          log_info "使用 KOReader 台灣繁中版：${tw_repo} ${KOREADER_RESOLVED_TAG}（發佈於 ${KOREADER_RESOLVED_DATE}，距今 ${KOREADER_RESOLVED_AGE_DAYS} 天 <= ${max_age_days} 天）"
        fi
        return 0
      fi
    else
      if [ "$flavor" = "tw" ]; then
        die "無法取得 ${tw_repo} 的 ARM64 APK 最新發行版。"
      fi
      log_warn "無法取得 ${tw_repo} 最新發行版或找不到 ARM64 APK，自動換回主線版本 ${upstream_repo}！"
    fi
  elif [ "$flavor" != "upstream" ]; then
    die "未知的 KOREADER_FLAVOR='${flavor}'（僅支援 auto、tw、upstream）"
  fi

  local up_json=""
  if [ -n "${KOREADER_UPSTREAM_JSON_FILE:-}" ]; then
    up_json="$(cat "$KOREADER_UPSTREAM_JSON_FILE" 2>/dev/null || true)"
  else
    up_json="$(curl -fsSL "https://api.github.com/repos/${upstream_repo}/releases/latest")"
  fi

  meta="$(printf '%s' "$up_json" | parse_github_release_asset '^koreader-android-arm64-.*\.apk$' '' "$now_iso")" || die "無法取得 ${upstream_repo} 的 ARM64 APK 最新發行版。"
  local old_ifs="$IFS"
  IFS='|'
  read -r KOREADER_RESOLVED_TAG KOREADER_RESOLVED_DATE KOREADER_RESOLVED_AGE_DAYS KOREADER_RESOLVED_URL <<EOF
$meta
EOF
  IFS="$old_ifs"
  KOREADER_RESOLVED_REPO="$upstream_repo"
  KOREADER_RESOLVED_FLAVOR="upstream"
  log_info "使用 KOReader 主線版本：${upstream_repo} ${KOREADER_RESOLVED_TAG}（發佈於 ${KOREADER_RESOLVED_DATE}）"
}
