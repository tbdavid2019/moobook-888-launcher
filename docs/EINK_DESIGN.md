# momoBOOK 電子紙桌面設計與字型最佳實踐（E-Ink Best Practices）

本文件整理在實機 **momoBOOK（Moaan EPD108 / RK3566 / 1264×1680 / 300dpi / Android 11）** 上實測與除錯後確認的設計準則。後續開發或 AI 代理修改任何 UI 時，應直接遵守以下規範。

---

## 1. 為什麼在 300dpi E-Ink 上小字容易「模糊、怪怪的」？

1. **系統 CJK 襯線字型缺字重（`/system/etc/fonts.xml` 實機限制）**
   - `momoBOOK` 系統內建的英文襯線體（`NotoSerif-*.ttf`）齊備 `Regular`、`Bold`、`Italic`、`BoldItalic` 四種真實字重，但繁體中文襯線體 **`NotoSerifCJK-Regular.ttc` 只有單一 `weight=400`**，既無粗體也沒有斜體。
   - 若對包含繁體中文的文字套用 `FontFamily.Serif` ＋ `FontWeight.Medium/SemiBold/Bold` 或 `FontStyle.Italic`，Android Skia 會對原本橫細豎粗的明體執行**強制合成粗體／假傾斜**，在 16 灰階電子紙上會立即產生筆畫斷裂與鋸齒毛邊感。
   - **實務準則**：
     - 純英文／數字的報刊識別（例如 `THE DAILY PROPHET`、`20:38`、`WINTER EDITION`、`DEC 17`）可使用 `FontFamily.Serif`。
     - **任何包含繁體中文的 UI 文字，禁止使用系統 `FontFamily.Serif` 或 `FontStyle.Italic`**；預設改用清晰等寬的 `FontFamily.Default`（`NotoSansCJK`），或使用專案內建的可選開源中文字型。

2. **灰階字色（`#444444` / `#555555`）會觸發 E-Ink 半色調網點抖動（Halftone Dithering）**
   - 在電子紙面板上對小字使用 `#444444`、`Color.DarkGray` 等中間灰階，顯示控制器會在筆畫周圍與內部打入灰階網點，肉眼看起來會變成「模糊有雜訊、不夠銳利」。
   - **實務準則**：文字前景色統一使用 **純黑 `Color.Black`（`#000000`）** 與 **近黑 `Color(0xFF1A1A1A)`**，改以字級大小與留白建立階層，不依賴灰階降對比。

3. **字體級距下限（嚴禁 `12.sp` 以下小字）**
   - 在 7 吋 `300dpi`（`1sp ≈ 1.875px`）閱讀器上，`12.sp` 僅約 `22.5px`（物理高度不到 2mm），與 `20.sp–25.sp` 主標落差過大，一臂閱讀距離下極吃力。
   - **實務準則**：
     - 全專案 UI 文字下限為 **`>= 13.sp–14.sp`**（輔助說明／副標題／農曆／氣象資料列建議 `13.5.sp–14.5.sp`），絕對避免出現 `10.sp–12.sp` 微字。
     - **全螢幕字級比例協調**：頁面主標／溫度（`24–26.sp`）＞ 區塊標題（`17.sp`）＞ 3 欄常用 App 卡片標題（**`16.sp`**，2 欄或加高卡 `18.sp`，緊湊模式 `15.5.sp`）＞ 輔助／標籤文字（`13.5–14.5.sp`），避免 `20.sp` App 字體大過區塊標題或與長名稱縮字後大小不一。
     - 搭配 `AutoFitSingleLineText`（於 `hasVisualOverflow` 時逐步微縮至不低於 `13.5.sp` 後才顯示省略號）。

---

## 2. 內建英數字型（JetBrains Mono）＋ 可選開源中文字型（SIL OFL 1.1）

為解決 Android 原生英文 Roboto／襯線在電子紙觀感平庸或過細的問題，並同時提供多款清晰的繁體中文閱讀字體，專案透過 `Typeface.CustomFallbackBuilder`（API 29+）與 Compose `FontFamily` 將 **JetBrains Mono**（負責英文字母與數字）配對以下三組中文選項（於 [`Theme.kt`](../app/src/main/java/com/saranomy/nolauncher/Theme.kt) 統一提供，並將真實 TTF 權重直接對應，避免合成假粗體）：

| 選項 ID | 名稱 | 英數配對 | 中文來源與授權 | 特色 |
| --- | --- | --- | --- | --- |
| `system` | 系統黑體＋JetBrains Mono（預設） | `JetBrains Mono v2.304`（Regular/Medium/SemiBold/Bold，SIL OFL 1.1） | Android ROM 內建 `NotoSansCJK` | 英文／數字幾何俐落，中文等寬清晰 |
| `huninn` | 粉圓圓體＋JetBrains Mono | `JetBrains Mono v2.304` | [justfont / open-huninn-font v2.1](https://github.com/justfont/open-huninn-font)（SIL OFL 1.1） | 台灣常用漢字優化圓體，筆畫厚實不易斷筆 |
| `iansui` | 芫荽手寫風＋JetBrains Mono | `JetBrains Mono v2.304` | [ButTaiwan / iansui v1.020](https://github.com/ButTaiwan/iansui)（SIL OFL 1.1） | 溫潤硬筆楷書／類翩翩體手寫風，筆觸清晰 |

使用者可在桌面頂部 **「主題」→「介面字體（E-Ink 閱讀最佳化）」** 即時切換，並同步套用於主題 1／2／3 與「全部 App」。

---

## 3. E-Ink 版面配置與互動規範

- **去閃爍點擊態**：卡片與按鈕關閉 Material 水波紋（`indication = null`），避免電子墨水局部閃爍殘影。
- **主題 1（3×3 最多 9 格）免捲動計算**：
  - `momoBOOK` 扣除狀態列與邊距後可用視窗約 `846dp`。
  - 未綁定小工具或常用數 `<= 6` 時卡片維持 `128.dp`；當 **已綁定系統小工具（`176.dp`）且常用應用 > 6 個（最多 9 個）** 時，自動調整卡片高為 `104.dp`（字級 `18.sp`），確保整頁 **一屏完整顯示不觸發捲動**。
- **主題 3 共用限制**：月曆下方橫排 Quick Dock 嚴格取前 `6` 個（`.take(6)`），以免擠壓 7 欄月曆格子。
- **靜態高對比框線與捲軸**：對話框統一使用 `EInkDialogFrame`（`2.dp` 純黑外框），長列表必搭配 `einkVerticalScrollbar` / `einkLazyListScrollbar`（純黑捲軸軌道指示器）與底部滑動提示，不可僅依賴無邊框的 Android 陰影彈窗或隱藏捲軸。

---

## 4. 彩色電子紙（Kaleido 3）主機改版與待機圖注意事項（R3 配方）

若人類開發者或 AI 代理將 `moobook-888-launcher` 閱讀桌面應用到 **彩色電子紙主機（例如 Kaleido 3 / Color E-Ink 機型）**，**切勿直接沿用單色版的全灰階管線或底層刷機腳本**，請遵守以下硬體物理限制與 R3 配方：

### 4.1 待機圖「R3 配方」（解決彩色 E-Ink 灰、糊、平）
Kaleido 3 螢幕表層多了一層 RGB 彩色濾光陣列（CFA），先天反射率低、邊緣容易混色發霧。一般直覺的強化手段（暗部提亮、拉高飽和、全域 RGB 銳化）在 CFA 上反而會讓黑底變灰或文字長出紅藍彩邊。經硬體管線逆向定案的 **R3 配方**：

- **對比度（Contrast）**：**`1.20`**
- **亮度（Brightness）**：**`0.985`**（抑制過曝泛白，同時不抬高任何黑階）
- **只銳化亮度層（Luminance-only Sharpening）**：**`1.8x`**（僅在 `YCbCr` / `Lab` 的 `Y` 或 `L*` 亮度通道進行銳化，`Cb` / `Cr` 色度通道完全不動）
- **四大禁令**：
  1. **不要暗部提亮**（No shadow lifting）
  2. **不要增豔／拉高飽和度**（No saturation/vibrance boost）
  3. **不要抬高黑位**（Zero black-level lift，`Y=0` 必須保持為 `0`）
  4. **禁止對 RGB 三通道同步銳化**（會直接在 CFA 子像素上產生彩邊 Color Fringing）
- **成果**：零黑位上浮、零彩邊，線條與圖片質感紮實得像印刷品。

> **給人類直接貼給 AI 的現成 Prompt**：
> `Kaleido 3 待機圖增強：對比 1.20、亮度 0.985、亮度層銳化 1.8x，不要暗部提亮、不要增豔、不要抬高黑位。`

實作腳本已整合至 [`prepare_eink_standby.py`](../momobook/scripts/prepare_eink_standby.py)（使用 `--mode kaleido3` 與目標解析度 `--size WxH`）：

```sh
uvx --from pillow python momobook/scripts/prepare_eink_standby.py --mode kaleido3 --size 1404x1872 input.jpg standby_kaleido3.png
```

### 4.2 改裝「彩色版主機」的四大開發注意事項
1. **區分「彩色版 momoBOOK（A06 / RK3566）」與「其他品牌彩色閱讀器」，絕對禁止跨機／跨韌體混刷 `boot` 映像**：
   - `momobook/` 的 `01_backup_device.sh`、`02_root_and_modules.sh` 與 `momo_open_zram` 支援 **momoBOOK 黑白版（EPD108 A03）** 與 **momoBOOK 彩色版（ME0701-C-N A06 / Kaleido 3）**，但必須一律先備份並只修補「該台實機自己讀出的 `boot_${SLOT}.img`」（`02_root_and_modules.sh` 會核對序號、黑白/彩色、韌體版本與槽位）；**絕不可把單色 A03 的 `boot.img` 或跨韌體版本映像刷進彩色 A06**。
   - 若為**非 momoBOOK 品牌**的其他彩色主機（如 Boox / Kobo / HyRead 等），僅可共用 `app/` 閱讀桌面 APK 與本指南之圖像公式，切忌執行 `momobook/` 底層 RK3566 刷機腳本。
2. **UI 文字與邊框仍須維持 100% 純黑＋純白底（勿改彩色字）**：Kaleido 3 的色彩層解析度約僅黑白亮度層的一半（約 `150ppi` vs `300ppi`）。若將選單字體、框線或分割線改成彩色或 `#444444` 灰階，會立刻落在彩濾點陣上造成糊邊與彩霧；**只有 App 圖示、閱讀小工具書籍封面與待機圖才使用彩色，文字與框線務必保持 `#000000` / `#1A1A1A`**。
3. **圖示與書封保留原色（關閉去色濾鏡）**：
   - 在彩色主機使用主題 1／主題 3 時，於「全部 App → 設定」保持關閉「黑白圖示」；若使用主題 2《預言家日報》，可在 `888theme` 關閉「魔法線條向量圖示」直接呈現原色灰階圖（如移植給純彩色機型，`DailyProphetHome` / `AppItem` / `StandbyGallery.kt` 應移除 `setToSaturation(0f)` 飽和度歸零濾鏡，並將 `StandbyGallery.kt` 轉檔管線切換為 R3 配方而非 `4-bit` 灰階抖動）。
4. **確認目標彩色機型的實際面板解析度與待機檔路徑**：各廠彩色機型尺寸不同（常見 7 吋 `1264×1680`、7.8 吋 `1404×1872`、10.3 吋 `1860×2480` 等），且 `/data/mogu/1315464001.png` 為 momoBOOK 專屬系統路徑，移植時應先用 `adb shell wm size` 與系統鎖屏／相簿路徑確認後再套用。

