# momoBOOK × Home Assistant 整合與家裡書庫指南（選用，需 Root）

透過極輕量的 `HaPost.java`（編譯成 `hapost.dex` 由 `app_process` 執行）每 5 分鐘將電量（含拔電後預估剩餘天數 `days_left`）、螢幕狀態、前景 App、Wi-Fi 訊號與閱讀時間回報至 Home Assistant，並將 HA 狀態卡、警示門檻與留言同步到 `moobook-888-launcher`（`local.momobook.dashboard`）的 **「HA 狀態卡」小工具** 與 **動態待機儀表板／書封**。

> **免 HA 也可使用動態待機與閱讀統計**：若你沒有架設 Home Assistant，直接在 `moobook-888-launcher` 的「系統工具 → 無線傳書 · 閱讀統計 · HA 動態待機」授權「本機閱讀統計（`GET_USAGE_STATS`）」並開啟動態待機，即可直接顯示日期、農曆、國定假日倒數、即時天氣、今日閱讀與近 7 天長條圖，或切換為 HyRead／momoBOOK 正在閱讀的書封！

---

## 一、安全與架構設計
- **零常駐 App 負擔**：`HaPost.java` 編譯成 `hapost.dex`，由 `app_process` 呼叫 Android 原生 TLS 1.3 Stack，無需在閱讀器安裝額外 HA App。
- **憑證指紋釘選**：只信任 `/data/adb/momobook-ha/pin` 指定的葉憑證 DER SHA-256 指紋（自簽憑證同樣安全；指紋不符立即中斷，絕不送出權杖）。
- **權杖僅存裝置端**：`url`、`token`、`pin`、`card` 只存在閱讀器 `/data/adb/momobook-ha/`（`chmod 700` 目錄、`600` 檔案），絕不進入 Git 倉庫。
- **黑白／彩色自適應**：`moobook-888-launcher` 會依偵測（或手動指定）的面板類型自動切換：黑白版採高對比純黑標記與 16 階灰階書封；彩色 Kaleido 3 版採紅條／紅框警示與 R3 增強書封。

---

## 二、快速部署（一鍵腳本）

在倉庫根目錄執行（會自動編譯 `hapost.dex`、擷取 HA 憑證 SHA-256、隱藏輸入權杖、推送至閱讀器並驗證連線）：

```sh
./momobook/scripts/setup_ha_bridge.sh
# 若已寫好狀態卡設定檔並要直接開啟立架 30 分鐘模式：
# ./momobook/scripts/setup_ha_bridge.sh --card /path/to/card --dash 30
```

### 手動部署步驟（備援）

```sh
# 1. 編譯 hapost.dex（需 JDK 8+ 與 Android SDK build-tools d8）
mkdir -p /tmp/hapost_build
javac --release 8 -encoding UTF-8 -d /tmp/hapost_build momobook/ha/HaPost.java
"$ANDROID_HOME/build-tools/34.0.0/d8" --min-api 24 --output /tmp/hapost_build /tmp/hapost_build/*.class
mv /tmp/hapost_build/classes.dex /tmp/hapost_build/hapost.dex

# 2. 取得 HA 憑證 DER SHA-256 指紋並建立設定檔（勿上傳倉庫）
python3 -c "import ssl,hashlib,socket;c=ssl.create_default_context();c.check_hostname=False;c.verify_mode=ssl.CERT_NONE;print(hashlib.sha256(c.wrap_socket(socket.create_connection(('<HA_HOST>',8123))).getpeercert(True)).hexdigest())" > /tmp/hapost_build/pin
echo "https://<HA_HOST>:8123" > /tmp/hapost_build/url
echo "<YOUR_LONG_LIVED_TOKEN>" > /tmp/hapost_build/token

# 3. 推送到閱讀器並設定開機自動執行
for f in url token pin hapost.dex; do adb push "/tmp/hapost_build/$f" /data/local/tmp/; done
adb push momobook/ha/ha-report.sh /data/local/tmp/
adb shell /debug_ramdisk/su -c 'D=/data/adb/momobook-ha; mkdir -p $D; mv /data/local/tmp/url /data/local/tmp/token /data/local/tmp/pin /data/local/tmp/hapost.dex /data/local/tmp/ha-report.sh $D/; chmod 700 $D; chmod 600 $D/url $D/token $D/pin; chmod 755 $D/ha-report.sh'
adb shell /debug_ramdisk/su -c 'printf "%s\n" "#!/system/bin/sh" "nohup sh /data/adb/momobook-ha/ha-report.sh >/dev/null 2>&1 &" > /data/adb/service.d/momobook-ha.sh && chmod 755 /data/adb/service.d/momobook-ha.sh && sh /data/adb/service.d/momobook-ha.sh'
rm -rf /tmp/hapost_build
```

測試連線與移除：

```sh
# 測試連線（成功應回傳 sensor.momobook_test 200 或 201）
adb shell /debug_ramdisk/su -c 'CLASSPATH=/data/adb/momobook-ha/hapost.dex app_process /system/bin HaPost /data/adb/momobook-ha sensor.momobook_test "{\"state\":\"ok\"}"'

# 完整移除
adb shell /debug_ramdisk/su -c 'rm -rf /data/adb/momobook-ha /data/adb/service.d/momobook-ha.sh; pkill -f "/data/adb/momobook-ha/[h]a-report.sh"'
```

---

## 三、設定 HA 狀態卡（`/data/adb/momobook-ha/card`）、警示與留言

在閱讀器上建立 `/data/adb/momobook-ha/card`（`chmod 600`，**請保持 LF 換行**），每兩項自動排成左右兩欄，會同步顯示於主題 1 的「HA 狀態卡」小工具與待機儀表板：

```text
title=溫室
message=input_text.momobook_message
溫度|sensor.greenhouse_temperature|1|>32
濕度|sensor.greenhouse_humidity|0|>90
CO₂|sensor.greenhouse_co2|0|>2500
THI|sensor.greenhouse_thi|1
日齡|sensor.greenhouse_age|0
風扇|input_boolean.greenhouse_fan|on=運轉;off=停止
VPN|binary_sensor.wireguard_status|on=連線;off=斷線|=off
```

- **格式說明**：`標籤|entity_id|顯示格式|警示條件`（第 3、4 欄可省略）
  - **顯示格式**：數字（如 `0`、`1`）代表小數位數並自動帶入 HA 單位；`on=運轉;off=停止` 代表狀態文字對照。
  - **警示條件**：支援 `>數字`、`<數字`、`=狀態`（比對 HA 原始 `state`）。條件成立時：
    - 狀態卡與待機圖該項數值會以**紅色粗體＋底線**標示（黑白機改以 `⚠`＋黑粗體底線）。
    - 待機圖整圈會加上**紅色警示邊框＋最底端紅底白字橫幅**列出超標項目。
    - 警示出現或解除時，**即使未插電也會立即喚醒重刷待機畫面**。
- **HA 留言**：預設讀取 `input_text.momobook_message`（可用 `message=` 覆寫）；非空時會在狀態卡標題旁與待機圖頂部顯示紅色橫幅，清空即自動隱藏。
- **未插電也定時重畫**：立架模式預設僅在充電時定時喚醒重刷以省電；若要電池模式也依排程重畫，可在 App 內開啟「未插電也依立架排程重畫」，或建立 `/data/adb/momobook-ha/dash_always`。
- **HA 自動化與儀表板範例**：見同目錄 [`examples.yaml`](examples.yaml)（含留言實體、低電量推播、晚間未達標閱讀提醒、每週閱讀報告與 HA Entities 儀表板卡片）。

---

## 四、家裡書庫（Calibre-Web ＋ KOReader OPDS）

Home Assistant 內建的「本機媒體（Local Media）」只辨識圖片與影音，不支援列出或下載電子書（`/media/local/...` 會回傳 404）。建議在 HA 改裝官方社群附加元件 **Calibre-Web**（`hassio-addons/app-calibre-web`）搭配 KOReader 的 OPDS 下載：

1. 在 HA 附加元件商店安裝並啟動 **Calibre-Web**（首次啟動會在 `/media/books` 建立空書庫）。
2. 在附加元件的「網路」設定把 **`8083/tcp`** 對應出來（KOReader 需直接連線，無法走 HA Ingress）。
3. 瀏覽器開啟 `http://<HA_IP>:8083`，**登入後務必立即更改預設密碼**（預設 `admin` / `admin123`），並用上方「+」上傳 EPUB／PDF（直接把書檔丟進資料夾不會出現在書庫索引）。
4. 在 momoBOOK 開啟 **KOReader** → 檔案瀏覽器上方選單 → 搜尋圖示 → **OPDS 書目** → 新增：`http://<HA_IP>:8083/opds`，輸入 Calibre-Web 帳號密碼即可隨時無線下載家裡的藏書。
