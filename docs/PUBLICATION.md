# 公開內容範圍

此倉庫公開可獨立建置的 `moobook-888-launcher` 閱讀桌面原始碼、測試工具、以及 `momobook/` 目錄下的開放式改機標準手冊、可重複使用腳本（Python / Shell）、Magisk 模組腳本、`overlay.d` 設定檔與實機完成截圖。

未收錄（亦由 `.gitignore` 排除）：

- 原廠或修改過的 `boot`、`uboot`、`vbmeta`、`super` 等大型二進位韌體與分割區備份（`*.img`、`*.bin`）。
- 第三方／原廠／付費 APK 或 ZIP 安裝包（Magisk、Cromite WebView、KOReader、Aurora Store、microG、Vector、FakeGApps 等均請依手冊指引由各自官方 GitHub / F-Droid 來源下載）。
- 個人裝置序號、Dropbox／Google 帳號權杖（`token`、`secret`）、簽章私鑰、私人閱讀書庫或個人行事曆內容。

提交前請檢查暫存內容與 Git 歷史，切勿將個人 `*.img` / `*.bin` 備份或憑證加入版本控制。
