#!/system/bin/sh
# momoBOOK -> Home Assistant 狀態回報與動態待機同步（需 root，置於 /data/adb/momobook-ha/）
# 與 molauncher (local.momobook.dashboard) 整合：共享 Open-Meteo 天氣、ROC 假日快取、HA 狀態卡小工具與待機渲染器。
D=/data/adb/momobook-ha
PKG=local.momobook.dashboard
INTERVAL=${INTERVAL:-300}

while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 5; done
sleep ${STARTDELAY:-30}

post() { CLASSPATH=$D/hapost.dex app_process /system/bin HaPost $D "$1" "$2" >/dev/null 2>&1; }

weather() {
  X=/data/data/$PKG/shared_prefs/weather.xml
  [ -f "$X" ] || return
  cj=$(grep 'name="city"' "$X" | sed 's/&quot;/"/g')
  name=$(echo "$cj" | grep -o '"name":"[^"]*"' | cut -d'"' -f4)
  lat=$(echo "$cj" | grep -o '"latitude":[0-9.]*' | cut -d: -f2)
  fc=$(grep "forecast:$lat," "$X" | sed 's/&quot;/"/g')
  num() { echo "$fc" | grep -o "\"$1\":[-0-9.]*" | head -1 | cut -d: -f2; }
  tmp=$(num temp); lo=$(num low); hi=$(num high); code=$(num code)
  [ -n "$tmp" ] || return
  case "$code" in
    0) w=晴 ;; 1) w=大致晴朗 ;; 2) w=多雲 ;; 3) w=陰 ;; 45|48) w=霧 ;;
    51|53|55|56|57) w=毛毛雨 ;; 61|63|65|66|67) w=雨 ;; 80|81|82) w=陣雨 ;;
    71|73|75|77|85|86) w=雪 ;; 95|96|99) w=雷雨 ;; *) w="" ;;
  esac
  printf '%s %.0f°C %s · %.0f–%.0f°' "$name" "$tmp" "$w" "$lo" "$hi"
}

holiday() {
  X=/data/data/$PKG/shared_prefs/roc_calendar.xml
  [ -f "$X" ] || return
  today=$(date +%Y-%m-%d)
  sed 's/&quot;/"/g' "$X" | grep -o '{"d":"[0-9-]*","h":true,"s":"[^"][^"]*"' | sed 's/{"d":"\([0-9-]*\)","h":true,"s":"\([^"]*\)"/\1 \2/' |
    awk -v t="$today" '$1 >= t {print; exit}' | while read -r d n; do
      days=$(( ($(date -d "$d" +%s) - $(date -d "$today" +%s)) / 86400 ))
      if [ "$days" -eq 0 ]; then echo "今天是$n"; else echo "距$n還有 $days 天"; fi
    done
}

cover() {
  F=/data/data/$PKG/files
  [ -d "$F" ] || return 0
  own=$(stat -c %u:%g "$F")
  pf=/data/data/com.hyread.reader.v3/shared_prefs/HIBERNATE_PIC.xml
  f=$(sed -n 's:.*<string name="LastReadCover">\(.*\)</string>.*:\1:p' "$pf" 2>/dev/null)
  if [ -n "$f" ] && [ -s "$f" ] && ! cmp -s "$f" "$F/cover.jpg"; then
    cp "$f" "$F/cover.tmp" && mv "$F/cover.tmp" "$F/cover.jpg"
    chown "$own" "$F/cover.jpg"; chmod 600 "$F/cover.jpg"
  fi
  [ -f "$F/cover.jpg" ] && [ -f "$pf" ] && touch -r "$pf" "$F/cover.jpg"

  db=/data/data/com.moan.momoeinkreader/databases/mybook-room.db
  if [ -f "$db" ]; then
    for x in "" -wal; do
      if [ -f "$db$x" ] && ! cmp -s "$db$x" "$F/momo.db$x"; then
        cp "$db$x" "$F/momo.db$x"
        chown "$own" "$F/momo.db$x"; chmod 600 "$F/momo.db$x"
      fi
    done
  fi
  p=$(cat "$F/momo_cover_path" 2>/dev/null)
  case "$p" in
    /*) [ -s "$p" ] && ! cmp -s "$p" "$F/cover_momo.jpg" && cp "$p" "$F/cover_momo.jpg" ;;
    http*) [ "$(cat "$F/cover_momo.src" 2>/dev/null)" = "$p" ] && [ -s "$F/cover_momo.jpg" ] || {
      /data/adb/magisk/busybox wget -q -T 20 -O "$F/cover_momo.tmp" "$p" && mv "$F/cover_momo.tmp" "$F/cover_momo.jpg" && echo "$p" > "$F/cover_momo.src"
    } ;;
  esac
  [ -f "$F/cover_momo.jpg" ] && { chown "$own" "$F/cover_momo.jpg"; chmod 600 "$F/cover_momo.jpg"; }
  return 0
}

standby() {
  src=/data/data/$PKG/files/standby_dash.png
  [ -s "$src" ] || return
  mkdir -p /data/mogu
  cp "$src" /data/mogu/dash.tmp && mv /data/mogu/dash.tmp /data/mogu/dash.png
  chown system:system /data/mogu/dash.png; chmod 644 /data/mogu/dash.png
  [ "$(getprop persist.sys.mogu.wallpaper)" = /data/mogu/dash.png ] || setprop persist.sys.mogu.wallpaper /data/mogu/dash.png
}

num_or() {
  case "$1" in
    ''|*[!0-9-]*) echo "$2" ;;
    *) echo "$1" ;;
  esac
}

drain() {
  est=""; days=null
  if [ "$st" != 未充電 ]; then rm -f "$D/drain"; return; fi
  [ -f "$D/drain" ] || echo "$now $cap" > "$D/drain"
  read -r t0 c0 < "$D/drain"
  case "$t0:$c0" in ''*|*[!0-9:]*|*:) rm -f "$D/drain"; return ;; esac
  dt=$((now - t0)); dc=$((c0 - cap))
  if [ "$dt" -ge 21600 ] && [ "$dc" -ge 2 ]; then
    days=$((cap * dt / (dc * 86400)))
    est="，約可用 $days 天"
  fi
}

READAPPS=" com.hyread.reader.v3 tw.ebookservice.voler tw.edu.nlpi.reader com.readmoo.mooreader.v2 com.moan.momoeinkreader org.koreader.launcher org.koreader.launcher.fdroid com.bilingify.readest com.amazon.kindle "
track() {
  mkdir -p "$D/read"
  case "$READAPPS" in *" $1 "*) ;; *) return ;; esac
  [ "$2" = on ] || return
  e=$3; [ "$e" -gt 600 ] && e=600
  idle=$(dumpsys power 2>/dev/null | grep -m1 "mLastUserActivityTime=" | sed 's/.*(\([0-9]*\) ms ago).*/\1/')
  case "$idle" in ""|*[!0-9]*) idle=0 ;; esac
  idle=$((idle / 1000))
  if [ "$idle" -gt 300 ]; then e=$((e - (idle - 300))); [ "$e" -lt 0 ] && e=0; fi
  f="$D/read/$(date +%Y-%m-%d)"; s=$(cat "$f" 2>/dev/null || echo 0); echo $((s + e)) > "$f"
}

reading() {
  r30=""; i=29; sum7=0; sum30=0; prev7=0
  while [ "$i" -ge 0 ]; do
    d=$(date -d @$((now - i * 86400)) +%Y-%m-%d); s=$(cat "$D/read/$d" 2>/dev/null || echo 0)
    r30="$r30${r30:+,}$((s / 60))"; sum30=$((sum30 + s / 60)); [ "$i" -lt 7 ] && sum7=$((sum7 + s / 60)); [ "$i" -ge 7 ] && [ "$i" -lt 14 ] && prev7=$((prev7 + s / 60)); i=$((i - 1))
  done
  r7=""; i=6
  while [ "$i" -ge 0 ]; do
    d=$(date -d @$((now - i * 86400)) +%Y-%m-%d); s=$(cat "$D/read/$d" 2>/dev/null || echo 0)
    r7="$r7${r7:+,}$((s / 60))"; i=$((i - 1))
  done
  streak=0; i=0
  while [ "$i" -lt 366 ]; do
    d=$(date -d @$((now - i * 86400)) +%Y-%m-%d); s=$(cat "$D/read/$d" 2>/dev/null || echo 0)
    if [ "$s" -ge 300 ]; then streak=$((streak + 1)); elif [ "$i" -gt 0 ]; then break; fi
    i=$((i + 1))
  done
}

card() {
  CARD="$D/card"; [ -f "$CARD" ] || CARD=/dev/null
  title=HA; body=""; row=""; n=0; ok=0
  while IFS='|' read -r lab ent fmt warn; do
    case "$lab" in
      '#'*|'') continue ;;
      title=*) title=${lab#title=}; continue ;;
      message=*) continue ;;
    esac
    j=$(CLASSPATH=$D/hapost.dex app_process /system/bin HaPost $D "$ent" </dev/null 2>/dev/null)
    hs=$(echo "$j" | grep -o '"state":"[^"]*"' | head -1 | cut -d'"' -f4)
    unit=$(echo "$j" | grep -o '"unit_of_measurement":"[^"]*"' | head -1 | cut -d'"' -f4)
    case "$unit" in ""|%|°*) ;; *) unit=" $unit" ;; esac
    if [ -z "$hs" ] || [ "$hs" = unavailable ] || [ "$hs" = unknown ]; then
      val="—"
    else
      ok=1
      case "$fmt" in
        *=*) val=$hs; for kv in $(echo "$fmt" | tr ';' ' '); do [ "${kv%%=*}" = "$hs" ] && val=${kv#*=}; done ;;
        [0-9]) val="$(printf "%.${fmt}f" "$hs" 2>/dev/null || echo "$hs")$unit" ;;
        *) val="$hs$unit" ;;
      esac
    fi
    item="$lab $val"
    if [ -n "$warn" ] && [ -n "$hs" ]; then
      th=${warn#?}
      case "$warn" in
        \>*) awk -v a="$hs" -v b="$th" 'BEGIN{exit !(a+0>b+0)}' && item="!$item" ;;
        \<*) awk -v a="$hs" -v b="$th" 'BEGIN{exit !(a+0<b+0)}' && item="!$item" ;;
        =*) [ "$hs" = "$th" ] && item="!$item" ;;
      esac
    fi
    if [ $n -eq 0 ]; then row=$item; n=1; else row="$row　　$item"; n=0; body="$body${body:+|}$row"; row=""; fi
  done < "$CARD"
  [ -n "$row" ] && body="$body${body:+|}$row"
  [ $ok = 1 ] || title=""
  reading
  msgent=$(tr -d '\r' < "$CARD" | grep '^message=' | head -1 | cut -d= -f2); [ -n "$msgent" ] || msgent=input_text.momobook_message
  mj=$(CLASSPATH=$D/hapost.dex app_process /system/bin HaPost $D "$msgent" </dev/null 2>/dev/null)
  msg=$(echo "$mj" | grep -o '"state":"[^"]*"' | head -1 | cut -d'"' -f4)
  case "$msg" in unknown|unavailable|"$msgent 404"*) msg="" ;; esac
  echo "$mj" | grep -q '"state"' || msg=""

  set -- --es r30 "$r30" --es r30_date "$(date -d "@$now" +%Y-%m-%d)" --es message "$msg" --es weather "$(weather)" --es battery "電量 $cap% $st$est" --es holiday "$(holiday)" --es r7 "$r7" --ei streak "$streak"
  [ -n "$title" ] && set -- "$@" --es title "$title" --es body "$body" --es time "$(date +%H:%M)"
  [ -f "$D/dash" ] && cover && :
  F="/data/data/$PKG/files/dash_always"
  if [ -d "/data/data/$PKG/files" ]; then
    if [ -f "$D/dash_always" ]; then
      [ -f "$F" ] || { touch "$F"; chown "$(stat -c %u:%g "/data/data/$PKG/files")" "$F"; }
    else
      rm -f "$F"
    fi
  fi
  [ -f "$D/dash" ] && set -- "$@" --ez standby true --ei cap "$cap"
  dm=$(cat "$D/dash" 2>/dev/null); case "$dm" in ""|*[!0-9]*) dm=0 ;; esac
  if [ "$dm" -gt 0 ] && [ "$st" != 未充電 ]; then
    set -- "$@" --es next "$(date -d @$((now + dm * 60)) +%H:%M)"
  else
    set -- "$@" --es next ""
  fi
  am broadcast -n "$PKG/com.saranomy.nolauncher.HaCardWidget" -a "$PKG.HA_CARD" "$@" >/dev/null 2>&1
  [ -f "$D/dash" ] && standby
}

label() {
  case "$1" in
    com.hyread.reader.v3) echo HyRead ;;
    tw.ebookservice.voler) echo 台灣雲端書庫 ;;
    tw.edu.nlpi.reader) echo iLib ;;
    com.readmoo.mooreader.v2) echo 讀墨 ;;
    com.moan.momoeinkreader) echo momoBOOK ;;
    com.bilingify.readest) echo Readest ;;
    com.amazon.kindle) echo Kindle ;;
    org.cromite.cromite) echo 瀏覽器 ;;
    info.plateaukao.einkbro) echo EinkBro ;;
    org.koreader.launcher*) echo KOReader ;;
    "$PKG"|*launcher*) echo 桌面 ;;
    "") echo 無 ;;
    *) echo "$1" ;;
  esac
}

[ -f "$D/dash" ] && am broadcast -n "$PKG/com.saranomy.nolauncher.DashAlarmReceiver" -a "$PKG.DASH_ALARM" --ei minutes "$(cat "$D/dash")" >/dev/null 2>&1
TICK="/data/data/$PKG/files/alarm_tick"
last=0; lasttick=$(cat "$TICK" 2>/dev/null)

while true; do
  now=$(date +%s); tick=$(cat "$TICK" 2>/dev/null)
  if [ $((now - last)) -lt "$INTERVAL" ] && [ "$tick" = "$lasttick" ]; then sleep 10; continue; fi
  el=$((now - last)); [ "$last" -eq 0 ] && el=0
  last=$now
  B=/sys/class/power_supply/battery
  cap=$(num_or "$(cat $B/capacity 2>/dev/null)" 0)
  st_raw=$(cat $B/status 2>/dev/null)
  case "$st_raw" in
    Charging) st=充電中 ;; Full) st=已充滿 ;; Discharging|"Not charging") st=未充電 ;; *) st=${st_raw:-未知} ;;
  esac
  drain
  temp_raw=$(num_or "$(cat $B/temp 2>/dev/null)" 0)
  volt_raw=$(num_or "$(cat $B/voltage_now 2>/dev/null)" 0)
  temp=$((temp_raw / 10))
  mv=$((volt_raw / 1000))
  if dumpsys power 2>/dev/null | grep -q "mWakefulness=Awake"; then scr=on; else scr=off; fi
  pkg=$(dumpsys activity activities 2>/dev/null | grep -m1 mResumedActivity | sed 's/.* u0 \([^/]*\)\/.*/\1/')
  app=$(label "$pkg")
  track "$pkg" "$scr" "$el"
  today_min=$(( $(cat "$D/read/$(date +%Y-%m-%d)" 2>/dev/null || echo 0) / 60 ))
  rssi=$(awk '/wlan0/ {gsub("\\.","",$4); print $4}' /proc/net/wireless)

  post sensor.momobook_battery "{\"state\":\"$cap\",\"attributes\":{\"friendly_name\":\"momoBOOK 電量\",\"unit_of_measurement\":\"%\",\"device_class\":\"battery\",\"state_class\":\"measurement\",\"charging\":\"$st\",\"temperature_c\":$temp,\"voltage_mv\":$mv,\"days_left\":$days}}"
  post binary_sensor.momobook_screen "{\"state\":\"$scr\",\"attributes\":{\"friendly_name\":\"momoBOOK 螢幕\",\"icon\":\"mdi:book-open-page-variant\"}}"
  post sensor.momobook_app "{\"state\":\"$app\",\"attributes\":{\"friendly_name\":\"momoBOOK 目前 App\",\"package\":\"$pkg\",\"icon\":\"mdi:book-open-variant\"}}"
  reading
  post sensor.momobook_reading_today "{\"state\":\"$today_min\",\"attributes\":{\"friendly_name\":\"momoBOOK 今日閱讀\",\"unit_of_measurement\":\"min\",\"state_class\":\"total_increasing\",\"icon\":\"mdi:book-clock\",\"week_min\":$sum7,\"month_min\":$sum30,\"streak_days\":$streak,\"prev_week_min\":$prev7}}"
  [ -n "$rssi" ] && post sensor.momobook_wifi "{\"state\":\"$rssi\",\"attributes\":{\"friendly_name\":\"momoBOOK Wi-Fi 訊號\",\"unit_of_measurement\":\"dBm\",\"device_class\":\"signal_strength\",\"state_class\":\"measurement\"}}"
  card
  case "$body" in *'!'*) al=1 ;; *) al=0 ;; esac
  if [ "$al" != "${lastal:-0}" ] && [ "$scr" = off ] && [ -f "$D/dash" ]; then
    input keyevent KEYCODE_WAKEUP; sleep 2; input keyevent KEYCODE_SLEEP
  fi
  lastal=$al
  if [ "$tick" != "$lasttick" ]; then
    lasttick=$tick
    if [ "$scr" = off ] && [ -f "$D/dash" ] && { [ "$st" != 未充電 ] || [ -f "$D/dash_always" ]; }; then
      input keyevent KEYCODE_WAKEUP; sleep 2; input keyevent KEYCODE_SLEEP
    fi
  fi
done
