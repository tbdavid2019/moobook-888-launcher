#!/system/bin/sh
# momotune — momoBOOK 黑白／彩色通用電子紙調校腳本（免 root 為主，部分進階選項需 root）
# 電腦端推送：adb push momobook/scripts/momotune.sh /data/local/tmp/ && adb shell sh /data/local/tmp/momotune.sh help
# SPDX-License-Identifier: Apache-2.0

VERSION=0.4.0-molauncher
U=content://com.android.systemui.eink/einksettings
BACKUP=/data/local/tmp/momotune-backup.txt
STATE=/data/local/tmp/momotune-apps.txt
COLS=app_dpi:is_dpi_setting:refresh_mode:refresh_frequency:is_refresh_setting

die() { echo "錯誤：$*" >&2; exit 1; }
isnum() { case "$1" in ''|*[!0-9]*) return 1;; *) return 0;; esac; }

detect_panel() {
  if [ -n "${MOMO_PANEL_TYPE:-}" ]; then
    case "${MOMO_PANEL_TYPE}" in
      monochrome|mono) echo "monochrome" ;;
      color|kaleido3) echo "color" ;;
      *) die "無效的 MOMO_PANEL_TYPE='${MOMO_PANEL_TYPE}'（僅支援 monochrome 或 color）" ;;
    esac
    return
  fi
  if [ -f /vendor/lib64/librkcfa.so ] || [ -f /vendor/lib/librkcfa.so ]; then
    echo "color"
    return
  fi
  fota=$(getprop ro.fota.version)
  model=$(getprop ro.product.model)
  wf=$(cat /sys/devices/platform/ebc-dev/waveform_version 2>/dev/null)
  case "$fota $model $wf" in
    *A06*|*a06*|*ME0701-C*|*me0701-c*|*EC070KC1*|*ec070kc1*|*kaleido*|*color*|*Color*) echo "color"; return ;;
    *A03*|*a03*|*ED070*|*ed070*) echo "monochrome"; return ;;
  esac
  color_sat=$(getprop persist.sys.mogu.color_saturation)
  if [ -n "$color_sat" ] && [ "$color_sat" != "0" ]; then
    echo "color"
    return
  fi
  if [ -t 0 ]; then
    echo "無法自動分辨黑白版或彩色版（model=$model fota=${fota}）" >&2
    printf "請輸入 1=黑白版  2=彩色版: " >&2
    read -r ans
    case "$ans" in
      1) echo "monochrome" ;;
      2) echo "color" ;;
      *) die "未選擇有效的面板類型" ;;
    esac
  else
    die "無法自動區分黑白版或彩色版，請加上 MOMO_PANEL_TYPE=monochrome 或 MOMO_PANEL_TYPE=color"
  fi
}

eink_set() {
  key=$1; val=$2
  case "$key" in
    persist.sys.mogu.color_saturation|persist.sys.mogu.color_luminance|persist.sys.mogu.color_depth)
      isnum "$val" && [ "$val" -le 100 ] || die "$key 只接受 0–100" ;;
    sys.eink.one_full_mode_timeline)
      isnum "$val" || die "需要數字" ;;
    *) die "禁止寫入未在白名單的屬性：$key" ;;
  esac
  service call eink 5 s16 "$key" s16 "$val" >/dev/null || die "eink 服務呼叫失敗"
}

pkg_where() { echo "package_name='$1'"; }

row_exists() {
  content query --uri $U --projection package_name --where "$(pkg_where "$1")" 2>/dev/null | grep -q "package_name=$1"
}

need_row() {
  row_exists "$1" || die "設定表尚未建立 $1（請先開啟該 App 一次）"
}

backup_once() {
  [ -f $BACKUP ] && return
  {
    echo "# momotune $VERSION 備份 $(date)"
    for p in persist.sys.mogu.color_saturation persist.sys.mogu.color_luminance persist.sys.mogu.color_depth persist.sys.mogu.refresh_type persist.vendor.fullmode_cnt; do
      echo "$p=$(getprop $p)"
    done
    echo "moan_eink_mode=$(settings get global moan_eink_mode)"
    content query --uri $U --projection package_name:$COLS
  } > $BACKUP
  echo "已備份原始設定到 $BACKUP"
}

remember_app() {
  grep -q "^$1 " $STATE 2>/dev/null && return
  r=$(content query --uri $U --projection package_name:$COLS --where "$(pkg_where "$1")" | head -1)
  v=$(echo "$r" | sed -E 's/.*app_dpi=(-?[0-9]+), is_dpi_setting=([0-9]+), refresh_mode=(-?[0-9]+), refresh_frequency=(-?[0-9]+), is_refresh_setting=([0-9]+).*/\1 \2 \3 \4 \5/')
  case "$v" in *[!0-9\ -]*|'') die "讀取 $1 原始設定失敗" ;; esac
  echo "$1 $v" >> $STATE
}

reopen() {
  am force-stop "$1" 2>/dev/null
  monkey -p "$1" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
}

cmd_status() {
  PANEL=$(detect_panel)
  echo "momotune $VERSION (面板類型：$PANEL)"
  echo "型號：$(getprop ro.product.model)  韌體：$(getprop ro.fota.version)"
  echo "面板：waveform $(cat /sys/devices/platform/ebc-dev/waveform_version 2>/dev/null)  溫度 $(cat /sys/devices/platform/ebc-dev/pmic_temp 2>/dev/null)°C"
  m=$(settings get global moan_eink_mode)
  case "$m" in 2) mt="快速（DU）";; 0|1) mt="清楚（GC16）";; *) mt="原廠預設（清楚）";; esac
  echo "全域刷新：$mt  [moan_eink_mode=$m]"
  if [ "$PANEL" = "color" ]; then
    c=$(getprop persist.vendor.rkcfa.contgain)
    echo "彩色：飽和度 $(getprop persist.sys.mogu.color_saturation)  亮度 $(getprop persist.sys.mogu.color_luminance)  深度 $(getprop persist.sys.mogu.color_depth)  RKCFA對比 ${c:-64（原廠）}"
  fi
  echo "翻頁加速：$( [ -f /data/adb/service.d/momotune-fast.sh ] && echo 開 || echo 關 )"
  echo "自動調光：$( [ "$(settings get global mogu_auto_light_status)" = 1 ] && echo 開 || echo 關 )"
  echo "HyRead WebView DanglingPtr 修復：$( [ -f /data/local/tmp/webview-command-line ] && echo 開 || echo 關 )"
  echo "已調校 App："
  if [ -s $STATE ]; then
    while read -r p rest; do
      content query --uri $U --projection package_name:$COLS --where "$(pkg_where "$p")" | sed -E 's/^Row: [0-9]+ /  /'
    done < $STATE
  else
    echo "  （無）"
  fi
}

cmd_mode() {
  backup_once
  case "$1" in
    quick) settings put global moan_eink_mode 2 ;;
    clear) settings put global moan_eink_mode 0 ;;
    default) settings delete global moan_eink_mode >/dev/null ;;
    *) die "用法：mode quick|clear|default" ;;
  esac
  echo "全域刷新已設為 $1（切換 App 後生效）"
}

cmd_app() {
  pkg=$1; what=$2; val=$3
  [ -n "$pkg" ] || die "用法：app <套件名> mode|dpi|ghost <值>"
  need_row "$pkg"; backup_once; remember_app "$pkg"
  case "$what" in
    mode)
      case "$val" in
        quick) content update --uri $U --bind refresh_mode:i:2 --bind is_refresh_setting:i:1 --where "$(pkg_where "$pkg")" ;;
        clear) content update --uri $U --bind refresh_mode:i:0 --bind is_refresh_setting:i:1 --where "$(pkg_where "$pkg")" ;;
        default) content update --uri $U --bind refresh_mode:i:-1 --bind is_refresh_setting:i:0 --where "$(pkg_where "$pkg")" ;;
        *) die "mode 只接受 quick|clear|default" ;;
      esac
      echo "$pkg 刷新模式：$val" ;;
    dpi)
      if [ "$val" = default ]; then
        content update --uri $U --bind app_dpi:i:-1 --bind is_dpi_setting:i:0 --where "$(pkg_where "$pkg")"
        service call package 201 s16 "$pkg" i32 -1 >/dev/null
      else
        isnum "$val" && [ "$val" -ge 160 ] && [ "$val" -le 480 ] || die "dpi 只接受 160–480"
        content update --uri $U --bind app_dpi:i:$val --bind is_dpi_setting:i:1 --where "$(pkg_where "$pkg")"
        service call package 201 s16 "$pkg" i32 $val >/dev/null
      fi
      reopen "$pkg"
      echo "$pkg DPI：$val" ;;
    ghost)
      [ "$val" = default ] && val=-1
      [ "$val" = -1 ] || { isnum "$val" && [ "$val" -ge 1 ] && [ "$val" -le 1000 ]; } || die "ghost 只接受 1–1000 或 default"
      content update --uri $U --bind refresh_frequency:i:$val --bind is_refresh_setting:i:1 --where "$(pkg_where "$pkg")"
      echo "$pkg 全刷間隔：$val" ;;
    *) die "app 子指令只有 mode、dpi、ghost" ;;
  esac
}

cmd_color() {
  [ "$(detect_panel)" = "color" ] || die "目前為黑白機模式，不支援彩色參數設定"
  backup_once
  case "$1" in
    saturation) eink_set persist.sys.mogu.color_saturation "$2" ;;
    luminance) eink_set persist.sys.mogu.color_luminance "$2" ;;
    depth) eink_set persist.sys.mogu.color_depth "$2" ;;
    balanced)
      eink_set persist.sys.mogu.color_saturation 85
      eink_set persist.sys.mogu.color_luminance 64
      eink_set persist.sys.mogu.color_depth 68
      cmd_full ;;
    vivid)
      eink_set persist.sys.mogu.color_saturation 90
      eink_set persist.sys.mogu.color_luminance 62
      eink_set persist.sys.mogu.color_depth 75
      cmd_full ;;
    default)
      eink_set persist.sys.mogu.color_saturation 80
      eink_set persist.sys.mogu.color_luminance 60
      eink_set persist.sys.mogu.color_depth 70
      cmd_full ;;
    *) die "用法：color saturation|luminance|depth <0-100> 或 color balanced|vivid|default" ;;
  esac
  echo "彩色參數已更新"
}

cmd_contrast() {
  [ "$(detect_panel)" = "color" ] || die "RKCFA 彩色對比僅適用於彩色版機型"
  [ "$(id -u)" = 0 ] || die "contrast 需要 root"
  case "$1" in
    default) resetprop -p --delete persist.vendor.rkcfa.contgain; echo "彩色對比已還原原廠（64）" ;;
    *) { isnum "$1" && [ "$1" -ge 32 ] && [ "$1" -le 128 ]; } || die "用法：contrast <32-128>|default（盲測建議 80）"
       setprop persist.vendor.rkcfa.contgain "$1"; echo "彩色對比已設為 $1" ;;
  esac
}

cmd_light() {
  [ "$1" = auto ] || die "用法：light auto on|off"
  backup_once
  case "$2" in
    on)
      settings put global mogu_auto_light_status 1
      settings put global mogu_auto_warm_status 1
      echo "已開啟自動調光與自動色溫（重開機後生效）" ;;
    off)
      settings delete global mogu_auto_light_status >/dev/null
      settings delete global mogu_auto_warm_status >/dev/null
      echo "已關閉自動調光（重開機後生效）" ;;
    *) die "用法：light auto on|off" ;;
  esac
}

FAST=/data/adb/service.d/momotune-fast.sh
FAST_BAK=/data/local/tmp/momotune-fast-orig.txt
CPU=/sys/devices/system/cpu/cpufreq/policy0
GPU=/sys/class/devfreq/fde60000.gpu
cmd_fast() {
  [ "$(id -u)" = 0 ] || die "fast 需要 root"
  case "$1" in
    on)
      [ -f "$FAST_BAK" ] || printf '%s %s\n' "$(cat $CPU/scaling_min_freq 2>/dev/null || echo 216000)" "$(cat $GPU/min_freq 2>/dev/null || echo 100000000)" > "$FAST_BAK"
      mkdir -p /data/adb/service.d
      cat > $FAST <<'EOS'
#!/system/bin/sh
while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 5; done
sleep 15
echo 1104000 > /sys/devices/system/cpu/cpufreq/policy0/scaling_min_freq
echo 600000000 > /sys/class/devfreq/fde60000.gpu/min_freq
EOS
      chmod 755 $FAST
      echo 1104000 > $CPU/scaling_min_freq && echo 600000000 > $GPU/min_freq || die "寫入 CPU/GPU 最低頻率失敗"
      echo "已開啟翻頁加速（CPU >= 1104 MHz / GPU >= 600 MHz）" ;;
    off)
      rm -f $FAST
      orig_cpu=216000; orig_gpu=100000000
      if [ -f "$FAST_BAK" ]; then
        read -r orig_cpu orig_gpu < "$FAST_BAK"
        rm -f "$FAST_BAK"
      fi
      echo "${orig_cpu:-216000}" > $CPU/scaling_min_freq || die "還原 CPU 最低頻率失敗"
      echo "${orig_gpu:-100000000}" > $GPU/min_freq || die "還原 GPU 最低頻率失敗"
      echo "已關閉翻頁加速，恢復原本最低頻率（CPU=${orig_cpu:-216000} / GPU=${orig_gpu:-100000000}）" ;;
    *) die "用法：fast on|off" ;;
  esac
}

cmd_hyread_fix() {
  case "$1" in
    on)
      echo "_ --disable-features=PartitionAllocDanglingPtr" > /data/local/tmp/webview-command-line
      chmod 644 /data/local/tmp/webview-command-line
      am set-debug-app --persistent com.hyread.reader.v3
      echo "已套用 HyRead Cromite WebView 繪本閃退修復" ;;
    off)
      am clear-debug-app
      rm -f /data/local/tmp/webview-command-line
      echo "已移除 HyRead WebView 修復" ;;
    *) die "用法：hyread-fix on|off" ;;
  esac
}

BLOAT_PKGS="com.android.printspooler com.android.traceur com.android.dynsystem com.android.managedprovisioning com.android.providers.calendar com.android.localtransport com.android.se"
cmd_bloat() {
  case "$1" in
    disable)
      for p in $BLOAT_PKGS; do pm disable-user --user 0 "$p" 2>/dev/null || true; done
      echo "已停用 7 個無用預載服務（約省 45 MB RAM）" ;;
    restore)
      for p in $BLOAT_PKGS; do pm enable "$p" 2>/dev/null || true; done
      echo "已還原預載服務" ;;
    *) die "用法：bloat disable|restore" ;;
  esac
}

cmd_full() {
  eink_set sys.eink.one_full_mode_timeline "$(( $(date +%s) % 100000 ))"
  echo "已觸發全螢幕刷新"
}

cmd_reset() {
  PANEL=$(detect_panel)
  settings delete global moan_eink_mode >/dev/null
  settings delete global mogu_auto_light_status >/dev/null
  settings delete global mogu_auto_warm_status >/dev/null
  if [ "$PANEL" = "color" ]; then
    eink_set persist.sys.mogu.color_saturation 80
    eink_set persist.sys.mogu.color_luminance 60
    eink_set persist.sys.mogu.color_depth 70
  fi
  if [ -f $STATE ]; then
    while read -r p d ds r f rs; do
      [ -n "$p" ] || continue
      content update --uri $U --bind app_dpi:i:$d --bind is_dpi_setting:i:$ds --bind refresh_mode:i:$r --bind refresh_frequency:i:$f --bind is_refresh_setting:i:$rs --where "$(pkg_where "$p")"
      if [ "$ds" = 1 ]; then service call package 201 s16 "$p" i32 $d >/dev/null; else service call package 201 s16 "$p" i32 -1 >/dev/null; fi
    done < $STATE
    rm -f $STATE
  fi
  echo "已還原設定"
}

cmd_help() {
  cat <<EOF
momotune $VERSION — momoBOOK 黑白／彩色通用電子紙調校

  status                                   檢視目前面板、刷新、加速與 App 設定
  mode quick|clear|default                 全域刷新：快速（DU）／清楚（GC16）／原廠
  app <套件名> mode quick|clear|default     單一 App 刷新模式
  app <套件名> dpi <160-480>|default       單一 App DPI（原廠 300）
  app <套件名> ghost <1-1000>|default      單一 App 每 N 次局刷全刷一次
  full                                     立即全螢幕刷新一次
  light auto on|off                        開啟原廠隱藏的自動調光＋色溫（需重開機）
  color saturation|luminance|depth <0-100> 彩色參數（僅彩色版；支援 balanced / vivid / default）
  contrast <32-128>|default                RKCFA 彩色對比（僅彩色版，需 root，推薦 80）
  fast on|off                              翻頁加速（需 root：CPU>=1104MHz / GPU>=600MHz）
  hyread-fix on|off                        修復 HyRead 搭配 Cromite WebView 繪本閃退
  bloat disable|restore                    停用／還原 7 個無用預載服務（省約 45MB RAM）
  reset                                    還原全部設定
EOF
}

c=$1; [ $# -gt 0 ] && shift
case "$c" in
  status) cmd_status ;;
  mode) cmd_mode "$@" ;;
  app) cmd_app "$@" ;;
  color) cmd_color "$@" ;;
  contrast) cmd_contrast "$@" ;;
  light) cmd_light "$@" ;;
  fast) cmd_fast "$@" ;;
  hyread-fix) cmd_hyread_fix "$@" ;;
  bloat) cmd_bloat "$@" ;;
  full) cmd_full ;;
  reset) cmd_reset ;;
  ""|help|-h|--help) cmd_help ;;
  *) die "不認得的指令 ${c}（執行 help 查看說明）" ;;
esac
