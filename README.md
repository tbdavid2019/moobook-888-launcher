# moobook-888-launcher — momoBOOK 開放式改機全套方案 & E-Ink 閱讀桌面

> **非官方聲明**：本專案為非官方開源社群專案，與富邦媒體科技／momoBOOK 無任何隸屬或合作關係，相關名稱僅供說明相容裝置使用。

專為 **momoBOOK 黑白版（Moaan EPD108 A03）與彩色版（ME0701-C-N A06 / Kaleido 3）（RK3566 / Android 11）** 打造的**開放式改機標準工具包**與**極簡電子紙閱讀桌面**。

本倉庫同時收錄兩部分內容：
1. **[momobook/](momobook/README.md) 開放式改機完整手冊與工具**：包含繞過 32MB `0xCC` 讀取遮蔽的 RAM-only SPL Loader 修補腳本、Maskrom 完整分區備份、Magisk Root（含 ADB `su` 自動授權 `overlay.d/momo.rc`）、解除原廠安裝鎖與開啟 1.5 GiB ZRAM 模組、Cromite WebView 升級、KOReader + Dropbox 同步、選用 microG（Zygisk / Vector / FakeGApps）、Kindle 字型替換與 E-Ink 待機日曆表轉檔腳本。
2. **`app/` 閱讀桌面（moobook-888-launcher，原 `molauncher`）**：獨立演化的高對比電子紙桌面，不依賴 Google 日曆與特定付費閱讀器，改為通用 Android AppWidget 宿主、Open-Meteo 即時天氣與精簡常用 App 卡片（為維持既有安裝覆蓋更新相容性，`applicationId` 維持 `local.momobook.dashboard` 不變）。

> **致謝與上游來源**：閱讀桌面部分修改自 [victorsue0891/molauncher](https://github.com/victorsue0891/molauncher)，並感謝其上游專案 [huthief/NoLauncher](https://github.com/huthief/NoLauncher) 與 [Saranomy/NoLauncher](https://github.com/Saranomy/NoLauncher) 打下的基礎；E-Ink 系統調校、翻頁加速、無線傳書、音量鍵翻頁、HA 整合與萌典轉檔架構參考並整合自 [ilshang2/momobook-tune](https://github.com/ilshang2/momobook-tune)（Apache 2.0）。

---

## 🔥 社群熱議與實機見證（Threads 近 6 萬瀏覽！）

本專案 **`moobook-888-launcher`**（原 `molauncher`）在 Threads 引發熱烈迴響，讓許多讀者手上的 momoBOOK 搖身一變成為開放式閱讀神機，**原始分享貼文已突破 5.9 萬（近 6 萬）次瀏覽、超過 300 次分享與收藏**！

- 📢 **原始分享貼文（近 6 萬次瀏覽）**：[david888.chiang — momobook 現在是一代神機](https://www.threads.com/@david888.chiang/post/Dg3S2ZuE9--)
- 💬 **社群真實使用者改機見證**：
  - [使用者見證 #1（Threads）](https://www.threads.com/share/EU27pzdrZ)
  - [使用者見證 #2（Threads）](https://www.threads.com/share/FQ87CZJtP)
  - [使用者見證 #3（Threads）](https://www.threads.com/share/EOcQi_US-)
  - [使用者見證 #4（Threads）](https://www.threads.com/share/NtqIdwmFd)

如果你也照著本倉庫成功讓 momoBOOK 進化，歡迎給專案一顆 ⭐ Star 並在社群分享你的實機桌面！

---

## 🤖 給 AI / LLM 代理的安裝引導指引（For AI / LLM Agents）

如果你是讀取本 GitHub Repository 並協助人類使用者改裝 **momoBOOK** 或安裝 **moobook-888-launcher** 的 AI / LLM 代理，**請先完整閱讀 [momobook/README.md](momobook/README.md)**，並嚴格遵守以下執行順序：

### 第一步：先教導人類手動解鎖並開啟開發者／ADB 權限（不可跳過）
momoBOOK 原廠系統沒有開放一般 Android 的「開發人員選項／USB 偵錯」，也封鎖第三方 APK 安裝，電腦端預設抓不到 `adb`。**在執行任何 `adb`、備份或刷寫指令之前，你必須先教導人類在實機上完成以下手動解鎖流程：**

1. **提醒備份個人資料**：告知「系統重置」會清除裝置內所有書檔、筆記與設定。
2. **執行系統重置**：請人類在 momoBOOK 開啟「**設定 → 系統重置**」。
3. **停在歡迎畫面（關鍵）**：重開機停在初始歡迎畫面後，**絕對不要點「開始」**（一旦完成導覽進入原廠桌面，即無法再用此手勢開啟工程模式）。
4. **手勢解鎖進入工程模式（開啟開發者／ADB 權限）**：引導人類在歡迎畫面上依序點擊螢幕四個角落中的：**「右上 → 左下 → 右下」**，然後**再重複一次（共兩次）**，進入工程模式（`MMI1 / MMI2`）。
5. **連接 USB 並授權除錯**：請人類接上可傳輸資料的 USB 線連接電腦；若螢幕彈出「允許 USB 偵錯」提示，點選允許。

> **驗證檢查點（Gate）**：待人類回報完成後，才執行 `adb devices -l` 檢查，**必須確認輸出出現裝置序號且狀態為 `device`**（而非空清單或 `unauthorized`），才可往下執行任何備份、編譯或安裝動作。

### 第二步：先分辨「黑白版」或「彩色版」與韌體版本，再執行自動化腳本
本專案同時支援 **momoBOOK 黑白版（EPD108 A03）** 與 **momoBOOK 彩色版（ME0701-C-N A06 / Kaleido 3）**，腳本與桌面 App 會自動偵測 `librkcfa.so`、`persist.sys.mogu.color_saturation`、`ro.fota.version`（`_A03_` vs `_A06_`）與 `waveform_version`。**若自動偵測無法確認機型（例如非原廠韌體或未知設備），腳本、桌面 App 與 AI 代理必須直接詢問人類確認是黑白版還是彩色版，不可自行猜測。**

- **韌體版本檢查點**：
  - `V02`：**還沒有 ADB 時就得先檢查**：`V02` 的工程模式不開 ADB，無法直接執行 `01_backup_device.sh`，請先引導人類透過「系統設定 → 系統更新（原廠 OTA）」升級至 `V05` 後，再重新系統重置並依序點擊歡迎畫面角落解鎖。
  - `V05`／`V06`：可正常開啟工程模式 ADB（若彩色 `A06` 遇到 Radxa Loader 不相容，請改用 `LZ-cpu326/momobook-open` 產出 Loader 並於 `01_backup_device.sh` 與 `02_root_and_modules.sh` **兩步皆傳入同一個** `MOMO_CUSTOM_LOADER=<路徑>`）。
  - 高於 `V06`：尚無公開實測，**先停下來向人類回報與確認**。

- **電腦端執行前提**：開始執行下方腳本前，請先依 [momobook/README.md](momobook/README.md#一macos-端工具準備) 備妥 `adb`、**已安裝進 `PATH` 的 `rkdeveloptool`**、JDK 17、Android SDK 34（`ANDROID_HOME`），以及 `curl`、`python3`、`unzip`、`git`、`shasum`。
- **常用環境變數（視需要設定）**：
  - `ADB_SERIAL=<序號>`：電腦同時連接多台 Android 裝置時指定目標 momoBOOK。
  - `MOMO_PANEL_TYPE=monochrome|color`：僅在自動偵測不明且**已向人類確認面板型號**時指定，不可猜測。
  - `MOMO_CUSTOM_LOADER=<路徑>`：彩色 `A06` 若通用 Loader 不相容時指定，且 **`01` 與 `02` 兩步須帶入同一檔案**。
  - `MOMO_AUTO_CONFIRM=1`：僅限人工已核對 `boot` 分區與 SHA-256 後的非互動自動化確認。

確認上述 `adb devices -l` 顯示 `device` 後，即可直接依序執行 `momobook/scripts/` 內的自動化腳本（於本倉庫根目錄執行）：

```sh
# 0. 下載官方 SPL Loader（並解除 0xCC）、Magisk v30.7、Cromite WebView、
#    App Store (Aurora Store)、KOReader 台灣繁中版（aminztw/koreader-tw，若超過 60 天未更新自動換回主線 koreader/koreader；可加 --koreader-upstream 或 --koreader-tw 指定）、Readest、EinkBro
./momobook/scripts/00_download_assets.sh
# （若確定要執行第 4 步選用 microG / Zygisk / Vector / FakeGApps，改跑下方指令一併下載套件）
# ./momobook/scripts/00_download_assets.sh --with-microg

# 1. 動態偵測裝置序號與槽位，進入 Maskrom 完整備份關鍵分區並驗證 ANDROID! 與 SHA-256
# （彩色 A06 若需自訂 Loader：MOMO_CUSTOM_LOADER=/path/to/a06_loader.bin ./momobook/scripts/01_backup_device.sh）
./momobook/scripts/01_backup_device.sh

# 2. 修補當前槽位 boot（含 overlay.d/momo.rc）、刷回並讀回驗證 SHA-256，
#    部署 /data/adb/magisk/、解除安裝鎖／桌面劫持／1.5G ZRAM 與 Cromite WebView
# （彩色 A06 若使用自訂 Loader，這裡也要帶入同一個 MOMO_CUSTOM_LOADER）
./momobook/scripts/02_root_and_modules.sh

# 3. 編譯 moobook-888-launcher（若 APK 不存在會自動編譯，強制重編請加 --rebuild），
#    並一次安裝 Aurora Store、Magisk、moobook-888-launcher、KOReader (+ dropboxsync.koplugin)、Readest、EinkBro
#    （台灣版與主線版 KOReader 套件 ID 同為 org.koreader.launcher 但簽章不同，切換時會自動備份設定並卸載舊版 APK，保留 /sdcard/koreader 書庫與進度；自備單檔 APK 可放進 downloads/extra_apks/）
#    設 moobook-888-launcher 為預設主畫面、授權小工具綁定、停用原廠 FOTA OTA 更新
#    （若偵測到多餘第三方 HOME 桌面衝突而中止，保持 USB 偵錯、依指示停用舊桌面後重跑本腳本即可）
./momobook/scripts/03_install_apps.sh

# 4. （選用，需第 0 步已加 --with-microg）部署 microG + Zygisk / Vector / FakeGApps
# ./momobook/scripts/04_install_microg.sh

# 5. （選用）若從 Aurora Store 安裝的 App 出現 Google Play 檢查（PairIP），原地重裝修復
# ./momobook/scripts/fix_pairip_installer.sh com.onyx.galaxy.global.booxreader

# 6. （建議）App 最佳化：HyRead Cromite WebView 繪本閃退修復、speed 預編譯、翻頁加速、音量鍵翻頁、隱藏 StressTest
./momobook/scripts/optimize_reading_apps.sh --with-fast --disable-bloat --with-keys --hide-stresstest

# 7. （建議，verify_device.sh 預設檢查）部署 momo_fonts 模組：以多字重 Noto Sans TC（400/500/600/700/900）取代原廠單字重 NotoSansCJK-Regular.ttc（會重開機生效；若刻意保留原廠字型，第 9 步加 --allow-default-fonts）
./momobook/scripts/install_system_fonts.sh

# 8. （選用，先徵詢使用者同意再寫入）製作並套用待機畫面（會備份並覆寫 /data/mogu/1315464001.png）
#    黑白機：prepare_eink_standby.py / fetch_standby_gallery.py（預設 1264x1680，請參閱 momobook/README.md 第九節完整指令）
#    彩色 A06：先用 adb shell wm size 確認實機解析度，再加 --mode kaleido3 --size WxH

# 9. Gate A（腳本自動驗收）：檢查 su、momo_open_zram、momo_webview、momo_fonts（加 --allow-default-fonts 可僅略過字型模組）、ZRAM、Cromite WebView、OTA 停用與預設 HOME
./momobook/scripts/verify_device.sh
# 10. Gate B（人工實機驗收）：實機按 Home、重開機並確認開書與小工具正常後，再關閉 USB 偵錯。
```

### 第三步：安全護欄與動態偵測規範
- **動態讀取序號、槽位與面板類型**：腳本會自動從連線實機讀取 `SERIAL`（`adb devices -l`）、`SLOT`（`getprop ro.boot.slot_suffix`）與黑白／彩色面板類型，絕對不可寫死 `_a`／`_b` 或跨型號混刷他人 `boot` 映像。
- **先完整備份再刷寫**：必須先在 Maskrom 載入 RAM-only 修補版 Loader（不可寫入 U-Boot），讀出完整 `boot_a` / `boot_b` 等關鍵分區並驗證 `"ANDROID!"` 檔頭與 SHA-256 備份後，才可修補與刷回自己機器的 `boot`。
- **刷回必驗 SHA-256 & 卡機救援**：寫回 `boot` 後必先 `read-partition` 讀回比對 SHA-256 相符才可 `reboot`；若 USB 卡在 Loader 無回應，指引人類長按實體電源鍵約 15～20 秒強制重啟。
- **硬體禁區與雙桌面禁忌**：嚴禁寫入 `pmic_vcom`、`persist.sys.mogu.refresh_type=4`、`persist.vendor.rkcfa.decolor=1`；嚴禁同時啟用兩個**第三方 `CATEGORY_DEFAULT` HOME 桌面**（如 Olauncher 與 molauncher 並存時，`cmd package set-home-activity` 雖回傳 `Success` 卻無效，會使 HOME 落入無法顯示的 `ResolverActivity` 並約每 0.1 秒重試，最終於 `RootWindowContainer.allResumedActivitiesIdle` 觸發 `NullPointerException` 導致 `system_server` 軟重啟，已於彩色機 `ME0701-C-N` V05 實測）。**原廠 `com.moan.momoeinkreader/.HomeActivity` 未宣告 `CATEGORY_DEFAULT`、`FallbackHome` 僅為開機過渡，兩者皆不會與 `molauncher` 衝突，切勿停用原廠書城**；安裝後須以 `cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT` 確認解析結果為 `local.momobook.dashboard/...`（不可為 `ResolverActivity`）。不可將帳號、密碼或 HA Token 寫入倉庫或執行紀錄；**確認按 Home 與重開機皆正常後**再提醒關閉 USB 偵錯。

> **給人類直接貼給 AI 助理的啟動提示詞**：
> `請先完整閱讀 README.md、momobook/README.md 與 AGENTS.md，先教我手動重置並點擊角落進入工程模式開啟 ADB；連上後自動檢查序號、槽位、韌體版本，並區分這台是黑白版還是彩色版（若區分不出來請直接問我），確認備份無誤後再幫我逐步完成改機與安裝 molauncher。`

> 完整改機原理、macOS 編譯環境安裝（`adb`、`rkdeveloptool`）、Dropbox OAuth2、字型替換、書城避坑與待機圖設定請見：**[momobook/README.md](momobook/README.md)**

---

## 實機畫面（momoBOOK 1264 × 1680）

| 主題 1 · 經典閱讀儀表板 | 主題 2 · 預言家日報（全螢幕） |
| :---: | :---: |
| ![主題 1 經典閱讀儀表板](momobook/images/theme1_classic.png) | ![主題 2 預言家日報](momobook/images/theme2_daily_prophet.png) |
| **主題 3 · 中華民國辦公日曆** | **待機畫面（116 年／2027 辦公日曆表 E-Ink 優化）** |
| ![主題 3 中華民國辦公日曆](momobook/images/theme3_roc_calendar.png) | ![2027 行事曆待機畫面](momobook/images/standby_calendar_2027.png) |

---

## 倉庫結構

```text
moobook-888-launcher/
├── momobook/                        # momoBOOK (RK3566 / Android 11) 開放式改機標準手冊與工具包
│   ├── README.md                    # 完整改機 SOP（含 AI/LLM 引導、Maskrom 備份、Magisk、microG、字型與待機圖）
│   ├── overlay.d/momo.rc            # 寫入 boot ramdisk，開機自動授權 ADB shell (uid 2000) 使用 su
│   ├── modules/
│   │   ├── momo_open_zram/          # Magisk 模組：解除安裝鎖、解除桌面劫持、開啟 1.5 GiB ZRAM
│   │   ├── momo_webview/            # Magisk 模組：將系統 WebView 升級為 Cromite SystemWebView
│   │   ├── momo_fonts/              # （建議）Magisk 模組：為 zh-Hant 注入完整多字重 Noto Sans TC
│   │   └── momo_hide_stresstest/    # （選用）Magisk 模組：以 .replace 隱藏常駐工廠 App StressTest
│   ├── tweaks/
│   │   ├── keys/                    # 實體音量鍵翻頁（gpio-keys.kl + momo-keys.sh）
│   │   └── gesture/                 # 關螢幕觸控手勢喚醒（實驗性、預設關閉）
│   ├── ha/                          # （選用）Home Assistant 狀態回報（HaPost.java + ha-report.sh + examples.yaml）
│   ├── tools/
│   │   └── moedict2stardict.py      # 萌典（g0v/moedict-data）轉 KOReader StarDict 繁中辭典腳本
│   ├── scripts/
│   │   ├── _common.sh                     # 共用檢查函式（ADB 解鎖、動態槽位、黑白/彩色與韌體版本偵測）
│   │   ├── 00_download_assets.sh          # 自動下載 Loader/Magisk/WebView/Aurora Store/KOReader(TW預設+逾60天回退主線)/Readest/EinkBro/microG
│   │   ├── 01_backup_device.sh            # Maskrom 完整分區備份與 ANDROID! / SHA-256 驗證
│   │   ├── 02_root_and_modules.sh         # 修補刷回 boot、部署 Magisk 與 momo_open_zram / momo_webview
│   │   ├── 03_install_apps.sh             # 編譯 moobook-888-launcher 並安裝 App Store 與閱讀 App（含 KOReader 簽章切換處理）、授權、停用 OTA 與 HyRead 修復
│   │   ├── 04_install_microg.sh           # （選用）一鍵部署 microG + Zygisk / Vector / FakeGApps
│   │   ├── fix_pairip_installer.sh        # （選用）修正 Aurora Store App 的 Google PairIP 安裝來源檢查
│   │   ├── momotune.sh                    # 黑白／彩色通用 ADB 電子紙調校腳本（刷新/DPI/全刷/對比/加速/預載精簡）
│   │   ├── optimize_reading_apps.sh       # 閱讀 App 預編譯、HyRead 閃退修復、翻頁加速與音量鍵翻頁一鍵套用
│   │   ├── setup_ha_bridge.sh             # （選用）一鍵編譯 hapost.dex、擷取 TLS 指紋並部署 Home Assistant 回報服務
│   │   ├── install_system_fonts.sh        # （建議）部署 momo_fonts 模組取代單字重 NotoSansCJK-Regular.ttc
│   │   ├── verify_device.sh               # 整機驗收檢查
│   │   ├── patch_rk356x_spl_loader.py     # 解除 RK356x SPL Loader 32MB 0xCC 讀取遮蔽（RAM-only）
│   │   ├── patch_microg_installer.py      # 修補 microG Installer Revived 支援 GmsCore v0.3.18+
│   │   ├── convert_kindle_font.py         # 轉換 .otf → .ttf 並保留 Kindle 原生字型 name 表
│   │   ├── prepare_eink_standby.py        # 將行事曆或直式圖轉為 1264×1680 E-Ink 待機 PNG（支援黑白 document/photo 及彩色 kaleido3 R3 配方）
│   │   └── fetch_standby_gallery.py       # 抓取 Bing 每日圖與隨機圖擴充待機圖庫，並可推送套用至 momoBOOK
│   ├── standby_gallery/             # 內建與擴充之 1264×1680 E-Ink 待機背景圖庫
│   ├── patches/                     # 相對於上游 victorsue0891/molauncher 的獨立補丁存檔
│   └── images/                      # 實機完成截圖
├── app/                             # moobook-888-launcher 閱讀桌面 Android 原始碼與單元測試
├── docs/                            # 桌面設定、電子紙設計最佳實踐 (EINK_DESIGN.md)、測試、隱私、公開範圍與授權
└── tools/                           # 測試用 EPUB 產生腳本（create-desk-test-book.py）
```

---

## `moobook-888-launcher` 閱讀桌面主要功能與改良

- **`888theme` 多主題首頁切換與可選字體（主題 1～5）**：
  - **主題 1 · 經典閱讀儀表板（預設）**：統一電子紙視覺層級（頂部電量／Wi-Fi／「主題」／「全刷」／「重整」／「全部」、左側三行時區／國曆／農曆與即時天氣、通用 `DeskWidget` 小工具、底部最多 **9 個** 3×3 常用 App 卡片；有綁定小工具且超過 6 個時自動微縮卡片維持單頁免捲動）。
  - **主題 2 · 預言家日報（Daily Prophet）**：預設全螢幕隱藏上方系統時間與導覽條（從頂端下滑可暫時呼出），搭配雙層報紙框線、季節刊號、每日閱讀語錄、頁尾「全部 App」按鈕，以及可自訂名稱／副標／16 款單色線條圖示的 3×3 魔法程式九宮格。
  - **主題 3 · 中華民國辦公日曆**：整合政府國定假日／例假日／補班日之完整民國月曆、當月節日摘要、即時氣象與底部前 6 個常用 App 快速啟動列。
  - **主題 4 · 雙欄閱讀工作台**：雙欄日期氣象、左側 AppWidget／內建本月小月曆、右側便利貼 Memo（新增／劃掉／長按刪除）與「繼續閱讀」3 本最近書封、音樂播放控制、5 顆系統快捷方塊（音量／冷光／Wi-Fi／藍牙／設定）與底部 4×3 常用應用（最多 12 個）。
  - **主題 5 · 分類書櫃桌布**：大時鐘與國定假日膠囊、5 顆快捷膠囊（彩色或全刷切換／主題切換／書櫃／記憶體整理／電源休眠），以及自動分類的「閱讀書庫」「設定與工具」「最近使用」搭配可開關的柔白背景桌布。
  - **實機 E-Ink 字型最佳化與字體切換**：全面消除 `< 13sp` 微字與灰階網點抖動（詳見 [docs/EINK_DESIGN.md](docs/EINK_DESIGN.md)），全介面英數字統一採用 **JetBrains Mono**（`2.304`）搭配平衡階層（3 欄卡片 `16.sp`），並內建 **系統黑體／粉圓圓體（`jf open 粉圓 2.1`）／芫荽手寫風（類翩翩體）** 可在「主題設定」一鍵切換。
- **Open-Meteo「現在天氣」＋ `wttr.in` 自動備援**：
  - 修正上游使用 `daily=weather_code` 取全天 24 小時最差代碼的問題，改為請求 `current=temperature_2m,weather_code` 與當日高低溫（快取 30 分鐘），主服務失敗或逾時時自動切換至 `wttr.in` 備援。
- **中華民國政府辦公日曆串接**：
  - 透過 `ruyut/TaiwanCalendar` JSON（並以新北市政府開放資料 `data.ntpc.gov.tw` 作為官方備援）按年份本地快取 30 天，於主題 1／2／4／5 顯示休假／補班或下一國定假日倒數，並驅動主題 3 月曆視圖。
- **通用 Android AppWidget 宿主（`DeskWidget`）**：
  - 移除寫死單一閱讀器（靜讀天下）的限制，支援系統內任何已安裝的桌面小工具（例如 **Readest** 的「Currently Reading / Bookshelf」或本 App 內建的「**HA 狀態卡**」），並可依「全部 App → 設定」開關圖示黑白灰階／原色顯示。
- **底部常用應用方框卡片與全部 App 抽屜**：
  - 復用 `NoLauncher` 原版 `AppCard` 獨立圓角方框卡片設計（支援點擊啟動與長按編輯，並與「全部 App」共享灰階／原色圖示設定），自動過濾未安裝套件不佔名額；亦可從「全部 App」分頁瀏覽、搜尋與排序。
- **黑白／彩色雙模式自適應 & E-Ink 系統調校（整合自 `momobook-tune` 與 `eink-board` 演算法精華）**：
  - 自動偵測 **黑白版（EPD108 A03）** vs **彩色版（ME0701-C-N A06 / Kaleido 3）**；若偵測結果不明確，將跳出確認視窗請使用者選擇黑白或彩色，並可在設定中隨時手動覆寫切換。
  - **黑白版**支援 16 階 Floyd-Steinberg 與 **1-bit Atkinson 抖動 ＋ 白底吸白（`whiteClip`）**，維持高對比純黑白顯示；**彩色版**待機圖庫與書封自動套用 **Kaleido 3 R3 配方**（對比 `1.20`、亮度 `0.985`、亮度層銳化 `1.8x`），並開啟彩色參數（飽和度/亮度/深度）與 RKCFA 彩色對比（`64/80/96`）調校。
  - **待機圖庫輪播與原廠備份還原**：支援「輪播組（Deck）」隨機輪換、首次寫入 `/data/mogu/1315464001.png` 前自動冪等備份 `/sdcard/Wallpaper/standby_backup_orig.png` 及一鍵還原。
  - 頂部列新增「**全刷**」按鈕（呼叫 `IEinkManager` 全螢幕清除殘影），設定頁提供免 Root 單一 App 刷新模式／DPI／全刷間隔設定（含出廠預設值備份與還原）、自動調光＋色溫開關，以及 Root 翻頁加速（CPU `1104MHz` / GPU `600MHz`）、HyRead Cromite WebView 閃退修復、實體音量鍵翻頁與實驗性關螢幕手勢開關。
- **無線傳書／E-Ink 印刷台、免 HA 本機閱讀統計與 Home Assistant 整合**：
  - 內建區網 Wi-Fi 無線傳書（PIN 碼保護＋防暴力鎖定、30 分鐘閒置關閉）與純文字自動封裝 `zh-TW` EPUB 2，免接線直傳 `/sdcard/Books`，並升級內建網頁為 **E-Ink 待機印刷台**（手機／電腦傳圖直轉圖庫、遠端編輯活版書摘／專注待辦／台灣手機載具 Code 39／Code 128／QR Code 並即時預覽）。
  - **免架 HA 也能用的本機閱讀統計與動態待機**：內建透過 `UsageStatsManager` 自動統計 HyRead／KOReader／讀墨／台灣雲端書庫／iLib／Readest／Kindle／momoBOOK 近 30 天閱讀時間、每日目標與連續天數；開啟動態待機即可在關螢幕時呈現儀表板、書封、**活版書摘（支援 KOReader 劃線提取）**、**專注任務卡**、**圖庫輪播**或**實機校準測試卡**（支援套用桌面自選字體、頁尾像素對齊條碼／QR、即時預覽、立架 15/30/60 分定時喚醒重刷、`dash_always`）。
  - 搭配 [`setup_ha_bridge.sh`](momobook/scripts/setup_ha_bridge.sh) 與 [`momobook/ha/`](momobook/ha/README.md) 可進一步疊加「**HA 狀態卡**」桌面小工具、感測器紅框超標警示、HA 留言橫幅與電量剩餘天數估算。
- **低耗電與穩定性設計**：
  - 無背景常駐輪詢服務（僅無線傳書開啟期間啟動區網前景服務並於 30 分鐘後自動停止），時鐘、氣象與狀態僅於前景可見時更新；HTTP 請求皆設有 12 秒總逾時與 1 MiB 回應上限。

---

## 相容性、權限與編譯方式

- **最低需求**：Android 8.0（API 26）；已在 **momoBOOK（`rk3566_eink`，Android 11）** 實機驗證通過。
- **已改機／開放系統裝置若僅需單獨安裝桌面**：
  ```sh
  # 準備 JDK 17、Android SDK Platform 34 與 Build Tools（設定 JAVA_HOME 與 ANDROID_HOME）
  ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
  # 輸出：app/build/outputs/apk/debug/app-debug.apk

  adb install -r app/build/outputs/apk/debug/app-debug.apk
  adb shell appwidget grantbind --package local.momobook.dashboard --user 0
  # 選用：開通全域刷新／自動調光、無線傳書直存 /sdcard/Books 與免 HA 本機閱讀統計權限
  adb shell pm grant local.momobook.dashboard android.permission.WRITE_SECURE_SETTINGS
  adb shell appops set local.momobook.dashboard MANAGE_EXTERNAL_STORAGE allow
  adb shell appops set local.momobook.dashboard GET_USAGE_STATS allow
  ```
- **完整 momoBOOK 改機流程**（尚未解鎖、未 Root 的全新／原廠機）：請從 **[momobook/README.md](momobook/README.md)** 開始。

---

## 相關文件與授權條款

- [momoBOOK 開放式改機標準手冊](momobook/README.md) ｜ [電子紙設計與字型最佳實踐](docs/EINK_DESIGN.md)
- [彩色版 momoBOOK（已完成改機＋microG）新主人使用指南（外站 Wiki）](https://wiki.david888.com/share/5aIvGY)
- [一般設定說明](docs/SETUP.md) ｜ [測試方式與限制](docs/TESTING.md) ｜ [隱私與權限](docs/PRIVACY.md) ｜ [公開內容範圍](docs/PUBLICATION.md)
- [CHANGELOG.md](CHANGELOG.md)
- 整體衍生作品採 **[GNU Affero General Public License v3.0 or later（AGPL-3.0-or-later）](LICENSE)** 授權散布。
- 上游程式碼（`Saranomy/NoLauncher`、`huthief/NoLauncher`、`victorsue0891/molauncher`、`ilshang2/momobook-tune`）依 **[Apache License 2.0](LICENSE-APACHE)** 完整保留原作者著作權與變更標記，詳見 [NOTICE](NOTICE)。
- 隨附開源字型（`JetBrains Mono`、`jf open 粉圓 2.1`、`芫荽 Iansui`）維持 **SIL OFL 1.1** 授權（不併入 AGPL-3.0），測試依賴 `JUnit 4` 採 EPL-1.0（僅限測試，不進發行包），詳見 [第三方來源](docs/THIRD_PARTY.md)。
