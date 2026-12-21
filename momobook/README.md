# momoBOOK（黑白 EPD108 A03 ／ 彩色 ME0701-C-N A06）開放式改機標準手冊

> **非官方聲明**：本專案（`moobook-888-launcher`，原 `molauncher`）為非官方開源社群專案，與富邦媒體科技／momoBOOK 無任何隸屬或合作關係，相關名稱僅供說明相容裝置使用。

本資料夾整理實機改裝 **momoBOOK**（RK3566 / Android 11，支援**黑白版 A03** 與**彩色版 A06 / Kaleido 3**）的完整流程、原理、電子紙調校工具與可重複使用腳本，供未來新機比照辦理。所有工具腳本與模組均位於本倉庫 `momobook/` 目錄，**以下指令預設於本倉庫根目錄（`moobook-888-launcher/`）執行**。

- **閱讀桌面 App 原始碼**：位於本倉庫根目錄（[README.md](../README.md)）
- **參考文檔**：
  - [Read with Pro：momoBOOK 改開放式（主機板 Moaan EPD108、RK3566）](https://www.readwithpro.com/blog/momobook-moaan-rk3566-open-system-mod)
  - [巴哈姆特 jinly18：毛毛閱讀器刷機筆記](https://home.gamer.com.tw/artwork.php?sn=6443223)
  - [HyRead 官方閱讀軟體說明頁](https://ebook.hyread.com.tw/)
- **使用的 GitHub / GitLab 專案與官方軟體來源**：
  - 閱讀桌面（本機獨立分支）：[tbdavid2019/moobook-888-launcher](https://github.com/tbdavid2019/moobook-888-launcher)（原 `tbdavid2019/molauncher`）
    - **致謝原作者與上游**：[victorsue0891/molauncher](https://github.com/victorsue0891/molauncher)、[huthief/NoLauncher](https://github.com/huthief/NoLauncher)、[Saranomy/NoLauncher](https://github.com/Saranomy/NoLauncher)
  - Moaan RK3566 32MB `0xCC` 分析參考：[panicopticon/MoaanInkPalmPlusRoot](https://github.com/panicopticon/MoaanInkPalmPlusRoot)
  - Rockchip 刷機／備份工具：[pine64-org/quartz-bsp/rkdeveloptool](https://gitlab.com/pine64-org/quartz-bsp/rkdeveloptool)
  - RK356x Loader／二進位參考：[rockchip-linux/rkbin](https://github.com/rockchip-linux/rkbin)、[Radxa `rk356x_spl_loader_ddr1056_v1.10.111.bin`](https://dl.radxa.com/rock3/images/loader/rock-3b/rk356x_spl_loader_ddr1056_v1.10.111.bin)
  - Root 工具：[topjohnwu/Magisk](https://github.com/topjohnwu/Magisk)（實測 `v30.7`）
  - 系統 WebView 升級：[uazo/cromite](https://github.com/uazo/cromite)（`arm64_SystemWebView.apk`，實測 `v153.0.8010.37`）
  - 閱讀器與外掛：[koreader/koreader](https://github.com/koreader/koreader)（`v2026.07.1`）、[zoyahav/dropboxsync.koplugin](https://github.com/zoyahav/dropboxsync.koplugin)
  - 無 GMS Google Play 客戶端：[Aurora Store（F-Droid `com.aurora.store`）](https://f-droid.org/packages/com.aurora.store/)
  - 輕量開源 GMS 與簽章偽裝：
    - [microg/GmsCore](https://github.com/microg/GmsCore)（`v0.3.18.252432`：`GmsCore` 與 `Companion / FakeStore`）
    - [nift4/microg_installer_revived](https://github.com/nift4/microg_installer_revived)（`v4.2.0-0`）
    - [JingMatrix/Vector（LSPosed）](https://github.com/JingMatrix/LSPosed)（`v2.2`）
    - [whew-inc/FakeGApps](https://github.com/whew-inc/FakeGApps)（`v6.6`）
  - Kindle 字型轉換工具：[fonttools/fonttools](https://github.com/fonttools/fonttools)（`otf2ttf` / `cu2qu`）

- **第二台機器與黑白／彩色機型重要注意事項**：
  - 每次開始前務必重新讀取新機的 `adb devices -l` 序號、`ro.boot.slot_suffix`（`_a` 或 `_b`）與 `ro.fota.version`（`V02` 需先 OTA 至 `V05` 才會開啟工程模式 ADB；高於 `V06` 需先停下確認）。
  - 腳本與 `molauncher` App 會自動偵測 **黑白版（EPD108 A03）** vs **彩色版（ME0701-C-N A06 / Kaleido 3）**；若偵測結果不明確，會主動詢問使用者確認，切勿跨型號刷寫他人 `boot` 映像。
  - **禁止同時啟用兩個「第三方 `CATEGORY_DEFAULT`」HOME 桌面 App**：例如同時啟用 Olauncher 與 `molauncher` 時，`cmd package set-home-activity` 雖回傳 `Success` 卻無效，HOME 解析仍會落入無法顯示的 `ResolverActivity` 並約每 0.1 秒重試，最終在 `RootWindowContainer.allResumedActivitiesIdle` 觸發 `NullPointerException` 導致 `system_server` 軟重啟（彩色機 `ME0701-C-N` V05 實測；若要更換第三方桌面，請於同一行 `adb shell` 指令中停用舊桌面並啟用新桌面）。**原廠 `com.moan.momoeinkreader/.HomeActivity` 未宣告 `CATEGORY_DEFAULT`、`com.android.settings/.FallbackHome` 僅為開機過渡，兩者皆不會與 `molauncher` 衝突，切勿停用原廠書城**；安裝完成後請以 `cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT` 確認指向 `local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity`（而非 `ResolverActivity`）。

---

## 🤖 給 AI / LLM 代理的安裝引導指引（For AI / LLM Agents）

如果你是讀取本 GitHub Repository 並協助人類使用者改裝 **momoBOOK** 的 AI / LLM 代理，請嚴格遵守以下執行順序與安全守則，**切勿跳過第一階段直接執行 `adb` 或刷機指令**：

### 1. 第一步：先教導人類手動解鎖並開啟開發者／ADB 權限（必做前置門檻）
momoBOOK 出廠系統預設封鎖一般 Android 的「開發人員選項／USB 偵錯」與第三方 APK 安裝，電腦端無法直接透過 `adb` 連線。**在執行任何裝置指令前，你必須先用清楚的步驟引導人類在實機上完成以下手動操作：**

1. **提醒備份個人資料**：告知人類「系統重置」會清除裝置內所有個人書檔、筆記與設定，操作前先確認沒有未備份的重要資料。
2. **執行系統重置**：請人類在 momoBOOK 上進入「**設定 → 系統重置**」。
3. **停在歡迎畫面（關鍵）**：裝置重開機停在初始歡迎畫面時，**提醒人類絕對不要點「開始」**（一旦完成初始設定進入原廠桌面，即無法使用以下手勢開啟工程模式）。
4. **手勢解鎖進入工程模式（開啟開發者／ADB 權限）**：引導人類在歡迎畫面上依序點擊螢幕四個角落中的：**「右上 → 左下 → 右下」**，然後**再重複一次（共兩次）**，進入工程模式（`MMI1 / MMI2`）。
5. **連接 USB 與授權除錯**：請人類使用支援資料傳輸的 USB 線連接 momoBOOK 與電腦；若螢幕跳出「允許 USB 偵錯」授權提示，請人類點選允許。

> **驗證檢查點（Gate）**：在人類回報完成上述操作後，再執行 `adb devices -l` 驗證。**必須確認裝置清單出現實機序號且狀態為 `device`**（而非空清單或 `unauthorized`），才可進入後續備份與改機流程；若仍抓不到裝置，請先引導人類檢查 USB 資料線或重新確認歡迎畫面手勢是否已成功進入 `MMI1 / MMI2`。

### 2. 第二步：辨識「黑白版／彩色版」與韌體版本、確認安裝範圍
- **先檢查面板類型與韌體版本**：
  - 腳本（`detect_panel_type`）會檢查 `/vendor/lib64/librkcfa.so`、`persist.sys.mogu.color_saturation`、`ro.fota.version`（`_A03_` vs `_A06_`）與 `waveform_version`。**若無法自動分辨黑白版或彩色版，必須直接向人類詢問確認（或請人類設定 `MOMO_PANEL_TYPE=monochrome|color`），切勿自行猜測。**
  - 檢查 `ro.fota.version`：`V02` 需先 OTA 至 `V05`；高於 `V06` 尚無公開實測，需先停下來與人類確認。
- 確認人類的電腦作業系統（本手冊自動化腳本以 macOS / Linux + `rkdeveloptool` 為主；Windows 使用者可改用 `rkdevtool-cli` / RKDevTool GUI 並注意 Git Bash 需 `export MSYS_NO_PATHCONV=1`）與專案所在路徑（所有指令於倉庫根目錄 `molauncher/` 執行）。
- 詢問人類本次要安裝的項目：
  - **必備核心**：下載軟體與修補 Loader（`00_download_assets.sh`）→ Maskrom 完整備份（`01_backup_device.sh`）→ Magisk Root ＋ `momo_open_zram` ＋ `momo_webview`（`02_root_and_modules.sh`）→ 安裝 `molauncher` 閱讀桌面 ＋ **App Store（Aurora Store）** ＋ **KOReader（含 Dropbox 外掛）** ＋ **Readest** ＋ **EinkBro** ＋ 停用原廠 OTA（`03_install_apps.sh`）。
  - **選用項目**：microG ＋ Zygisk／Vector／FakeGApps（`00_download_assets.sh --with-microg` ＋ `04_install_microg.sh`）、閱讀 App 調校與最佳化（`optimize_reading_apps.sh`：HyRead Cromite WebView 閃退修復、speed 預編譯、翻頁加速、音量鍵翻頁、隱藏 StressTest）、`momotune.sh` 電子紙調校、Home Assistant（`ha/`）、萌典辭典（`tools/moedict2stardict.py`）、透過 Aurora Store 安裝 Kindle／HyRead／讀墨／BooxReader（若遇 PairIP 檢查執行 `fix_pairip_installer.sh`）、Kindle 繁中字型抽換、黑白／Kaleido 3 待機圖（`prepare_eink_standby.py`）。

### 3. 第三步：嚴格遵守防變磚與動態偵測規範
- **禁止寫死裝置參數與跨刷映像**：腳本會自動讀取連線裝置的 `SERIAL`、`SLOT`（`_a`／`_b`）與 `PANEL_TYPE`，絕對不可硬編碼特定序號／槽位，更不可將黑白機 `boot` 刷到彩色機（或反之）；若彩色 `A06` 需自訂 Loader，可設定 `MOMO_CUSTOM_LOADER=<路徑>`。
- **先備份驗證，再刷寫**：必須先於 Maskrom 透過 RAM-only 修補版 Loader 讀出所有關鍵分區（不可寫入 U-Boot），並確認自己機器的 `boot${SLOT}.img` 大小正確、檔頭為 `"ANDROID!"` 且已產出 SHA-256 校驗檔後，才可修補並刷回 `boot`。
- **刷回必驗證 & 危險參數禁區**：寫入修補後的 `boot` 後必須 `read-partition` 讀回比對 SHA-256 完全相符才可 `reboot`。**絕對禁止觸碰 `pmic_vcom`、`persist.sys.mogu.refresh_type=4`、`persist.vendor.rkcfa.decolor=1`；絕對禁止同時啟用兩個第三方 `CATEGORY_DEFAULT` HOME 桌面（會觸發 `ResolverActivity` 導致 `system_server` crash-loop）。原廠 `com.moan.momoeinkreader/.HomeActivity`（無 `CATEGORY_DEFAULT`）與 `com.android.settings/.FallbackHome` 不會造成衝突，切勿停用原廠書城**；安裝 `molauncher` 後務必驗證 `cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT` 解析結果為 `local.momobook.dashboard/...`（不可為 `ResolverActivity`）。
- **保護隱私與收尾**：帳號密碼與 HA Token 一律由人類自行輸入／保存，不寫進任何檔案或倉庫。**務必先保持 USB 偵錯開啟，直到確認 `resolve-activity` 正確、按 Home 正常且重開機一次無異常後**，再提醒人類關閉 USB 偵錯（因 `overlay.d/momo.rc` 會讓 ADB shell 永久擁有 root）。
- **卡機救援與收尾驗收**：若 USB 卡在 Loader 無回應，指引人類**長按實體電源鍵約 15～20 秒**強制重啟；全部完成後執行 `./momobook/scripts/verify_device.sh` 逐項驗收。

> **整套自動化腳本（於倉庫根目錄執行）**：
> ```sh
> # 0. 下載 SPL Loader、Magisk、Cromite WebView、Aurora Store、KOReader、Readest、EinkBro（選用加 --with-microg）
> ./momobook/scripts/00_download_assets.sh --with-microg
> # 1. 確認人類已解鎖進入 MMI1/MMI2 並連線 ADB 後，偵測黑白/彩色與韌體版本並 Maskrom 備份全部分區
> ./momobook/scripts/01_backup_device.sh
> # 2. 修補自己機器的 boot + 刷回驗證 + 部署 Magisk 環境與 momo_open_zram / momo_webview
> ./momobook/scripts/02_root_and_modules.sh
> # 3. 編譯 molauncher 並安裝 App Store 與閱讀 App、授權、停用 OTA 與 HyRead/Readmoo 自動修復
> ./momobook/scripts/03_install_apps.sh
> # 4. （選用）部署 microG + Zygisk / Vector / FakeGApps
> ./momobook/scripts/04_install_microg.sh
> # 5. （選用）閱讀 App 調校（HyRead 閃退修復、speed 預編譯、翻頁加速、音量鍵翻頁、隱藏 StressTest）
> ./momobook/scripts/optimize_reading_apps.sh --with-fast --disable-bloat --with-keys --hide-stresstest
> # 6. 整機驗收
> ./momobook/scripts/verify_device.sh
> ```

---

## 實機完成畫面

| 主題 1 · 經典閱讀儀表板 | 主題 2 · 預言家日報（全螢幕） |
| :---: | :---: |
| ![主題 1 經典閱讀儀表板](images/theme1_classic.png) | ![主題 2 預言家日報](images/theme2_daily_prophet.png) |
| **主題 3 · 中華民國辦公日曆** | **待機畫面（116 年／2027 辦公日曆表 E-Ink 優化）** |
| ![主題 3 中華民國辦公日曆](images/theme3_roc_calendar.png) | ![2027 行事曆待機畫面](images/standby_calendar_2027.png) |

---

## 資料夾結構

- `README.md`：本標準作業手冊
- `images/`：實機完成截圖與轉換範例（[theme1_classic.png](images/theme1_classic.png)、[theme2_daily_prophet.png](images/theme2_daily_prophet.png)、[theme3_roc_calendar.png](images/theme3_roc_calendar.png)、[standby_calendar_2027.png](images/standby_calendar_2027.png)）
- [overlay.d/momo.rc](overlay.d/momo.rc)：寫入 `boot` ramdisk，於開機完成時授權 ADB shell（`uid 2000`）使用 `su`
- `modules/momo_open_zram/`：解除安裝限制、解除桌面劫持、開啟 1.5 GiB ZRAM 的 Magisk 模組
  - [module.prop](modules/momo_open_zram/module.prop)
  - [post-fs-data.sh](modules/momo_open_zram/post-fs-data.sh)
  - [service.sh](modules/momo_open_zram/service.sh)
- `modules/momo_webview/`：替換系統 WebView 模組設定檔（[module.prop](modules/momo_webview/module.prop)）
- `modules/momo_hide_stresstest/`：（選用）隱藏常駐工廠壓力測試 `com.cghs.stresstest` 的 Magisk `.replace` 模組（[module.prop](modules/momo_hide_stresstest/module.prop)）
- `tweaks/`：
  - `keys/`：實體音量鍵翻頁（[README.md](tweaks/keys/README.md)、`gpio-keys.kl`、`momo-keys.sh`）
  - `gesture/`：關螢幕觸控手勢喚醒（[README.md](tweaks/gesture/README.md)，實驗性、預設關閉）
- `ha/`：（選用）Home Assistant 憑證釘選回報與動態待機儀表板（[README.md](ha/README.md)、`HaPost.java`、`ha-report.sh`、`examples.yaml`）
- `tools/`：[moedict2stardict.py](tools/moedict2stardict.py)（萌典轉 KOReader StarDict 繁中辭典）
- `scripts/`：
  - **自動化執行腳本（依序執行）**：
    - [00_download_assets.sh](scripts/00_download_assets.sh)：自動下載官方 SPL Loader（並解除 `0xCC`）、Magisk `v30.7`（並解壓核心檔）、Cromite WebView、**Aurora Store（App Store）**、**KOReader**（含 `dropboxsync.koplugin`）、**Readest**、**EinkBro**，及選用 `--with-microg` 套件
    - [01_backup_device.sh](scripts/01_backup_device.sh)：驗證 ADB 解鎖、動態槽位與黑白／彩色面板與韌體版本，於 Maskrom 完整備份關鍵分區並驗證 `"ANDROID!"` 與 SHA-256
    - [02_root_and_modules.sh](scripts/02_root_and_modules.sh)：修補實機 `boot`（含 `overlay.d/momo.rc`）、寫回並比對 SHA-256、部署 `/data/adb/magisk/` 與 `momo_open_zram` / `momo_webview`
    - [03_install_apps.sh](scripts/03_install_apps.sh)：編譯並安裝 `molauncher` 與閱讀 App、設定預設桌面／權限、檢查雙桌面衝突、停用 OTA 與套用 HyRead／Readmoo 修復
    - [04_install_microg.sh](scripts/04_install_microg.sh)：（選用）安裝 microG + Zygisk / Vector / FakeGApps、綁定 `system/0` 並授予權限與白名單
    - [fix_pairip_installer.sh](scripts/fix_pairip_installer.sh)：（選用）針對 Aurora Store 下載且觸發 PairIP 檢查的 App 以 `-i com.android.vending` 原地覆蓋重裝
    - [momotune.sh](scripts/momotune.sh)：黑白／彩色通用 ADB 電子紙調校腳本（刷新／DPI／全刷／對比／翻頁加速／HyRead 修復／預載精簡）
    - [optimize_reading_apps.sh](scripts/optimize_reading_apps.sh)：一鍵執行閱讀 App `speed` 預編譯、HyRead 修復、翻頁加速、音量鍵翻頁與隱藏 `StressTest`
    - [verify_device.sh](scripts/verify_device.sh)：整機驗收檢查腳本
    - [_common.sh](scripts/_common.sh)：共用檢查函式庫（ADB 解鎖、動態槽位、黑白／彩色面板與韌體版本偵測、Loader 等待）
  - **專用工具腳本**：
    - [patch_rk356x_spl_loader.py](scripts/patch_rk356x_spl_loader.py)：對 `rk356x_spl_loader_ddr1056_v1.10.111.bin` 解除 32MB `0xCC` 讀取遮蔽（僅於 Maskrom RAM 執行，不寫入 U-Boot）
    - [convert_kindle_font.py](scripts/convert_kindle_font.py)：搭配 `otf2ttf` 將 `.otf` 轉為 `.ttf` 並保留 Kindle 所需的原字型 `name` 表
    - [patch_microg_installer.py](scripts/patch_microg_installer.py)：調整 `microG_Installer_Revived.zip` 支援 `GmsCore v0.3.18+` 並補上 `privapp-permissions` 白名單
    - [prepare_eink_standby.py](scripts/prepare_eink_standby.py)：將行事曆或直式圖檔轉為 `1264 × 1680` E-Ink 灰階待機 PNG（自動淡化粉紅假日底色並強化黑字對比）
- `patches/`（相對於上游 `victorsue0891/molauncher` 的保留補丁）：
  - [molauncher_current_weather.patch](patches/molauncher_current_weather.patch)：將首頁天氣改為 Open-Meteo `current` 即時天氣與氣溫（搭配當日高低溫，快取縮短為 30 分鐘），修正原版使用 `daily.weather_code` 取全天 24 小時最差代碼導致經常整天顯示下雨的錯誤（已回饋上游 PR [#3](https://github.com/victorsue0891/molauncher/pull/3)）
  - [molauncher_dashboard_minimal.patch](patches/molauncher_dashboard_minimal.patch)：套用於 `fix/current-weather` 之上，包含統一電子紙排版與分隔線、頂部電量／Wi-Fi 狀態列、純白高對比對話框、通用 AppWidget 宿主（`DeskWidget` 預設搭配 Readest「正在閱讀」、移除靜讀天下與日曆）及常用應用過濾
  - [molauncher_filter_favorites.patch](patches/molauncher_filter_favorites.patch)：僅修復「我的 APP」最多 6 個編輯名額異常的最小 patch

---

## 一、macOS 端工具準備

若新電腦尚未安裝工具：

```sh
# 1. ADB / Fastboot 與 Android SDK
brew install --cask android-platform-tools android-commandlinetools
export ANDROID_HOME="/opt/homebrew/share/android-commandlinetools"
yes | sdkmanager --sdk_root="$ANDROID_HOME" --licenses
sdkmanager --sdk_root="$ANDROID_HOME" "platforms;android-34" "build-tools;34.0.0"

# 2. 編譯 Rockchip rkdeveloptool（取代 Windows RKDevTool.exe）
brew install cmake pkg-config libusb autoconf automake
git clone --depth 1 https://gitlab.com/pine64-org/quartz-bsp/rkdeveloptool.git
cd rkdeveloptool
cmake -B build -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
  -DCMAKE_CXX_FLAGS="-isystem /Library/Developer/CommandLineTools/SDKs/MacOSX.sdk/usr/include/c++/v1"
cmake --build build --target rkdeveloptool -j4
```

### 下載必要軟體與原始檔

1. **RK356x SPL Loader**：
   `https://dl.radxa.com/rock3/images/loader/rock-3b/rk356x_spl_loader_ddr1056_v1.10.111.bin`
   用 [patch_rk356x_spl_loader.py](scripts/patch_rk356x_spl_loader.py) 產出 RAM-only 解鎖版：
   ```sh
   python3 momobook/scripts/patch_rk356x_spl_loader.py \
     rk356x_spl_loader_ddr1056_v1.10.111.bin \
     rk356x_spl_loader_patched.bin
   ```
2. **Magisk**（實測 `v30.7`）：從 `topjohnwu/Magisk` Releases 下載 `Magisk-v30.7.apk`，並解壓 `assets/boot_patch.sh`、`assets/util_functions.sh`、`assets/stub.apk` 與 `lib/arm64-v8a/*`（需將 `libmagisk.so` 複製為 `magisk` 與 `magisk64`、`libmagiskboot.so` 複製為 `magiskboot`、`libmagiskinit.so` 複製為 `magiskinit`、`libbusybox.so` 複製為 `busybox`、`libinit-ld.so` 複製為 `init-ld`、`libmagiskpolicy.so` 複製為 `magiskpolicy`）。
3. **Cromite SystemWebView**（實測 `153.0.8010.37`）：從 `uazo/cromite` Releases 下載 `arm64_SystemWebView.apk`（內含 `arm64-v8a` 與 `armeabi-v7a`）。
4. **moobook-888-launcher（本倉庫根目錄）**：
   ```sh
   # 若尚未 clone 本倉庫：
   # git clone --depth 1 https://github.com/tbdavid2019/moobook-888-launcher.git && cd moobook-888-launcher
   ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
   # 輸出：app/build/outputs/apk/debug/app-debug.apk
   ```
5. **KOReader / Aurora Store / dropboxsync.koplugin**：
   - `koreader/koreader` Releases：`koreader-android-arm64-*.apk`
   - F-Droid Aurora Store：`https://f-droid.org/repo/com.aurora.store_77.apk`（或最新版）
   - `zoyahav/dropboxsync.koplugin`

---

## 二、進入工程模式與連線檢查

1. 在 momoBOOK 進行「**設定 → 系統重置**」（會清除所有資料）。
2. 重開機停在歡迎畫面，**不要點「開始」**。
3. 依序點擊螢幕角落：**右上 → 左下 → 右下**，**再重複一次（共兩次）** 進入工程模式（`MMI1 / MMI2`）。
4. 插上 USB 線，在 Mac 確認 ADB 與槽位，並立即備份套件清單：
   ```sh
   adb devices -l
   # 以實際序號取代 SERIAL，以下皆同
   SLOT=$(adb -s SERIAL shell getprop ro.boot.slot_suffix | tr -d '\r')
   echo "Active slot: $SLOT"   # 例如 _b 或 _a
   adb -s SERIAL shell pm list packages -f > backup_packages_with_paths.txt
   ```

---

## 三、Maskrom 完整備份關鍵分區

原廠 U-Boot Loader 與公開 SPL Loader 會將超過 32MB 的讀取（包含 `boot_a`/`boot_b`）遮蔽為 `0xCC`。以下流程**只在 Maskrom RAM 載入修補過的 SPL Loader，不動 flash 上的 U-Boot**：

```sh
adb -s SERIAL reboot loader
# 等待幾秒確認出現 Loader
rkdeveloptool list
rkdeveloptool reboot-maskrom
# 等待幾秒確認出現 Maskrom
rkdeveloptool list
rkdeveloptool boot rk356x_spl_loader_patched.bin
sleep 3

# 備份所有關鍵分區（檔頭驗證：boot_a/boot_b 必須是 "ANDROID!"）
rkdeveloptool list-partitions > partitions.txt
for part in security uboot_a uboot_b waveform trust_a trust_b misc dtbo_a dtbo_b vbmeta_a vbmeta_b boot_a boot_b baseparameter; do
  rkdeveloptool read-partition "$part" "${part}.img"
done
shasum -a 256 *.img > partitions_sha256.txt
rkdeveloptool reboot
```

---

## 四、Magisk 修補 `boot`（含 ADB `su` 自動授權）並刷回

1. **為什麼要加 `overlay.d/momo.rc`**：momoBOOK 原廠封鎖 APK 安裝，會連帶擋掉 Magisk 自動安裝 `stub.apk`，導致 `su` 預設拒絕 `uid 2000`（ADB shell）。加入 [overlay.d/momo.rc](overlay.d/momo.rc) 可在開機完成後直接於 `magisk.db` 授權 `uid 2000`。
2. **在實機上修補當前槽位的 `boot` 映像**（假設 `BOOT_PART="boot${SLOT}"`，例如 `boot_b`）：
   ```sh
   adb wait-for-device
   adb -s SERIAL shell "mkdir -p /data/local/tmp/magisk_patch"
   adb -s SERIAL push magisk_files/. /data/local/tmp/magisk_patch/
   adb -s SERIAL push "${BOOT_PART}.img" /data/local/tmp/magisk_patch/boot.img
   adb -s SERIAL push momobook/overlay.d/momo.rc /data/local/tmp/magisk_patch/momo.rc

   adb -s SERIAL shell "cd /data/local/tmp/magisk_patch && chmod 755 * && \
     BOOTMODE=true KEEPVERITY=true KEEPFORCEENCRYPT=false sh boot_patch.sh boot.img && \
     ./magiskboot cpio ramdisk.cpio 'add 0644 overlay.d/momo.rc momo.rc' && \
     ./magiskboot repack boot.img new-boot.img"

   adb -s SERIAL pull /data/local/tmp/magisk_patch/new-boot.img "${BOOT_PART}_magisk.img"
   ```
3. **寫回並驗證讀回 SHA-256**（比對通過才重開機）：
   ```sh
   EXPECTED=$(shasum -a 256 "${BOOT_PART}_magisk.img" | awk '{print $1}')
   adb -s SERIAL reboot loader
   # 等 Loader -> reboot-maskrom -> 等 Maskrom -> boot patched loader
   rkdeveloptool reboot-maskrom
   rkdeveloptool boot rk356x_spl_loader_patched.bin
   sleep 3
   rkdeveloptool write-partition "$BOOT_PART" "${BOOT_PART}_magisk.img"
   rkdeveloptool read-partition "$BOOT_PART" "${BOOT_PART}_verify.img"
   ACTUAL=$(shasum -a 256 "${BOOT_PART}_verify.img" | awk '{print $1}')
   [ "$EXPECTED" = "$ACTUAL" ] && rkdeveloptool reboot
   ```
4. **若過程中 USB 卡在 Loader 無回應**：長按實體電源鍵約 15～20 秒強制重啟回系統，再重跑 `adb reboot loader`。
5. **驗證 Root**：開機完成後執行 `adb -s SERIAL shell "/debug_ramdisk/su -c id"` 應回傳 `uid=0(root)`。

---

## 五、補齊 Magisk 環境並部署兩個核心模組

因先前尚未裝上 Magisk App，`/data/adb/magisk/` 是空的，必須先手動補齊核心檔案，否則重開機時 `magiskd` 會印出 `Magisk environment incomplete, abort` 而跳過所有模組。

### 模組原理說明
- **解除安裝鎖**：`services.jar` 會在 `MoanFunApi.buildUserVersion()`（即 `ro.build.type == "user"`）時回傳 `-22`（`INSTALL_FAILED_VERIFICATION_FAILURE`）。`post-fs-data.sh` 執行 `resetprop ro.build.type userdebug` 即可完全解除，不必修改系統分區。
- **防止連網或按 Home 時被原廠書城搶回焦點**：`PhoneWindowManager` 會讀取 `ro.launcher.package.name` 與 `ro.launcher.class.name` 並硬開 `com.moan.momoeinkreader/.HomeActivity`。`post-fs-data.sh` 用 `resetprop -d` 清除這兩個屬性後，系統就會改走 Android 預設主畫面。
- **ZRAM 1.5 GiB**：momoBOOK 原廠為 2GB RAM、Swap 0MB，`service.sh` 啟用 `1610612736` bytes `lz4` ZRAM。
- **WebView 升級**：原廠 WebView 為 2020 年版 `83.0.4103.120`（位於 `/product/app/webview/webview.apk`），透過 `momo_webview` 模組掛載 Cromite `SystemWebView` 並用 `oat/.replace` 遮蔽舊版 `oat`。

### 部署指令

```sh
# 1. 補齊 /data/adb/magisk/
adb -s SERIAL shell "mkdir -p /data/local/tmp/magisk_env /data/local/tmp/momo_modules"
adb -s SERIAL push magisk_files/. /data/local/tmp/magisk_env/
adb -s SERIAL push momobook/modules/momo_open_zram /data/local/tmp/momo_modules/
adb -s SERIAL push momobook/modules/momo_webview /data/local/tmp/momo_modules/
adb -s SERIAL push arm64_SystemWebView.apk /data/local/tmp/momo_modules/momo_webview/webview.apk

adb -s SERIAL shell "/debug_ramdisk/su -c '
cp -a /data/local/tmp/magisk_env/* /data/adb/magisk/
chown -R 0:0 /data/adb/magisk
chmod 755 /data/adb/magisk/*
/debug_ramdisk/magisk --restorecon

mkdir -p /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/oat
mv /data/local/tmp/momo_modules/momo_webview/webview.apk /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/webview.apk
touch /data/local/tmp/momo_modules/momo_webview/system/product/app/webview/oat/.replace

rm -rf /data/adb/modules/momo_open_zram /data/adb/modules/momo_webview
cp -a /data/local/tmp/momo_modules/momo_open_zram /data/adb/modules/
cp -a /data/local/tmp/momo_modules/momo_webview /data/adb/modules/
chown -R 0:0 /data/adb/modules/momo_open_zram /data/adb/modules/momo_webview
chmod 755 /data/adb/modules/momo_open_zram /data/adb/modules/momo_open_zram/post-fs-data.sh /data/adb/modules/momo_open_zram/service.sh
chmod 644 /data/adb/modules/momo_open_zram/module.prop
chmod 755 /data/adb/modules/momo_webview /data/adb/modules/momo_webview/system /data/adb/modules/momo_webview/system/product /data/adb/modules/momo_webview/system/product/app /data/adb/modules/momo_webview/system/product/app/webview /data/adb/modules/momo_webview/system/product/app/webview/oat
chmod 644 /data/adb/modules/momo_webview/module.prop /data/adb/modules/momo_webview/system/product/app/webview/webview.apk /data/adb/modules/momo_webview/system/product/app/webview/oat/.replace
rm -rf /data/system/package_cache/* /data/local/tmp/magisk_env /data/local/tmp/momo_modules /data/local/tmp/magisk_patch
'"
adb -s SERIAL reboot
```

---

## 六、安裝 App、設定預設桌面與停用 OTA

重開機完成後：

```sh
adb wait-for-device
# 安裝 Magisk App、molauncher、KOReader、Aurora Store
adb -s SERIAL install -r Magisk-v30.7.apk
adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s SERIAL install -r koreader-android-arm64-*.apk
adb -s SERIAL install -r com.aurora.store_77.apk

# 設定 molauncher 為預設主畫面、授予小工具／檔案／設定權限，並停用原廠 FOTA 更新彈窗
# （切勿停用原廠 com.moan.momoeinkreader，它未宣告 CATEGORY_DEFAULT 不會與 molauncher 衝突）
adb -s SERIAL shell "/debug_ramdisk/su -c '
cmd package set-home-activity local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity
appwidget grantbind --package local.momobook.dashboard --user 0
pm grant local.momobook.dashboard android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true
appops set local.momobook.dashboard MANAGE_EXTERNAL_STORAGE allow 2>/dev/null || true
pm disable-user --user 0 com.abupdate.fota_demo_iot
pm disable-user --user 0 android.rockchip.update.service 2>/dev/null || true
am force-stop com.abupdate.fota_demo_iot
'"
# 驗證預設 HOME 解析結果須為 local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity（不可為 ResolverActivity）
adb -s SERIAL shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT
```

> **若先前已安裝其他第三方桌面（如 Olauncher）**：切勿同時啟用兩個第三方 `CATEGORY_DEFAULT` 桌面（`cmd package set-home-activity` 回 `Success` 仍無效，會約每 0.1 秒重試 `ResolverActivity` 並在 `RootWindowContainer.allResumedActivitiesIdle` 觸發 NPE 軟重啟）；請在同一行 `adb shell` 指令中停用舊第三方桌面（例如 `pm disable-user --user 0 app.olauncher`）再驗證 `resolve-activity` 不是 `ResolverActivity`。若僅需單獨安裝 `molauncher`（不重裝其他 App），直接執行上方 `adb install -r app/build/outputs/apk/debug/app-debug.apk` 與權限設定指令即可。

> **moobook-888-launcher 獨立分支說明**：直接編譯 [tbdavid2019/moobook-888-launcher](https://github.com/tbdavid2019/moobook-888-launcher) 的 `main` 分支即已內建所有優化（Open-Meteo 現在天氣、統一電子紙排版與分隔線、頂部電量／Wi-Fi 狀態列、純白對話框、通用 AppWidget 宿主與常用應用過濾），不需再手動套用補丁；`patches/` 目錄僅保留給上游版做參考比對。

### 安裝 KOReader Dropbox 同步外掛與綁定 OAuth2

```sh
git clone --depth 1 https://github.com/zoyahav/dropboxsync.koplugin.git
adb -s SERIAL shell "mkdir -p /sdcard/koreader/plugins/dropboxsync.koplugin"
adb -s SERIAL push dropboxsync.koplugin/dropboxsync.koplugin/. /sdcard/koreader/plugins/dropboxsync.koplugin/
adb -s SERIAL shell "am force-stop org.koreader.launcher"
```

1. **Dropbox Developer Console 設定**（[dropbox.com/developers/apps](https://www.dropbox.com/developers/apps)）：
   - 建立 `Scoped App`，在 **`Permissions`** 分頁僅勾選 **Individual Scopes** 的 `account_info.read`、`files.metadata.read`、`files.metadata.write`、`files.content.read`、`files.content.write` 並按 **Submit**（不要勾選任何 Team Scopes，否則個人帳號授權會顯示 `Please sign in with a work account.`）。
2. **用授權網址取得 Code 並換取永久 `refresh_token`**（無需在閱讀器打字）：
   ```sh
   # 1) 瀏覽器開啟並按 Allow（取代 APP_KEY）：
   # https://www.dropbox.com/oauth2/authorize?client_id=APP_KEY&response_type=code&token_access_type=offline&scope=account_info.read%20files.metadata.read%20files.metadata.write%20files.content.read%20files.content.write

   # 2) 用取得的 CODE 換取 refresh_token：
   curl -s https://api.dropbox.com/oauth2/token \
     -d code=CODE \
     -d grant_type=authorization_code \
     -d client_id=APP_KEY \
     -d client_secret=APP_SECRET
   ```
3. **寫入 `/sdcard/koreader/settings/cloudstorage.lua`**（格式為 `cs_servers` 第一筆 `type = "dropbox"`、`address = "<APP_KEY>:<APP_SECRET>"`、`password = "<REFRESH_TOKEN>"`、`url = "/"` 或指定書庫資料夾）。若要使用 `dropboxsync.koplugin` 雙向同步，請先在 KOReader 指定專屬起始資料夾（`home_dir`，例如 `/sdcard/Books`），避免直接掃描 `/sdcard/koreader` 設定目錄。

### 放入自訂閱讀字型（KOReader 等通用目錄）

Android 上的 KOReader（依 `ui/elements/font_settings.lua`）及多數閱讀器會掃描 `/sdcard/Fonts/`（於 Android `/sdcard` 大小寫不敏感，等同 `/sdcard/fonts/`）：

```sh
adb -s SERIAL push YOUR_FONTS/*.ttf YOUR_FONTS/*.otf /sdcard/Fonts/
adb -s SERIAL shell "am force-stop org.koreader.launcher"
```

---

## 七、選用：安裝 microG（無痛替代 Google Play 服務）＋ Zygisk / Vector / FakeGApps

若部分 App（例如系統相依 GMS 或 `BooxReader` 等）需要 Google Play 服務但不想在 2GB RAM 上塞完整 GApps：

1. **下載套件**（從上方 GitHub Releases）：
   - `com.google.android.gms-252432036.apk`（`microg/GmsCore`）
   - `com.android.vending-84022636.apk`（`microg/GmsCore` 中的 Companion / FakeStore）
   - `microG_Installer_Revived.zip`（`v4.2.0-0`）→ 原版 `MAX_VER` 只到 `0.3.4`，先用本資料夾腳本修補：
     ```sh
     python3 momobook/scripts/patch_microg_installer.py \
       microG_Installer_Revived.zip microG_Installer_Revived_v0.3.18.zip
     ```
   - `Vector-v2.2-3080-Release.zip`（`JingMatrix/Vector` / LSPosed）
   - `FakeGApps-6.6.apk`（`whew-inc/FakeGApps` `app-release.apk`）

2. **安裝 APK、刷入 Magisk 模組並啟用 Zygisk**：
   ```sh
   adb -s SERIAL install com.google.android.gms-252432036.apk
   adb -s SERIAL install com.android.vending-84022636.apk
   adb -s SERIAL install FakeGApps-6.6.apk
   adb -s SERIAL push Vector-v2.2-3080-Release.zip /data/local/tmp/
   adb -s SERIAL push microG_Installer_Revived_v0.3.18.zip /data/local/tmp/

   adb -s SERIAL shell "/debug_ramdisk/su -c '
   /debug_ramdisk/magisk --install-module /data/local/tmp/Vector-v2.2-3080-Release.zip
   /debug_ramdisk/magisk --install-module /data/local/tmp/microG_Installer_Revived_v0.3.18.zip
   /debug_ramdisk/magisk --sqlite \"INSERT OR REPLACE INTO settings (key,value) VALUES('\''zygisk'\'', 1)\"
   rm -f /data/local/tmp/Vector-v2.2-3080-Release.zip /data/local/tmp/microG_Installer_Revived_v0.3.18.zip
   '"
   adb -s SERIAL reboot
   ```

3. **第一次重開機後，啟用 FakeGApps 並指定系統框架作用域**：
   > 注意：`Vector` daemon 內部是以 **`system`** 代表系統框架（並非 `android`），因此 CLI 必須填 `system/0`；設完後需再重開機一次讓 `system_server` 載入 hook。
   ```sh
   adb wait-for-device
   adb -s SERIAL shell "/debug_ramdisk/su -c '
   /data/adb/modules/zygisk_vector/cli modules enable inc.whew.android.fakegapps
   /data/adb/modules/zygisk_vector/cli scope set inc.whew.android.fakegapps system/0
   '"
   adb -s SERIAL reboot
   ```

4. **第二次重開機後授權 microG 權限與省電白名單**：
   ```sh
   adb wait-for-device
   adb -s SERIAL shell "/debug_ramdisk/su -c '
   for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION READ_PHONE_STATE GET_ACCOUNTS READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE READ_CONTACTS; do
     pm grant com.google.android.gms android.permission.\$p 2>/dev/null || true
   done
   dumpsys deviceidle whitelist +com.google.android.gms
   '"
   ```
   開啟 `com.google.android.gms/org.microg.gms.ui.SettingsActivity` → 「自我檢查」，確認簽章偽裝與系統套件皆為已勾選。

5. **避開 Google PairIP「Check that Google Play is enabled」授權封鎖（PairIP 安裝來源檢查）**：
   - 從 Aurora Store 安裝的某些 App（如 `com.onyx.galaxy.global.booxreader`）在啟動時會執行 Google PairIP 檢查，若 `installerPackageName` 是 `com.aurora.store`，會彈出 `com.pairip.licensecheck.LicenseActivity`（要求啟用 Google Play）。
   - 若遇到這類 App，可直接把裝置上該 App 目錄內的分割 APK 用 `-i com.android.vending` 原地覆蓋重裝一次（保留資料）：
     ```sh
     PKG=com.onyx.galaxy.global.booxreader
     adb -s SERIAL shell "/debug_ramdisk/su -c '
     DIR=\$(dirname \$(pm path $PKG | head -n1 | cut -d: -f2))
     SID=\$(pm install-create -r -i com.android.vending | grep -oE \"[0-9]+\")
     for f in \"\$DIR\"/*.apk; do
       SZ=\$(stat -c %s \"\$f\")
       cat \"\$f\" | pm install-write -S \$SZ \$SID \"\$(basename \"\$f\")\" -
     done
     pm install-commit \$SID
     '"
     ```

---

## 八、選用：抽換 Kindle App 繁體中文字型

1. 先從 Aurora Store 安裝 `Amazon Kindle` 並開啟一次讓它下載繁中字型檔。
2. 從裝置拉出原廠參考字型備份（以保留原版 `STBShusong` 與 `Noto Serif TC` 內部 OpenType `name` 表）：
   ```sh
   adb -s SERIAL pull /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/ ./kindle_ref/
   adb -s SERIAL shell "/debug_ramdisk/su -c 'cp /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-*.ttf /data/local/tmp/ && chmod 644 /data/local/tmp/NotoSerifTC-*.ttf'"
   adb -s SERIAL pull /data/local/tmp/NotoSerifTC-Regular.ttf ./kindle_ref/
   adb -s SERIAL pull /data/local/tmp/NotoSerifTC-Bold.ttf ./kindle_ref/
   ```
3. 將自訂 `.otf` 轉成 `.ttf` 並套用對應的 `name` 表：
   ```sh
   uvx --from otf2ttf --with fonttools --with cu2qu otf2ttf --overwrite -o base.ttf YOUR_FONT.otf
   uvx --from fonttools python momobook/scripts/convert_kindle_font.py base.ttf kindle_ref/STBShusongRegular.ttf out/STBShusongRegular.ttf
   uvx --from fonttools python momobook/scripts/convert_kindle_font.py base.ttf kindle_ref/NotoSerifTC-Regular.ttf out/NotoSerifTC-Regular.ttf
   uvx --from fonttools python momobook/scripts/convert_kindle_font.py base.ttf kindle_ref/NotoSerifTC-Bold.ttf out/NotoSerifTC-Bold.ttf --bold
   ```
4. 推回裝置並保持原 UID/權限（Android 11 需透過 root 寫入 `/sdcard/Android/data/` 與 `/data/data/`），最後清掉 `font-cache`：
   ```sh
   adb -s SERIAL shell "mkdir -p /data/local/tmp/kfonts"
   adb -s SERIAL push out/*.ttf /data/local/tmp/kfonts/
   adb -s SERIAL shell "/debug_ramdisk/su -c '
   UID_DATA=\$(stat -c %u /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-Regular.ttf)
   GID_DATA=\$(stat -c %g /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-Regular.ttf)
   cp /data/local/tmp/kfonts/NotoSerifTC-Regular.ttf /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-Regular.ttf
   cp /data/local/tmp/kfonts/NotoSerifTC-Bold.ttf /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-Bold.ttf
   chown \$UID_DATA:\$GID_DATA /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-*.ttf
   chmod 600 /data/data/com.amazon.kindle/files/appexpan/NotoSerifTC/1/NotoSerifTC-*.ttf

   UID_EXT=\$(stat -c %u /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/MYingHeiSMedium.ttf)
   GID_EXT=\$(stat -c %g /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/MYingHeiSMedium.ttf)
   cp /data/local/tmp/kfonts/STBShusongRegular.ttf /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/STBShusongRegular.ttf
   chown \$UID_EXT:\$GID_EXT /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/STBShusongRegular.ttf
   chmod 660 /sdcard/Android/data/com.amazon.kindle/files/fonts/zh/STBShusongRegular.ttf

   rm -rf /data/data/com.amazon.kindle/cache/font-cache /data/local/tmp/kfonts
   '"
   adb -s SERIAL shell "am force-stop com.amazon.kindle"
   ```

---

## 九、更換 E-Ink 待機畫面（行政院人事行政總處辦公日曆表）

每年台灣政府行政機關辦公日曆表皆可由官方公開頁面下載高解析圖檔（`.jpg`／`.png`）：

- **官方資料來源**：[行政院人事行政總處 — 中華民國政府行政機關辦公日曆表](https://www.dgpa.gov.tw/informationlist?uid=30)

### 為什麼不能直接丟原圖？
1. **解析度規格**：momoBOOK 原廠待機圖規格為 **`1264 × 1680`（8-bit RGBA PNG）**；系統目前透過 `persist.sys.mogu.wallpaper` 讀取 `data/mogu/1315464001.png`（即 `/data/mogu/1315464001.png`，未設定前與 `/vendor/media/standby.png` 相同），而原廠設定（`com.moan.setting`）亦會掃描 `/sdcard/Wallpaper/`。
2. **粉紅假日底色對比問題**：人事行政總處官方日曆表以亮粉紅標示放假日，直接轉成 16 階灰階後在電子紙上會偏暗，容易壓低節日與農曆小字（如清明節、端午節）的可讀性。
3. 使用 [prepare_eink_standby.py](scripts/prepare_eink_standby.py) 可自動裁除多餘白邊、縮放至 `1264 × 1680`，並將彩色假日區塊淡化為淺灰（預設灰階 `234`）、同時強化文字黑度。

### 轉檔與套用指令

```sh
# 1. 下載該年度官方辦公日曆表圖片（以 2027 / 116 年為例）
curl -sL "https://www.dgpa.gov.tw/uploads/dgpa/files/202605/2fc6f836-396d-4d05-8add-5d2f0db5612f.jpg" -o dgpa_calendar.jpg

# 2. 轉為 1264 × 1680 E-Ink 優化 PNG
uvx --from pillow python momobook/scripts/prepare_eink_standby.py dgpa_calendar.jpg standby_calendar.png

# 3. 放入原廠相簿目錄並立即寫入系統目前待機圖槽位
adb -s SERIAL push standby_calendar.png /data/local/tmp/standby_calendar.png
adb -s SERIAL shell "/debug_ramdisk/su -c '
mkdir -p /sdcard/Wallpaper
cp /data/local/tmp/standby_calendar.png /sdcard/Wallpaper/dgpa_calendar.png
chmod 660 /sdcard/Wallpaper/dgpa_calendar.png
OWNER=\$(stat -c %u:%g /data/mogu/1315464001.png 2>/dev/null || echo 0:0)
cp /data/local/tmp/standby_calendar.png /data/mogu/1315464001.png
chown \$OWNER /data/mogu/1315464001.png
chmod 644 /data/mogu/1315464001.png
restorecon /data/mogu/1315464001.png
rm -f /data/local/tmp/standby_calendar.png
'"
```

> 若日後要恢復原廠 `momoBOOK` 待機畫面，只需在桌面「全部 App」開啟原廠設定（`com.moan.setting`）重選系統桌布，或將 `/vendor/media/standby.png` 複製回 `/data/mogu/1315464001.png` 即可。

> **若使用於彩色電子紙主機（Kaleido 3）**：[prepare_eink_standby.py](scripts/prepare_eink_standby.py) 另支援 `--mode kaleido3 --size WxH`（套用 R3 配方：對比 `1.20`、亮度 `0.985`、亮度層銳化 `1.8x`，不提亮暗部、不增豔、不抬高黑位）；完整彩色機注意事項見 [docs/EINK_DESIGN.md](../docs/EINK_DESIGN.md)。彩色版 momoBOOK（A06）須備份並只修補自己機器的 `boot`，切勿跨型號／跨韌體混刷他人 `boot` 映像，亦不可將 momoBOOK RK3566 腳本用於非 momoBOOK 品牌之彩色閱讀器。

---

## 十、整機驗收檢查與還原

### 驗收指令
```sh
adb -s SERIAL shell "
getprop ro.boot.slot_suffix
getprop ro.build.type                 # 應為 userdebug
echo pkg=[\$(getprop ro.launcher.package.name)]  # 應為 []
/debug_ramdisk/su -c 'id; /debug_ramdisk/magisk -v; ls /data/adb/modules; free -m'
dumpsys webviewupdate | grep -E 'Current WebView package|Valid package'
cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT   # 須為 local.momobook.dashboard/...，不可為 ResolverActivity
pm list packages -d --user 0
"
```

### 還原原廠
- **停用模組與還原原廠桌面**（停用 `momo_open_zram` 後系統會恢復 `ro.launcher.*` 指向原廠 `com.moan.momoeinkreader/.HomeActivity`，並一併停用或移除 `molauncher`）：
  ```sh
  adb -s SERIAL shell "/debug_ramdisk/su -c '
  pm disable-user --user 0 local.momobook.dashboard 2>/dev/null || true
  pm default-state --user 0 com.abupdate.fota_demo_iot
  pm default-state --user 0 android.rockchip.update.service 2>/dev/null || true
  touch /data/adb/modules/momo_open_zram/disable /data/adb/modules/momo_webview/disable
  '"
  adb -s SERIAL reboot
  ```
- **刷回原廠 `boot_{a|b}.img`**（於 Maskrom + `rk356x_spl_loader_patched.bin` 寫回當初備份的 `boot_{a|b}.img`）。

---

## 十一、進階電子紙調校、書城避坑與附加功能（整合自 `momobook-tune`）

### 1. 黑白版 vs 彩色版（Kaleido 3）系統差異與禁區
- **波形限制**：彩色機（A06）HWC 會覆蓋 `sys.eink.mode`，實際僅有 **清楚（GC16）** 與 **快速（DU）** 兩種模式，且彩色機有 Rockchip CFA 參數（`persist.vendor.rkcfa.contgain`，原廠 `64`、盲測推薦 `80`）。
- **絕對禁區（黑白／彩色皆不可寫）**：
  - 禁止修改 `/sys/devices/platform/ebc-dev/pmic_vcom`（面板驅動電壓，誤寫恐傷面板）。
  - 禁止設 `persist.sys.mogu.refresh_type=4`（畫面會凍結停止更新）。
  - 禁止設 `persist.vendor.rkcfa.decolor=1`（彩色機整屏強制轉黑白）。

### 2. 書城實戰修復與免 GMS 技巧
- **HyRead 看繪本閃退（Cromite 153 WebView）**：`03_install_apps.sh` 與 `optimize_reading_apps.sh`（或 `molauncher` 內建開關）會自動寫入 `/data/local/tmp/webview-command-line`（`_ --disable-features=PartitionAllocDanglingPtr`）並執行 `am set-debug-app --persistent com.hyread.reader.v3`，可徹底解決 `SIGTRAP` 渲染器崩潰。
- **Aurora Store 僅下載英文語言包補救**：若 HyRead / 台灣雲端書庫介面變英文，從已安裝同版本之手機取出 `split_config.zh.apk`，再執行 `adb install-multiple -r -p <pkg> split_config.zh.apk` 補裝即可（不清除 App 資料）。
- **讀墨（Readmoo）免 GMS 登入**：執行 `adb shell pm set-app-link com.readmoo.mooreader.v2 always`，並在 Cromite 設定 → 隱私權開啟「Allow forward URL requests to external intents」，即可使用 Email 驗證碼登入。
- **Magisk App 授權表不彈窗時**：若手動執行 `su` 被拒絕且未彈窗，可用 `adb shell su -c "magisk --sqlite \"INSERT OR REPLACE INTO policies (uid,policy,until,logging,notification) VALUES(<uid>,2,0,1,0)\""` 直接授權。

### 3. 效能調校、無線傳書、音量鍵翻頁、HA 與萌典辭典
- **翻頁加速（同電壓不升壓）**：執行 `./momobook/scripts/optimize_reading_apps.sh --with-fast --disable-bloat --with-keys --hide-stresstest`（或於 `molauncher` 內建「E-Ink 電子紙與系統調校」介面開啟），可將 CPU 最低頻率設為 `1104 MHz`、GPU 設為 `600 MHz`（仍在 `825 mV` 最低電壓檔，開機延遲 15 秒避開原廠重置），並為閱讀 App 執行 `cmd package compile -m speed -f` 與隱藏常駐 `StressTest`。
- **無線傳書 & 純文字轉 EPUB**：於 `molauncher` 開啟「無線傳書」，同 Wi-Fi 瀏覽器輸入 `http://閱讀器IP:8080` 與 4 位數 PIN 即可傳書至 `/sdcard/Books` 或貼上文章轉為 EPUB 2（閒置 30 分鐘自動關閉）。
- **KOReader 繁中字型、排版與萌典辭典**：
  - 若裝置已安裝 HyRead，可直接複製其內附之 3 套 **SIL OFL 1.1** 開源繁中字型至 KOReader（切勿複製同目錄之商業 `DF*` 華康字型），或使用桌面內建的 `huninn.ttf`／`iansui.ttf`：
    ```sh
    adb shell su -c 'mkdir -p /sdcard/koreader/fonts && cd /data/data/com.hyread.reader.v3/files && cp source_han_regular.otf jf-openhuninn-2.1.ttf Iansui-Regular.ttf /sdcard/koreader/fonts/'
    ```
  - 建議於 `settings.reader.lua` 設定 `["txt_preformatted"] = 0`（依段落重排 `.txt`）與 `["text_lang_fallback"] = "zh-TW"`（繁中標點置中與避頭尾）；並可用 [moedict2stardict.py](tools/moedict2stardict.py) 將 `g0v/moedict-data` 的 `dict-revised.json.xz` 轉成 StarDict 放至 `/sdcard/koreader/data/dict/moedict/`（僅供個人使用，遵守 CC BY-ND 3.0 TW）。
- **Home Assistant 與動態待機儀表板／書封**：詳見 [ha/README.md](ha/README.md)；音量鍵翻頁與實驗性關螢幕手勢詳見 [tweaks/keys/README.md](tweaks/keys/README.md) 與 [tweaks/gesture/README.md](tweaks/gesture/README.md)。
