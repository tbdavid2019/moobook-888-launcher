# 一般設定與使用說明

若裝置尚未解鎖／開放第三方 APK 安裝（例如全新或原廠狀態的 **momoBOOK**），請先依照 **[momobook/README.md](../momobook/README.md)** 的完整步驟完成進入工程模式（`MMI1 / MMI2`）、Maskrom 備份與 Magisk 模組部署。

以下為已開放系統環境下的桌面安裝與常用設定：

## 安裝與設為預設主畫面

先依根目錄 [README.md](../README.md) 編譯 APK（或於 momoBOOK 改機流程第六節執行）：

```sh
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell appwidget grantbind --package local.momobook.dashboard --user 0
```

若使用已解除 `ro.launcher.package.name` 劫持的 momoBOOK 環境，可透過 Root 權限直接指定預設桌面：

```sh
adb shell "/debug_ramdisk/su -c 'cmd package set-home-activity local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity'"
```

一般 Android 裝置亦可至「設定 → 應用程式 → 預設應用程式 → 主畫面」選擇「閱讀桌面」。

## 桌面小工具（`DeskWidget`）

1. 本分支已將上游寫死的靜讀天下小工具改為通用 Android AppWidget 宿主。
2. 於桌面小工具區塊點擊選取已安裝閱讀器提供的桌面小工具（例如 **Readest** 的 `Currently Reading` / `Bookshelf`），系統會自動將封面轉為高對比灰階呈現。
3. 若系統提示無綁定權限，請確認已執行 `adb shell appwidget grantbind --package local.momobook.dashboard --user 0`。

## `888theme` 主題切換與版面操作

- **切換首頁主題**：在主題 1／主題 3 點擊頂部列「**主題**」，或在主題 2 點擊左下角「**⚙ 桌面設定**」，即可切換：
  1. **主題 1 · 經典閱讀儀表板**（預設）
  2. **主題 2 · 預言家日報**：預設全螢幕隱藏上方系統時間列與導覽條（從頂端下滑可暫時叫出通知欄）；長按 3×3 九宮格任一格可自訂顯示名稱、魔法副標題、替換 16 款線條圖示或調整順序。
  3. **主題 3 · 中華民國辦公日曆**：支援月曆翻頁、查看休假／補班標示與底部常用 App 快速啟動。
- **全螢幕切換**：在「888theme 桌面主題設定」內可針對目前主題單獨開關「全螢幕隱藏系統時間列」。

## 天氣、行事曆、時區與常用 App

- **即時天氣與備援**：點擊城市名稱可搜尋並切換城市，使用 Open-Meteo `current` 即時天氣與當日高低溫（快取 30 分鐘），主服務失敗時自動切換至 `wttr.in` 備援。
- **中華民國辦公日曆**：前景自動下載並快取整年假日／補班資料（30 天有效），於主題 1／2 顯示休假或下一國定假日倒數，並驅動主題 3 月曆視圖。
- **時區捷徑**：點擊時區或預言家日報時鐘框可直接開啟系統「日期與時間」設定頁。
- **常用 App**：主題 1 支援最多 9 個、主題 2（3×3 九宮格）支援最多 9 個、主題 3（Quick Dock）固定顯示前 6 個（皆含「全部 App」等內建捷徑），於「全部 App」分頁支援搜尋、排序、長按編輯與灰階／原色圖示切換。
- **待機背景圖庫**：於「888theme 桌面主題設定」開啟「待機背景圖庫」，內建兩張 E-Ink 夕陽待機圖，可隨時點擊「抓 Bing 每日圖」或「抓隨機圖」擴充圖庫並一鍵設為待機背景；電腦端亦可用 `python3 momobook/scripts/fetch_standby_gallery.py bing`／`random`／`push` 批次抓圖與推送。
