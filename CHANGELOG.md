# Changelog

All notable changes to `tbdavid2019/moobook-888-launcher` (formerly `tbdavid2019/molauncher`) will be documented in this file.
本文件以日期記錄專案的重要變更事件（不使用版號）。

## 2026-12-31

### Added & Improved
- **KOReader 預設採用台灣繁中版（`aminztw/koreader-tw`）並加入逾兩個月未更新自動回退主線保護（`_common.sh`、`00_download_assets.sh`、`03_install_apps.sh`、`README.md`、`momobook/README.md`）**：
  - [`_common.sh`](momobook/scripts/_common.sh) 新增 `parse_github_release_asset` 與 `resolve_koreader_release`：預設優先使用 [`aminztw/koreader-tw`](https://github.com/aminztw/koreader-tw)（內建繁中直排標點置中、離線注音、教育部離線辭典、繁中字型管理與開卷文獻庫），並檢查最新正式版發佈日期；若超過 `KOREADER_TW_MAX_AGE_DAYS`（預設 `60` 天，即兩個月）未發佈更新或無法取得 ARM64 APK，自動切換回主線 [`koreader/koreader`](https://github.com/koreader/koreader)，避免分支長期停更。
  - [`00_download_assets.sh`](momobook/scripts/00_download_assets.sh) 新增 `--koreader-tw` / `--koreader-upstream`（與 `KOREADER_FLAVOR`）指定參數，並於下載新 KOReader APK 後自動清理 `downloads/apks/` 內其他舊版或不同分支之 `koreader-android-*.apk`，防止多 APK 互撞。
  - [`03_install_apps.sh`](momobook/scripts/03_install_apps.sh) 偵測到 `koreader-android-*.apk` 因台灣版與主線版簽章不同（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`）或版號降級（`INSTALL_FAILED_VERSION_DOWNGRADE`）無法覆蓋安裝時，自動將 `/sdcard/koreader/settings.reader.lua` 與 `settings/` 備份至 `/sdcard/koreader_backup_before_switch/`、卸載舊版 `org.koreader.launcher` 後重新安裝（保留 `/sdcard/koreader/` 書庫與閱讀進度）。

## 2026-12-30

### Added & Improved
- **彩色版（Kaleido 3）無背光平衡預設組與即時微調介面（`EinkController.kt`、`EinkTuningDialogs.kt`、`DashboardActivity.kt`、`momotune.sh`、`EinkTuningAndEpubTest.kt`）**：
  - `EinkController` 新增 `ColorTuningPreset` 與 **「無背光平衡 (85/64/68)」** 預設組（飽和度 `85`／亮度 `64`／深度 `68`，並保留「原廠 `80/60/70`」與「漫畫增豔 `90/62/75`」），套用後自動觸發全螢幕刷新（`fullRefresh()`）。
  - `EinkTuningDialogs` 彩色專區新增可展開的 **`-5 / -1 / +1 / +5` 三參數微調面板**（飽和度／亮度／深度）與即時建議值提示，以及「立即全刷檢視效果」按鈕與系統快捷列「對比度（`9–11`）」微調說明。
  - 主題 5 彩色顯示切換（`DashboardActivity.toggleBookshelfDisplayMode`）與 [`momotune.sh`](momobook/scripts/momotune.sh) `color balanced|vivid|default` 同步支援輪替與觸發全刷，並於 `EinkTuningAndEpubTest` 補齊單元測試。

## 2026-12-29

### Added & Improved
- **「主題 → 字體外觀」新增自訂本地字型（`/sdcard/Fonts/`）支援（`HomeTheme.kt`、`Theme.kt`、`Theme888Dialogs.kt`、`DashboardActivity.kt`、`NoLauncher.kt`、`ReadingStandbyRenderer.kt`、`HomeTheme888Test.kt`）**：
  - `AppFontChoice` 新增 `CUSTOM`（「自訂字型＋JetBrains Mono」），並新增 `LocalCustomFontCatalog` 掃描裝置 `/sdcard/Fonts/`、`/sdcard/fonts/` 與 `/sdcard/koreader/fonts/` 內之 `.ttf`／`.otf` 字型檔（自動去重並依名稱排序），讓使用者可於不將非 OFL 字型打包進 APK 的前提下，直接在桌面主題、全部 App 與動態待機卡即時套用本地字型（例如 `777jf金萱那提2.0半糖-twp.otf`）。
  - `resolveAppFontFamily` 與 `resolveNativeAppTypeface` 改以 `(AppFontChoice, customFontPath)` 為快取鍵值並沿用 `EINK_DESIGN.md` 無合成粗體規範；「字體外觀」分頁改為 2×2 網格並提供一鍵授權「所有檔案存取」與本地字型清單點選。

## 2026-12-26

### Added & Improved
- **新增「主題 6 · 極簡作者書架」（`LocalBookshelfScanner.kt`、`MinimalistBookshelfHome.kt`、`HomeTheme.kt`、`DashboardActivity.kt`、`AndroidManifest.xml`、`book_file_paths.xml`）**：
  - 掃描 `/sdcard/Books`、`/sdcard/Download` 與 App 專屬書庫中的 `.epub`/`.pdf`/`.txt`/`.cbz`/`.mobi`/`.azw3`（先蒐集候選並依最近閱讀／修改時間排序再取上限，避免超過 350 冊時漏掃新書），支援 `[類別]-書名-作者` 檔名規則與 EPUB OPF `<dc:title>`／`<dc:creator>` 中繼資料解析（改用 SHA-256 鍵值快取並限制 XML 讀取大小，避免 `hashCode()` 碰撞與記憶體過載）。
  - 提供大字體極簡 E-Ink 書架版面（遵從 `docs/EINK_DESIGN.md` 純黑無閃爍規範）、頂部「一鍵繼續閱讀」大卡、Android 11+ 所有檔案存取授權提示、依作者分組／全部清單切換、離線注音首碼快篩列（`ㄅㄆㄇ...`）、即時搜尋（收合自動清除）、預設閱讀器選擇，以及透過精簡白名單 `FileProvider` 安全以 KOReader／Readest／momoBOOK 開啟本地書籍。
- **新增免 Root SystemUI 休眠封面對應與 KOReader 外掛（`RootTweaks.kt`、`momobook/koreader/molauncher_standby.koplugin/`）**：
  - `RootTweaks.publishViaSystemUiBroadcast` 支援於無 Root 時將待機圖寫入 `/storage/emulated/0/openbookcover/` 並發送 `com.moan.set_cover_wallpaper` 廣播給 `com.android.systemui`，作為 `publishStandbyFile` 之備援路徑。
  - 新增純淨實作的選配 KOReader 外掛 `momobook/koreader/molauncher_standby.koplugin/`（`_meta.lua`、`main.lua`），於開書與休眠時自動將目前書籍封面（無封面則自動排版 `[類別] + 書名 + 作者 + 閱讀中` 標題頁）同步為 momoBOOK 休眠畫面（修正 `ffi.NULL` 檢查、`PushLocalFrame`/`PopLocalFrame` JNI 參照管理與 `BlitBuffer` 釋放）。
- **EPUB 內嵌字型清理與「RSS 晨報一鍵打包 EPUB」（`EpubFontStripper.kt`、`MorningRssEpubBuilder.kt`、`WirelessTransferService.kt`）**：
  - `EpubFontStripper` 可於無線傳書上傳 `.epub` 時清除寫死的 `font-family` 與 `@font-face`（預設勾選，保留原本 XHTML 結構與 `mimetype` STORED），安全解析含 HTML 實體引號（`&quot;`）之行內樣式並略過 CSS 自訂變數與非 UTF-8 編碼檔案，同時檢查累計解壓上限與重複項目防 Zip Bomb／OOM。
  - `MorningRssEpubBuilder` 與區網 `/rss` 端點支援一鍵抓取台灣新聞／科學等預設 RSS 或自訂 `https://` RSS/Atom 來源打包為 `[晨報]-標題-日期.epub` 存入書庫（採用公網 IP 釘選與停用自動重導向防 SSRF），主題 6 亦可直接一鍵原子寫入抓取更新。
- **Podcast／電台「聆聽中」待機卡與接 USB 開機防搶焦點補丁（`ReadingStandbyRenderer.kt`、`EinkTuningDialogs.kt`、`DashAlarmReceiver.kt`）**：
  - `ReadingStandbyRenderer` 新增 `audio`（聆聽中）待機卡片樣式，支援顯示目前設定之頻道／單集名稱與本機音訊播放狀態；`EinkTuningDialogs` 同步收整待機樣式為 3+2 排按鈕。
  - `DashAlarmReceiver` 於 `BOOT_COMPLETED` 確認本程式為單一預設 HOME、已具備可執行 `su` 且主畫面目前未取得前景視窗焦點（`DashboardActivity.isForegroundWindowFocused`）時透過 `su` 導回桌面，避免接 USB 開機時被原廠 USB 選單遮蔽。
- **補齊單元測試與修正審查項目（`Theme6AndEpubRssTest.kt`、`HomeTheme888Test.kt`）**：涵蓋 EPUB 字型 CSS 清理（含實體引號／自訂變數／非 UTF-8 防護）、RSS XML 解析與 SSRF 阻擋、`[類別]-書名-作者` 與 OPF 中繼資料／SHA-256／注音首碼篩選及主題 6 註冊測試，並串行化 `DashboardActivity` 背景書庫掃描避免重複讀取與競態覆寫。

### Docs
- **新增彩色版 momoBOOK 改機完成後新主人使用指南連結（`README.md`）**：於「相關文件與授權條款」補上已完成改機＋microG 之彩色版新主人上手指南（David888 Wiki 公開分享頁），說明 Aurora Store 下載書城、6 種主題／彩色圖示與調校、無線傳書及避坑守則。

## 2026-12-25

### Added & Improved
- **整合 `thomson1973/eink-board` 活版與 E-Ink 圖像實戰精華（`EinkImageProcessor.kt`、`EinkBarcodeEngine.kt`、`StandbyGallery.kt`、`ReadingStandbyRenderer.kt`、`WirelessTransferService.kt`、`EinkTuningDialogs.kt`、`RootTweaks.kt`、`DashAlarmReceiver.kt`、`prepare_eink_standby.py`）**：
  - **1-bit Atkinson 抖動與白底吸白融合（`whiteClip`）**：於 `EinkImageProcessor`（與 Python `prepare_eink_standby.py --mode atkinson`）新增 `atkinsonDitherPixels`（6/8 誤差擴散）與 `grayscale16DitherPixels`（16 階 Floyd-Steinberg），黑白面板 `StandbyGallery` 可切換 `16 階灰階` / `Atkinson 1-bit` 與「白底吸白」融合插畫（彩色 Kaleido 3 面板持續保留 R3 亮度層配方）。
  - **零依賴像素對齊條碼引擎（`EinkBarcodeEngine`）**：純 Kotlin 實作台灣財政部手機載具條碼（Code 39 無檢查碼，`/` 開頭 8 碼）、Code 128 與 ISO/IEC 18004 QR Code，嚴格鎖定整數實體像素避免 E-Ink 反鋸齒模糊，支援顯示於待機頁尾與校準卡。
  - **活版書摘／專注任務／圖庫輪播／實機校準卡與 KOReader 劃線讀取**：擴充 `ReadingStandbyRenderer` 支援 `excerpt`（活版四角／切角／雙細框、黃金比例重心，並可透過 `KoreaderHighlightParser` 自動抓取最新 KOReader `.sdr/metadata.*.lua` 劃線）、`focus`（專注任務與 Memo 清單）、`deck`（輪播圖庫）與 `calibration`（字級／反白滲墨／16 灰階／Atkinson／線寬／條碼測試卡），並依裝置實際面板解析度動態縮放。
  - **圖庫輪播組（Deck）與首次原圖冪等備份還原**：`StandbyGallery` 新增輪播組勾選、`輪播下一張`、首次覆寫 `/data/mogu/1315464001.png` 前自動備份 `/sdcard/Wallpaper/standby_backup_orig.png` 及一鍵「還原原廠」。
  - **區網無線網頁升級為「E-Ink 待機印刷台」**：`WirelessTransferService` 維持 4 碼 PIN 驗證與傳書／轉 EPUB，新增 `/standby-upload`（手機／電腦傳圖直轉 E-Ink 圖庫）、`/standby-card`（遠端編輯書摘／專注待辦／手機載具條碼）與 `/standby-preview.png` 即時預覽。
- **新增主題 4《雙欄閱讀工作台》與主題 5《分類書櫃桌布》（`HomeTheme.kt`、`LauncherWorkspaceModels.kt`、`WorkstationHome.kt`、`BookshelfWallpaperHome.kt`、`DashboardActivity.kt`、`Theme888Dialogs.kt`）**：
  - **主題 4 · 雙欄閱讀工作台（`ID_WORKSTATION`）**：頂部雙欄日期氣象、左側 AppWidget／備援本月小月曆、右側便利貼 Memo（`+新增`／完成劃線／長按刪除）與「繼續閱讀」3 本最近書封、音樂媒體鍵控（`上一首 / 播放 / 下一首`）、5 顆系統快捷方塊（音量／冷光／Wi-Fi／藍牙／設定）與底部 4×3 常用應用（最多 12 個，獨立儲存不影響主題 1）。
  - **主題 5 · 分類書櫃桌布（`ID_BOOKSHELF`）**：大時鐘搭配國定假日膠囊與右側電量氣象、5 顆快捷膠囊（彩色或全刷切換／主題切換／書櫃／記憶體整理／電源休眠）、自動分類「閱讀書庫」「設定與工具」「最近使用」，並支援將待機圖庫作為柔白半透明背景（可於桌面設定開關）。
- **補齊單元測試（`EinkStudioAndThemeTest.kt`、`HomeTheme888Test.kt`）**：涵蓋 Atkinson／16 階抖動、`whiteClip`、Code 39／Code 128／QR 編碼、KOReader Lua 劃線解析、Memo JSON、書櫃分類與主題 4/5 註冊驗證。

## 2026-12-22

### Added & Improved
- **免 Home Assistant 本機閱讀統計與動態待機增強（`LocalReadingStats.kt`、`DashboardActivity.kt`、`ReadingStandbyRenderer.kt`、`EinkTuningDialogs.kt`、`AndroidManifest.xml`、`03_install_apps.sh`）**：
  - 新增 `LocalReadingStats`（宣告 `PACKAGE_USAGE_STATS` 並於 `03_install_apps.sh` 自動授權 `GET_USAGE_STATS`），免架設 HA 即可直接統計 HyRead／KOReader／讀墨／台灣雲端書庫／iLib／Readest／Kindle／momoBOOK／BooxReader／Kobo／Moon+ Reader 近 30 天閱讀時間與連續天數，並與 HA 紀錄按日曆日期合併、保留超過 30 天的有效 HA 連續天數，且不漏計超過 30 分鐘的連續閱讀與跨午夜分段。
  - `ReadingStandbyRenderer` 同步套用桌面自選字體（系統黑體／粉圓圓體／芫荽手寫＋`JetBrains Mono` 數字，透過 `resolveNativeAppTypeface` 快取並遵守 `EINK_DESIGN.md` 不對單字重 CJK 套用假粗體）；無 HA 狀態卡時自動加大 7 日閱讀長條圖高度；書封模式補齊 `resolveBattery()` 電量顯示。
  - `EinkTuningDialogs`「無線傳書 · 閱讀統計 · HA 動態待機」新增「**立架 15 / 30 / 60 分**」、未插電定時重畫開關（`dash_always`）、「**立即重畫並預覽動態待機圖**」視窗，以及一鍵授權本機閱讀統計按鈕；`DashboardActivity.onResume()` 於背景節流同步閱讀統計與待機圖；放大 `ha_card_widget.xml` 字級（`19sp`/`18sp`/`15sp`）。
- **新增 Home Assistant 一鍵部署腳本與補齊文件（`momobook/scripts/setup_ha_bridge.sh`、`momobook/ha/README.md`、`momobook/ha/examples.yaml`）**：
  - 新增 `setup_ha_bridge.sh` 自動編譯 `hapost.dex`、透過 `urllib.parse` 支援 IPv6 與各式 `https://` 網址、顯示 TLS 憑證主旨與 SHA-256 指紋供確認（亦支援 `--pin <64-hex>`）、以 root-only `chmod 600` 串流寫入與原子切換憑證檔案（不經 `/data/local/tmp/`）、支援 `--card` 與 `--dash 0|15|30|60`。
  - 補齊 `momobook/ha/README.md` 完整 `card` 四欄語法、警示門檻、留言說明與 **Calibre-Web ＋ KOReader OPDS** 家裡書庫設定教學，以及 `momobook/ha/examples.yaml` 晚間未達標提醒自動化與 HA 儀表板 Entities 卡片 YAML。
- **補齊 `EinkTuningAndEpubTest.kt` 回歸測試**：
  - 新增 `ReadingStatsRules` 跨日對齊（防昨日數據移入今日）、跨午夜連續閱讀分段、`resolveEffectiveStreak` / `overlayR7OntoHaR30` 與 `RootTweaks.shellQuote` / 本地封面白名單 / HTTPS 公網 URL 檢查單元測試。

### Fixed
- **修復 `momobook-tune` 整合斷層並完成三輪多引擎（`codex` / `omp` / `opencode`）Code Review 加固**：
  - **修復 HA 廣播元件名稱錯誤（P0）**：`momobook/ha/ha-report.sh` 修正 `-n "$PKG/.HaCardWidget"` 與 `/.DashAlarmReceiver` 為完整類別路徑 `$PKG/com.saranomy.nolauncher.HaCardWidget` 與 `$PKG/com.saranomy.nolauncher.DashAlarmReceiver`，並於廣播帶入以同一個 `now` 產出的 `r30_date`。
  - **補齊獨立立架模式、目標刷新與書封同步**：`DashAlarmReceiver` 補齊無 `ha-report.sh` 時之 `KEYCODE_WAKEUP`／`KEYCODE_SLEEP` 螢幕重刷、實際排程時間 `next_trigger_ms` 頁尾顯示、`ACTION_SET` 同步 `root_tweaks.dash`，並於 `probeDeviceState()` 偵測到切回靜態圖庫時取消殘留鬧鐘；修復 `HaCardWidget.notifyAllWidgets()` 切換閱讀目標後即時刷新；修正 `momotune.sh fast on` 不再乾等開機用 `sleep 15`。
  - **並發鎖、安全性與穩定性加固**：以 `RootTweaks.standbyLock` 序列化待機圖寫入與封面同步（遠端 HTTPS 下載移出鎖外並採單次 DNS 解析釘選公網 IP 防 Rebinding／Redirect SSRF）；`syncLatestBookCover()` 與 `ReadingStandbyRenderer` 補齊 shell 參數引號跳脫、安全本機路徑白名單、`SQLiteDatabase.OPEN_READONLY`（含 `-wal`/`-shm` 同步）、唯一暫存檔原子寫入、`inSampleSize` 封面解碼與 `try/finally` 回收；`HaCardWidget.onReceive()` 改為 `goAsync()` 避免主執行緒 ANR；`setDashMode()` 渲染失敗時自動回滾、`setDashAlways()` 正確回傳 `su` 結果並雙向同步狀態；清除預覽圖參考替代立即 `recycle()` 避免 Compose 繪製競態崩潰。

### Docs
- **更新 `README.md` Threads 社群熱議與實機見證**：
  - 新增「**社群熱議與實機見證（Threads 近 6 萬瀏覽！）**」區塊，收錄原始分享貼文（突破 5.9 萬次瀏覽）與 4 則社群使用者真實見證連結，並更新功能清單與腳本目錄。

## 2026-12-21

### Added & Improved
- **完成第 4 輪防呆強化（`_common.sh`、`verify_device.sh`、`fetch_standby_gallery.py`、`03_install_apps.sh`、`momobook/README.md`）**：
  - `_common.sh` 的 `detect_panel_type` 改採雙向訊號比對：當彩色與黑白訊號同時衝突出現時直接列印衝突詳情並中止／詢問使用者（落實 `AGENTS.md` 歧義不猜測規範）。
  - `verify_device.sh` 新增檢查 `persist.sys.mogu.refresh_type != 4` 與 `persist.vendor.rkcfa.decolor != 1` 硬體禁區屬性。
  - `fetch_standby_gallery.py` 支援 `--mode photo|kaleido3` 與 `--size WxH`，且 `--apply` 覆寫 `/data/mogu/1315464001.png` 前強制互動 `[y/N]` 確認（或非互動加 `--yes`）。
  - `03_install_apps.sh` 於多桌面 HOME 衝突時自動輸出可直接執行的 `pm disable-user --user 0 <pkg>` 指令並提醒重跑；`momobook/README.md` 補齊 `temurin@17` + 必備 CLI 安裝並將四～六節手動章節加上「僅供救援參考」。
- **補齊新機改機文件斷層並強化 [`verify_device.sh`](momobook/scripts/verify_device.sh) 嚴格驗收閘門（`README.md`、`momobook/README.md`、`momobook/scripts/verify_device.sh`）**：
  - `verify_device.sh` 新增實質失敗判定：檢查 `su` Root、`momo_open_zram` / `momo_webview` / `momo_fonts` 模組啟用狀態（可用 `--allow-default-fonts` 略過字型模組檢查）、`/system/fonts/NotoSansTC-VF.ttf` 掛載、ZRAM Swap 容量、Cromite WebView 生效、`com.abupdate.fota_demo_iot` / `android.rockchip.update.service` OTA 停用、`com.moan.momoeinkreader` 未被誤停用，以及預設 HOME 必須解析為 `local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity`。
  - `README.md` 調整第 0 步預設改為不帶 `--with-microg`（與第 4 步選用一致）、補齊 V02 需先原廠 OTA 升 V05 再解鎖、`rkdeveloptool` `PATH` 前置條件、`downloads/extra_apks/` 不可混放 split APK、彩色 `A06` `MOMO_CUSTOM_LOADER` 須同時帶入 `01`/`02` 兩步、第 7～10 步字型／待機／驗收（含 `--allow-default-fonts`）與最後人工按 Home／重開機確認。
  - `momobook/README.md` 與 `docs/SETUP.md` 補齊 `rkdeveloptool` 安裝進 `/usr/local/bin`（或 `PATH`）指令、明確標註手動刷寫章節為原理與救援備援、待機圖覆寫前備份與 `adb shell wm size` 確認、還原原廠停用 `momo_fonts` / `momo_hide_stresstest` 步驟、`momotune.sh help` 指引、KOReader 直接從倉庫內建 `huninn.ttf` / `iansui.ttf` 推送字型，並修正 `docs/SETUP.md` 主題 1 最多 9 個／主題 3 前 6 個常用 App 名額敘述。
  - `momobook/scripts/install_system_fonts.sh` 新增下載前 preflight 檢查（確認 `/debug_ramdisk/su` 與 `/data/adb/modules` 就緒，避免未執行 `02_root_and_modules.sh` 時誤跑失敗），並於 `README.md`／`momobook/README.md` 統一 `momo_fonts`「建議＋標準驗收預設檢查（略過用 `--allow-default-fonts`）」語意、補列環境變數對照表、區分自動／人工驗收 Gate，以及明確標註手動 `rkdeveloptool` 章節切勿與自動腳本混跑。
  - `momobook/scripts/fetch_standby_gallery.py` 執行 `push --apply` 前若尚無 `/sdcard/Wallpaper/standby_backup_orig.png`，自動先行備份現有 `/data/mogu/1315464001.png`。
- **新增 Magisk 系統多字重繁中字型模組（`momobook/modules/momo_fonts/`、`momobook/scripts/install_system_fonts.sh`、`README.md`、`momobook/README.md`）**：
  - 透過 Magisk 掛載 Google `NotoSansTC-VF.ttf`（SIL OFL 1.1）並依實機 `/system/etc/fonts.xml` 注入 `zh-Hant,zh-Bopo` 的 `400/500/600/700/900` 五段真實字重（取代原本僅有單一 `400` 字重的 `NotoSansCJK-Regular.ttc`），讓 `molauncher` 與全機 App 皆可呈現清晰立體的中文字重，並已納入根目錄 `README.md` 新機自動化第 6／7 步 AI 引導流程與 `momobook/README.md` 腳本說明。
- **修復 Impeccable 審查發現之主題 1／主題 3 佈局與截斷問題（`DashboardActivity.kt`、`LauncherPrefs.kt`、`RocCalendarHome.kt`）**：
  - 主題 1 `FavoritesDock` 改為只要超過 6 個常用 App 即自動啟用緊湊版（`98.dp`），修復未綁定小工具＋ 7～9 個 App 時底部「編輯（長按圖示亦可）」被垂直裁切的 P0 問題，並於黑白機未設定時預設開啟圖示灰階。
  - 主題 3 `RocCalendarHome` 補齊「全刷」鈕並將頂部統一為 `主題 | 全刷 | 重整 | 全部`、移除「丙午」幹支讓 `農曆十一月十三 · 距行憲紀念日 4天` 完整顯示不截斷、移除右下 `TaiwanCalendar` 來源字，並讓底部 `RocQuickDock` 改用 `AutoFitSingleLineText` 避免 `momoBOOK Reader` 被截斷。

### Fixed
- **全面排查並修復動態待機與 Root 調校卡關問題（`RootTweaks.kt`、`ReadingStandbyRenderer.kt`、`DashAlarmReceiver.kt`、`StandbyGallery.kt`、`EinkTuningDialogs.kt`）**：
  - 解除動態待機（開／立架 30 分）對 `/data/adb/momobook-ha` 目錄的強制依賴，未部署 Home Assistant 時亦可直接渲染本地儀表板／書封並寫入 `/data/mogu/dash.png`（補齊 `restorecon` 與 `DashAlarmReceiver` 獨立背景更新）。
  - `ReadingStandbyRenderer` 新增無 HA 環境下自動讀取本地 `WeatherRepository`、`RocCalendarRepository` 與系統電量的備援顯示；`setDashMode(-1)` 與 `StandbyGallery` 套用靜態待機圖時自動切回 `data/mogu/1315464001.png` 避免互相蓋住或回報失敗。
  - 新增 `RootTweaks.probeDeviceState` 於開啟調校視窗時同步實機實際狀態（透過 ADB 腳本啟用的翻頁加速／HyRead 修復／音量鍵／精簡服務不再顯示為關閉），並修正背景腳本重啟時的 stdin 導向與錯誤訊息回報。
- **修復 momoBOOK 待機圖套用時 Root 失敗被靜默忽略的問題（`StandbyGallery.kt`、`03_install_apps.sh`）**：
  - `StandbyGalleryRepository.applyAsStandby` 改為在偵測到 `/data/mogu` 時嚴格回報 `su` 失敗原因（不再靜默退回無效的 `WallpaperManager.FLAG_LOCK` 並誤顯成功），並改為動態保留 `/data/mogu/1315464001.png` 原擁有者及 `chmod 644`（移除硬編碼 `u0_a98` 與 `chmod 777`），同時共用 `RootTweaks.suBinary()`。
  - `03_install_apps.sh` 安裝完成後自動在 `magisk.db` 為 `local.momobook.dashboard` UID 寫入 `su` 授權（`policies`），讓 App 內「待機背景圖庫」與「E-Ink 系統調校」可開箱即用。
- **修正 macOS Bash 3.2 環境變數緊接全形中文標點導致 `unbound variable` 的問題（`momobook/scripts/_common.sh`、`01_backup_device.sh`、`02_root_and_modules.sh`、`03_install_apps.sh`、`04_install_microg.sh`、`fix_pairip_installer.sh`、`momotune.sh`、`verify_device.sh`）**：
  - 將全形括號或句號前的變數全面改為 `${VAR}` 大括號形式（例如 `${PANEL_TYPE}`），避免 macOS 預設 `/bin/bash`（3.2）將 UTF-8 全形符號首位元組誤認為變數名稱而觸發 `set -u` 中止。

### Changed & Docs
- **精簡主題 2《預言家日報》文案與改版「桌面設定」3 分頁 Tab（`DailyProphetHome.kt`、`Theme888Dialogs.kt`、`DashboardActivity.kt`）**：
  - 全介面字級與字重強化（`DashboardActivity.kt`、`WeatherPanel.kt`、`AppItem.kt`、`DailyProphetHome.kt`、`RocCalendarHome.kt`、`Theme888Dialogs.kt`、`EinkTuningDialogs.kt`）：針對 300dpi 電子紙與系統 `NotoSansCJK` 單字重特性，全面將細體／小字提升至 `15sp–18.5sp` 搭配 `Bold`／`SemiBold` 字重（包含城市名稱 `18.5sp`、App 卡片標籤 `17.5sp Bold`、月曆日期 `17sp Bold` 與設定選項標題 `16.5sp Bold`），並移除頂部多餘「Wi-Fi 已連線」及氣象來源字樣。
  - `DailyProphetHome` 與 `RocCalendarHome` 全面改用西元年顯示（移除重複的 `DEC 21` 與 `民國115年` 字樣、改顯示農曆與假日倒數），精簡頂部與區塊標題中英混雜裝飾字（`每日閱讀特刊`、`電子紙閱讀首頁`、`✦ 今日時刻`、`✦ 常用程式 ✦`），移除頁尾無意義的「第 1 版 · momoBOOK」改為實用「全刷」鈕，並將四角外框強化為捲軸卷梢與四角星徽裝飾（`drawNewspaperFrame`）。
  - `Theme888SettingsDialog` 改為「**版面主題**／**字體外觀**／**系統工具**」三分頁切換並納入「圖示黑白灰階」開關，大幅減少電子紙長列表捲動。
- **精簡 `momobook/README.md` 與根目錄 `README.md` 重疊段落**：
  - 移除 `momobook/README.md` 與根目錄重複之 AI 引導教學與截圖預覽表（保留連結指向根目錄 [README.md](README.md)），使 `momobook/README.md` 專注於底層改機技術手冊、原理與手動 SOP。
- **更新三款閱讀桌面版型實機截圖（`README.md`、`momobook/README.md`、`momobook/images/`）**：
  - 補齊 `moobook-888-launcher` 三套主題版型實機截圖（`theme1_classic.png`、`theme2_daily_prophet.png`、`theme3_roc_calendar.png`），取代舊版單一 `dashboard.png` 並同步更新文件預覽表。
- **專案倉庫更名為 `moobook-888-launcher` 並補上非官方免責聲明（`README.md`、`momobook/README.md`、`AGENTS.md`、`NOTICE`、`docs/EINK_DESIGN.md`、`docs/PUBLICATION.md`、`settings.gradle`、`CHANGELOG.md`）**：
  - 更新 GitHub 倉庫連結與 `rootProject.name` 為 `moobook-888-launcher`（維持 `applicationId` 為 `local.momobook.dashboard`，避免既有安裝無法覆蓋更新或觸發雙 HOME 衝突）。
  - 於 `README.md`、`momobook/README.md`、`AGENTS.md`、`NOTICE` 加入非官方聲明：本專案為非官方開源社群專案，與富邦媒體科技／momoBOOK 無任何隸屬或合作關係，相關名稱僅供說明相容裝置使用。
- **補充雙 HOME 衝突的彩色機 V05 實測根因細節（`README.md`、`momobook/README.md`）**：
  - 採納 [PR #1](https://github.com/tbdavid2019/moobook-888-launcher/pull/1)（`@ilshang2`）實測補充：當兩個第三方 `CATEGORY_DEFAULT` HOME 桌面並存時，`cmd package set-home-activity` 雖回傳 `Success` 卻無效，HOME 會落入無法顯示的 `ResolverActivity` 並約每 0.1 秒重試，最終於 `RootWindowContainer.allResumedActivitiesIdle` 觸發 `NullPointerException` 導致 `system_server` 軟重啟（彩色機 `ME0701-C-N` V05 實測）。

## 2026-12-20

### Added & Improved
- **新增 Magisk 系統多字重繁中字型模組（`momobook/modules/momo_fonts/`、`momobook/scripts/install_system_fonts.sh`、`README.md`、`momobook/README.md`）**：
  - 透過 Magisk 掛載 Google `NotoSansTC-VF.ttf`（SIL OFL 1.1）並依實機 `/system/etc/fonts.xml` 注入 `zh-Hant,zh-Bopo` 的 `400/500/600/700/900` 五段真實字重（取代原本僅有單一 `400` 字重的 `NotoSansCJK-Regular.ttc`），讓 `molauncher` 與全機 App 皆可呈現清晰立體的中文字重，並已納入根目錄 `README.md` 新機自動化第 6／7 步 AI 引導流程與 `momobook/README.md` 腳本說明。
- **修復 Impeccable 審查發現之主題 1／主題 3 佈局與截斷問題（`DashboardActivity.kt`、`LauncherPrefs.kt`、`RocCalendarHome.kt`）**：
  - 主題 1 `FavoritesDock` 改為只要超過 6 個常用 App 即自動啟用緊湊版（`98.dp`），修復未綁定小工具＋ 7～9 個 App 時底部「編輯（長按圖示亦可）」被垂直裁切的 P0 問題，並於黑白機未設定時預設開啟圖示灰階。
  - 主題 3 `RocCalendarHome` 補齊「全刷」鈕並將頂部統一為 `主題 | 全刷 | 重整 | 全部`、移除「丙午」幹支讓 `農曆十一月十三 · 距行憲紀念日 4天` 完整顯示不截斷、移除右下 `TaiwanCalendar` 來源字，並讓底部 `RocQuickDock` 改用 `AutoFitSingleLineText` 避免 `momoBOOK Reader` 被截斷。

### Fixed & Clarified
- **全面修復獨立審計發現之 P0／P1 腳本防呆與文件矛盾（`01_backup_device.sh`、`02_root_and_modules.sh`、`03_install_apps.sh`、`04_install_microg.sh`、`verify_device.sh`、`optimize_reading_apps.sh`、`_common.sh`、`momotune.sh`、`AndroidManifest.xml`、`docs/EINK_DESIGN.md`、`README.md`、`momobook/README.md`、`AGENTS.md`）**：
  - **修正雙 HOME 檢查與 `ResolverActivity` 中止護欄（`03_install_apps.sh`、`verify_device.sh`、`README.md`、`momobook/README.md`、`AGENTS.md`）**：修正 `cmd package query-activities --brief` 參數順序（`--brief` 須位於 `-a`/`-c` 前，避免在 Android 11 靜默失敗）、於 `resolve-activity` 補齊 `-c android.intent.category.DEFAULT`，並在偵測到 `ResolverActivity` 或多第三方桌面衝突時以非零狀態中止（不再誤報「安裝完成」）；同步於 `verify_device.sh` 實作關鍵項失敗即回傳非零與雙路徑 `librkcfa.so` 檢查。
  - **消除彩色機（A06 Kaleido 3）文件矛盾與跨機刷寫風險（`docs/EINK_DESIGN.md`、`momobook/README.md`、`01_backup_device.sh`、`02_root_and_modules.sh`）**：釐清 `momobook/` 腳本支援黑白 A03 與彩色 A06（一律只修補自己機器備份的 `boot`，僅禁止跨型號／跨韌體混刷或用於非 momoBOOK 品牌）；`01_backup_device.sh` 新增 `serial.txt`、彩色 Loader 提醒、Maskrom 異常自動退出／長按電源鍵救援 `trap` 及依 `partitions.txt` 讀取分區；`02_root_and_modules.sh` 新增刷寫前核對備份 `serial.txt`／`panel_type.txt`／`fota_version.txt`／`slot_suffix.txt` 防止跨機刷磚，並加入 `su` 等待重試消除與 `overlay.d/momo.rc` 的競態。
  - **修正還原原廠與多項腳本細節**：移除 `momobook/README.md` 還原段會失敗的 `set-home-activity com.moan.momoeinkreader/.HomeActivity`（改為停用 `molauncher` 與 `momo_open_zram` 並恢復 `android.rockchip.update.service`）、補齊手動安裝段權限與待機圖動態 `stat -c %u:%g` 權限；修正 `03_install_apps.sh` 的 `chmod 644 /data/local/tmp/webview-command-line`、`04_install_microg.sh` 的 `/debug_ramdisk/magisk` 與 SQLite 單引號 `'zygisk'`、`_common.sh`／`momotune.sh` 避免 `color_saturation=0` 誤判彩色機、`optimize_reading_apps.sh` 避免重複啟動 `momo-keys.sh` 及改用純 POSIX shell 插入 Lua 設定（避開 toybox `sed \n` 毀檔），並於 `AndroidManifest.xml` 為 `DashboardActivity` 補齊 `clearTaskOnLaunch` 與 `stateNotNeeded`。
  - **二輪獨立審計（Codex + Pro subagent）追加修復**：修正 `03_install_apps.sh` 與 `verify_device.sh` 的 `query-activities --brief` 4 空白縮排比對（改以 `^[[:space:]]*[^[:space:]]+/` 避免 Android 11 漏抓多桌面衝突）、將 `optimize_reading_apps.sh` 的 `pkill -f` 獨立為單獨指令並使用 `[m]omo-keys.sh` 避免誤殺外層 `su -c`、`04_install_microg.sh` 改以 `/proc/sys/kernel/random/boot_id` 驗證重開機完成消除 `sys.boot_completed` 競態、`02_root_and_modules.sh` 刷寫前比對 `partitions_sha256.txt` 完整性（缺舊備份 metadata 僅警告不卡死）、同步 `DevicePanelProfile.kt` 優先檢查 `_a03_`/`ed070` 並忽略 `"0"` 彩色參數，以及移除 `fetch_standby_gallery.py` 硬編碼 `u0_a98`／`chmod 777`。

## 2026-12-19

### Changed
- **專案整體衍生授權切換為 `GNU AGPL-3.0-or-later`（`LICENSE`、`LICENSE-APACHE`、`NOTICE`、`README.md`、`docs/THIRD_PARTY.md`）**：
  - 將根目錄 `LICENSE` 更新為 GNU Affero General Public License v3.0 全文（供整體衍生作品使用，並於區網無線傳書網頁頁尾標註 AGPL-3.0 原始碼聲明）。
  - 依 Apache-2.0 第 4 條完整保留原 [LICENSE-APACHE](LICENSE-APACHE)、上游 `Copyright 2020 Saranomy`／`momobook-tune` 歸屬及 [NOTICE](NOTICE) 聲明，並於 [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md) 明列三款隨附字型維持 `SIL OFL 1.1`、測試依賴 `JUnit 4` 採 `EPL-1.0`（不進發布 APK）。

### Added & Improved
- **整合 `ilshang2/momobook-tune`（Apache 2.0）並建立黑白版／彩色版雙模式自動偵測與詢問機制**：
  - **黑白／彩色面板辨識與防呆（`DevicePanelProfile.kt`、`momobook/scripts/_common.sh`、`AGENTS.md`）**：
    - 自動偵測 `librkcfa.so`、`persist.sys.mogu.color_*`、`ro.fota.version`（`_A03_` vs `_A06_`）與 `waveform_version`，區分 **黑白版 momoBOOK（EPD108 A03）** 與 **彩色版 momoBOOK（ME0701-C-N A06 / Kaleido 3）**；若偵測結果不明確，無論在桌面 UI 啟動時、ADB 腳本或 AI 引導流程中皆會明確詢問使用者手動確認，並保留隨時切換覆寫。
    - `StandbyGallery.kt` 與 `ReadingStandbyRenderer.kt` 依面板模式自動切換轉檔管線：黑白版輸出高對比灰階、彩色版直接以純 Kotlin 執行 **Kaleido 3 R3 亮度層銳化配方**（`EinkImageProcessor.kt`：對比 `1.20`、亮度 `0.985`、`Y` 通道銳化 `1.8x`、零黑位上浮）。
  - **免 Root E-Ink 調校與硬體全螢幕刷新（`EinkController.kt`、`EinkTuningDialogs.kt`、`DashboardActivity.kt`）**：
    - 頂部狀態列新增「**全刷**」快捷按鈕，呼叫墨案 `IEinkManager`（白名單屬性限制，嚴禁寫入 `refresh_type=4`、`pmic_vcom` 或 `rkcfa.decolor`）。
    - 新增「**E-Ink 電子紙與系統調校**」對話框，支援全域刷新模式（`GC16 / DU / 原廠`）、原廠隱藏的自動調光＋色溫開關、單一 App 刷新模式／DPI（含 `package` binder 201 即時套用）／每 N 頁全刷一次設定，並於首次修改前備份原廠預設列供一鍵還原；彩色模式專屬顯示飽和度／亮度／深度與 RKCFA 彩色對比（`64/80/96`）。
  - **Root 進階調校整合至 App UI 與腳本（`RootTweaks.kt`、`momotune.sh`、`optimize_reading_apps.sh`、`momo_hide_stresstest`）**：
    - 翻頁加速（CPU `1104 MHz` / GPU `600 MHz` 同電壓 `825 mV` 最低頻率＋開機 `sleep 15` 防覆寫，並於關閉／全部還原時恢復原值）、HyRead Cromite WebView `PartitionAllocDanglingPtr` 繪本閃退修復、實體音量鍵翻頁（`gpio-keys.kl` + `momo-keys.sh`）、實驗性關螢幕手勢喚醒（明確標示實測辨識率低、預設關閉）、7 個無用預載背景服務停用／還原開關、隱藏常駐 `StressTest` 的 Magisk `.replace` 模組，以及 `--setup-koreader` 一鍵安裝繁中開源字型與 `.txt` 段落重排。
  - **區網無線傳書＋文字轉 EPUB 與 Home Assistant 動態待機整合（`WirelessTransferService.kt`、`EpubMaker.kt`、`HaCardWidget.kt`、`DashAlarmReceiver.kt`、`ReadingStandbyRenderer.kt`、`momobook/ha/`）**：
    - 內建 PIN 碼保護之區域網路 HTTP 傳書服務（限制並行連線池、512 MB 上傳上限與剩餘空間檢查、失敗 `.part` 清理、PIN 錯誤冷卻鎖定、隱藏未授權檔案清單，閒置 30 分鐘自動停止）與純文字自動封裝 `zh-TW` EPUB 2。
    - 內建「**HA 狀態卡**」AppWidget（受 `signature` 權限保護、`DashAlarmReceiver` 上限鉗制）、每日閱讀目標與近 30 天閱讀統計、動態待機儀表板／HyRead & momoBOOK 書封模式渲染器，以及 `HaPost.java` + `ha-report.sh`（憑證指紋釘選、數值防呆、權杖僅存裝置端）。
  - **萌典 StarDict 轉檔、文件與 AI 引導提示詞同步強化（`momobook/tools/moedict2stardict.py`、`01_backup_device.sh`、`02_root_and_modules.sh`、`03_install_apps.sh`、`README.md`、`momobook/README.md`）**：
    - 新增 `moedict2stardict.py` 支援離線轉換 `g0v/moedict-data`；於刷機腳本加入雙次讀取 `boot` 備份 SHA-256 比對、寫入前資訊確認關卡、`V02`/`>V06` 韌體檢查點、雙 HOME 桌面防 Crash 警告、Aurora 缺繁中語系補包與讀墨免 GMS App Link 設定說明，並同步更新 `README.md` 與 `momobook/README.md` 給 AI／LLM 代理的黑白／彩色辨識與操作提示詞、目錄結構與獨立授權指令。
  - **單元測試（`DevicePanelProfileTest.kt`、`EinkTuningAndEpubTest.kt`）**：
    - 驗證黑白／彩色與未知裝置偵測規則、`EinkAppRow` 編解碼、`EpubMaker` 結構與 XML 跳脫、Kaleido 3 R3 零黑位上浮與零彩偏特性，以及 HA 警示解析。

## 2026-12-17

### Changed
- **專案整體衍生授權切換為 `GNU AGPL-3.0-or-later`（`LICENSE`、`LICENSE-APACHE`、`NOTICE`、`README.md`、`docs/THIRD_PARTY.md`）**：
  - 將根目錄 `LICENSE` 更新為 GNU Affero General Public License v3.0 全文（供整體衍生作品使用，並於區網無線傳書網頁頁尾標註 AGPL-3.0 原始碼聲明）。
  - 依 Apache-2.0 第 4 條完整保留原 [LICENSE-APACHE](LICENSE-APACHE)、上游 `Copyright 2020 Saranomy`／`momobook-tune` 歸屬及 [NOTICE](NOTICE) 聲明，並於 [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md) 明列三款隨附字型維持 `SIL OFL 1.1`、測試依賴 `JUnit 4` 採 `EPL-1.0`（不進發布 APK）。

### Added & Improved
- **E-Ink 實機字級下限、字體選擇器與設計規範文件（`docs/EINK_DESIGN.md`、`AGENTS.md`、`Theme.kt`、`HomeTheme.kt`）**：
  - 依 `momoBOOK（1264×1680 / 300dpi）` `/system/etc/fonts.xml` 實測結果建立 [docs/EINK_DESIGN.md](docs/EINK_DESIGN.md) 與 [AGENTS.md](AGENTS.md)：全面取消小於 `13sp` 的微字，消除 `#444444` 灰階抖動（全面改為 `#000000`／`#1A1A1A`），並禁止對繁體中文套用單字重 `NotoSerifCJK-Regular` 假斜／假粗體，僅於純英數報頭保留襯線體。
  - 新增 SIL OFL 1.1 開源繁中與英數字型搭配：全介面英文／數字與時鐘統一改採 **JetBrains Mono（Regular/Medium/SemiBold/Bold）**，中文可於「主題設定」即時切換 **`系統黑體`**／**`jf open 粉圓 2.1`（圓體）**／**`芫荽 Iansui`（手寫翩翩風）**，並將主題 1／2 常用圖示卡片標題協調至 `16.sp–16.5.sp` 與全版級距一致（授權記錄於 [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md)）。
- **主題 1 常用應用擴充至 9 格 ＋ 主題 2 字級放大與頁尾全部 App 捷徑（`DashboardActivity.kt`、`DailyProphetHome.kt`、`AppItem.kt`、`WeatherPanel.kt`、`RocCalendarHome.kt`）**：
  - 主題 1 常用應用上限從 6 格擴充至 9 格（3×3）；未綁定小工具時維持 `128dp` 卡片滿版呈現，若同時已綁定小工具且選擇超過 6 個，自動調整卡片高為 `104dp` 維持免捲動瀏覽；主題 3 底部快速啟動鎖定顯示前 6 個避免擠壓月曆。
  - 抽出共用 `AutoFitSingleLineText` 自動縮字防截斷機制，將主題 2《預言家日報》App 格主字提升至 `19sp`、圖示放大至 `46–50dp`，並於頁尾「桌面設定」旁新增「全部 App」按鈕。
  - 新增彩色電子紙（Kaleido 3）R3 待機增強模式與移植指南（`prepare_eink_standby.py --mode kaleido3`、`docs/EINK_DESIGN.md`、`momobook/README.md`、`AGENTS.md`）：實作並記錄「對比 `1.20`、亮度 `0.985`、亮度層 `Y` 通道銳化 `1.8x`（零黑位上浮、零暗部提亮、零增豔、零彩邊）」配方與對應 AI Prompt，同時明定彩色主機文字仍採純黑白通道及禁跨刷單色 `boot`／SPL 規範。
  - 主題設定、魔法程式目錄、編輯格子、常用應用／小工具選擇器與待機背景圖庫全面改採 `EInkDialogFrame`（`2.dp` 黑框、純黑垂直捲軸、底部滑動提示，並將字體選單改為三欄並排精簡佈局，避免下方設定被捲動隱藏）。
  - 待機背景圖庫對話框調整列表高度上限（`360dp -> 440dp`），解決第一列卡片副標邊緣裁切並通過實機 Bing 抓圖驗證。
- **待機背景圖庫、`Bing` 每日圖與隨機抓圖擴充（`StandbyGallery.kt`、`momobook/standby_gallery/`、`fetch_standby_gallery.py`、`prepare_eink_standby.py`）**：
  - 將「哆啦A夢夕陽」與「探險活寶夕陽」裁除底部截圖黑條並轉為 `1264 × 1680` 16 階灰階 E-Ink PNG，納入 `momobook/standby_gallery/` 與桌面內建圖庫（`app/src/main/assets/standby/`）。
  - 擴充 `prepare_eink_standby.py` 支援 `--mode photo`（全滿裁切與 Floyd-Steinberg 16 階灰階抖動），並新增 `momobook/scripts/fetch_standby_gallery.py` 支援電腦端抓取 Bing 每日圖、Picsum 隨機圖與一鍵推送至 momoBOOK。
  - 桌面設定新增「待機背景圖庫」介面，支援在裝置端直接抓 **Bing 每日圖**／**隨機圖片** 轉為 `1264×1680` 灰階圖擴充圖庫，並支援 Root 裝置一鍵寫入 `/data/mogu/1315464001.png` 與 `/sdcard/Wallpaper/`（或一般 Android 存至 `Pictures/Wallpaper` 與設定鎖定背景）。
- **`888theme` 多主題首頁架構（`HomeTheme.kt`、`Theme888Dialogs.kt`、`DashboardActivity.kt`）**：
  - 建立可擴充的主題註冊表 `HomeThemeRegistry` 與偏好設定 `HomeThemePrefs`，支援切換 `主題 1`、`主題 2`…`主題 n`。
  - 完整保留原有「主題 1 · 經典閱讀儀表板」（日期氣象、繼續閱讀 AppWidget、6 格常用應用），僅於頂部列新增 `主題` 設定入口。
  - 新增 `Theme888SettingsDialog` 統一管理主題切換、全螢幕開關與各主題常用程式／快捷設定。
- **主題 2 · 預言家日報（`DailyProphetHome.kt`、`DailyProphetIcons.kt`）**：
  - E-Ink 高對比報紙排版：雙層外框與四角裝飾、頂端 `NO. 9¾ · 魔法部特刊` 狀態條（Wi-Fi 與自繪向量電量圖示）、`THE DAILY PROPHET` 報頭與 `預言家日報` 徽章。
  - 魔法時刻區塊：自動依月份顯示季節版本（`SPRING` / `SUMMER` / `AUTUMN` / `WINTER EDITION`）、襯線大時鐘、國曆日期＋框線星期＋英文月日縮寫（點擊直達系統日期設定），以及可點擊切換的閱讀語錄列。
  - 3×3 魔法程式目錄九宮格：支援最多 9 個已安裝 App 或內建捷徑（`全部 App`、`888theme`、`時間設定`），內建 16 款單色線條向量圖示與常見套件副標題對照，亦可切換為原 App 灰階圖示；長按格子可排序與自訂名稱、副標題及圖示。
- **全螢幕沉浸式系統列切換（`Theme.kt`、`DashboardActivity.kt`）**：
  - 新增 `applySystemBarsMode`，支援依主題各自設定是否隱藏上方系統時間列與底部導覽條（主題 2 預設開啟、主題 1 預設關閉；隱藏時從頂端下滑可暫時呼出系統狀態列）。
- **主題 3 · 中華民國辦公日曆 & 政府假日串接（`RocCalendar.kt`、`RocCalendarHome.kt`）**：
  - 串接 `ruyut/TaiwanCalendar` JSON API（並以新北市政府開放資料 OpenAPI `data.ntpc.gov.tw` 作為官方備援），按年份本地快取 30 天，離線亦可讀取完整國定假日、例假日與補班日資料。
  - 在「主題 1 經典首頁」與「主題 2 預言家日報」同步顯示當日休假／補班或下一國定假日倒數。
  - 新增「主題 3 · 中華民國辦公日曆」首頁版面：民國年份月曆格線、休假／補班標註、當月節日摘要、即時氣象面板與底部常用 App 快速啟動列。
- **天氣備援機制與共用網路層（`NetworkUtil.kt`、`Weather.kt`、`WeatherPanel.kt`）**：
  - `WeatherRepository` 維持 `Open-Meteo` 為主，當主服務失敗或逾時時自動切換至 `wttr.in` 備援（含修正 WWO 雨／雨夾雪代碼對應與觀測時間新鮮度檢查），並透過 Activity 層級 `WeatherCoordinator` 避免分鐘跳動或切換主題中斷請求。
  - 新增 `NetworkUtil` 限制 HTTP 總逾時與回應大小上限（1 MiB），並以純 Kotlin `MiniJson` 進行可測性解析。
- **Code Review 穩定性修復（雙輪 `omp` ＋ `opencode` 審查 P0／P1 全數清零）**：
  - 修復應用清單尚未掃描完成時開啟選擇器可能誤刪已存捷徑的問題（載入完成前停用儲存並保留未解析套件）；改以 token 配對重排九宮格；新增 `displayCutout` 與短／窄螢幕響應式捲動保護；確保行事曆與應用掃描採單一最新請求不阻塞主執行緒，並於 Activity 重建時保留對話框與編輯草稿。
  - 修復 `DeskWidget.onCreateView` 可空參數與無效 Widget 容錯、`WeatherRules.shouldFetch` 跨午夜失敗退避邏輯、單調時鐘 + `withTimeout` 可取消 HTTP 傳輸、快取寫入移出取消邊界（僅由擁有權請求原子提交）、未帶觀測時間的氣象改標示「更新」而非「現在」、以及 `onResume` 不中斷進行中的小工具綁定交易。
  - 同步更新 [README.md](README.md)、[docs/SETUP.md](docs/SETUP.md)、[docs/PRIVACY.md](docs/PRIVACY.md) 與 [docs/TESTING.md](docs/TESTING.md)。
- **單元測試（`HomeTheme888Test.kt`、`WeatherRulesTest.kt`、`RocCalendarRulesTest.kt`、`NetworkUtilTest.kt`）**：
  - 補齊主題解析、季節標籤、語錄輪替、9 格初始配置、預設圖示／副標題對應、`wttr.in`／`Open-Meteo` 原始 JSON 解析與跨午夜退避、`TaiwanCalendar`／政府開放資料多頁與補假補班解析，以及 `MiniJson` 邊界溢位測試，通過 `:app:testDebugUnitTest` 與 `:app:assembleDebug` 驗證。

## 2026-12-13

### Added
- **End-to-End Device Provisioning & App Suite Scripts (`momobook/scripts/`)**:
  - Added staged provisioning scripts (`_common.sh`, `00_download_assets.sh`, `01_backup_device.sh`, `02_root_and_modules.sh`, `03_install_apps.sh`, `04_install_microg.sh`, `fix_pairip_installer.sh`, `verify_device.sh`) to automate downloading open-source dependencies (SPL loader + `0xCC` patch, Magisk v30.7, Cromite SystemWebView, Aurora Store App Store, KOReader + `dropboxsync.koplugin`, Readest, EinkBro, and optional microG/Vector/FakeGApps), Maskrom partition backup/verification, Magisk rooting with `overlay.d/momo.rc`, module deployment, building/installing `molauncher` + App Store + full reading app suite, and final device verification.
- **momoBOOK Open-System Modding Kit (`momobook/`)**:
  - Integrated the complete momoBOOK (`Moaan EPD108 / RK3566 / Android 11`) open-system modding manual (`momobook/README.md`), Magisk modules (`momo_open_zram`, `momo_webview`), ADB `su` ramdisk overlay (`momobook/overlay.d/momo.rc`), utility scripts (`patch_rk356x_spl_loader.py`, `patch_microg_installer.py`, `convert_kindle_font.py`, `prepare_eink_standby.py`), upstream reference patches (`momobook/patches/`), and verified device screenshots (`momobook/images/`).
  - Added prominent **For AI / LLM Agents** installation guidance in both `README.md` and `momobook/README.md`, enforcing that LLMs must first guide human users to unlock and enable Developer / ADB permissions (`設定 → 系統重置` -> stay on welcome screen without tapping Start -> tap `右上 → 左下 → 右下` twice for `MMI1 / MMI2` -> verify `adb devices -l` shows `device`) before running any backup or flashing commands.

### Changed
- **Repository Documentation (`README.md`, `docs/SETUP.md`, `docs/PRIVACY.md`, `docs/PUBLICATION.md`, `docs/TESTING.md`)**:
  - Updated root `README.md` and `docs/` to reflect the unified momoBOOK modding + `molauncher` E-Ink dashboard repository structure, generic `DeskWidget` AppWidget host, Open-Meteo current weather, and current build/verification steps.
