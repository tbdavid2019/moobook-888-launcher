// molauncher contributors: added LAN wireless book transfer + text-to-EPUB foreground service (adapted from momobook-tune), 2026-12-19. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class WirelessTransferService : Service() {
    private var server: ServerSocket? = null
    private var clientPool: ExecutorService? = null

    @Volatile
    private var lastUseMs: Long = 0L

    @Volatile
    private var failedPinAttempts: Int = 0

    @Volatile
    private var pinLockedUntilMs: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        val targetDir = resolveBooksDir(this)
        activeDir = targetDir
        pin = String.format(Locale.ROOT, "%04d", SecureRandom().nextInt(10_000))
        val port = findAndBindServerSocket()
        if (port < 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        url = "http://${localWifiIp()}:$port"

        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel("transfer", "無線傳書", NotificationManager.IMPORTANCE_LOW)
        )
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, DashboardActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, "transfer")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("無線傳書 $url")
            .setContentText("驗證碼 $pin · 閒置 30 分鐘自動關閉")
            .setContentIntent(pendingIntent)
            .build()
        startForeground(1001, notif)

        running = true
        failedPinAttempts = 0
        pinLockedUntilMs = 0L
        lastUseMs = System.currentTimeMillis()
        clientPool = Executors.newFixedThreadPool(MAX_CONCURRENT_CLIENTS)
        Thread(::serveLoop, "wireless-transfer").start()
        Thread(::idleWatchLoop, "wireless-transfer-idle").start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { server?.close() }
        server = null
        runCatching { clientPool?.shutdownNow() }
        clientPool = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun findAndBindServerSocket(): Int {
        for (port in 8080..8085) {
            try {
                server = ServerSocket(port)
                return port
            } catch (_: IOException) {
            }
        }
        return -1
    }

    private fun idleWatchLoop() {
        while (running) {
            try {
                Thread.sleep(60_000L)
            } catch (_: InterruptedException) {
                return
            }
            if (System.currentTimeMillis() - lastUseMs > 30 * 60_000L) {
                stopSelf()
                return
            }
        }
    }

    private fun serveLoop() {
        val ss = server ?: return
        try {
            while (running) {
                val client = ss.accept()
                val pool = clientPool
                if (pool == null || pool.isShutdown) {
                    runCatching { client.close() }
                    break
                }
                try {
                    pool.execute { handleClient(client) }
                } catch (_: Throwable) {
                    runCatching { client.close() }
                }
            }
        } catch (_: IOException) {
            if (running) stopSelf()
        }
    }

    private fun checkPinOrReject(out: OutputStream, givenPin: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < pinLockedUntilMs) {
            replyHtml(out, 429, "驗證碼錯誤次數過多，請 60 秒後再試")
            return false
        }
        if (givenPin != pin) {
            val fails = ++failedPinAttempts
            if (fails >= MAX_PIN_ATTEMPTS) {
                pinLockedUntilMs = now + PIN_LOCKOUT_MS
                failedPinAttempts = 0
            }
            replyHtml(out, 403, "驗證碼錯誤")
            return false
        }
        failedPinAttempts = 0
        pinLockedUntilMs = 0L
        return true
    }

    private fun handleClient(sock: Socket) {
        lastUseMs = System.currentTimeMillis()
        val booksDir = resolveBooksDir(this).also { activeDir = it }
        try {
            sock.use { c ->
                c.soTimeout = 60_000
                val input = BufferedInputStream(c.getInputStream(), 65536)
                val out = c.getOutputStream()
                val reqLine = readLineAscii(input) ?: return
                var contentLength = 0L
                var contentType = ""
                while (true) {
                    val header = readLineAscii(input) ?: break
                    if (header.isEmpty()) break
                    val lower = header.lowercase(Locale.ROOT)
                    if (lower.startsWith("content-length:")) {
                        contentLength = header.substring(15).trim().toLongOrNull() ?: 0L
                    } else if (lower.startsWith("content-type:")) {
                        contentType = header.substring(13).trim()
                    }
                }
                val parts = reqLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val pathAndQuery = parts[1]
                val query = pathAndQuery.substringAfter('?', "")
                val givenPin = queryParam(query, "pin")

                if (method == "GET" && pathAndQuery.startsWith("/standby-preview.png")) {
                    if (!checkPinOrReject(out, givenPin)) return
                    val panel = DevicePanelPrefs(this).resolveActivePanel()
                    val rendered = synchronized(RootTweaks.standbyLock) {
                        runCatching { ReadingStandbyRenderer.render(this, panel) }.getOrNull()
                    }
                    if (rendered == null || !rendered.isFile) {
                        replyHtml(out, 500, "無法產生預覽圖")
                        return
                    }
                    val bytes = rendered.readBytes()
                    sendBytes(out, 200, "image/png", bytes)
                    return
                }

                if (method == "POST" && (pathAndQuery.startsWith("/text") || pathAndQuery.startsWith("/delete") || pathAndQuery.startsWith("/standby-card") || pathAndQuery.startsWith("/rss"))) {
                    if (!checkPinOrReject(out, givenPin)) return
                    val maxBody = contentLength.coerceIn(0L, 2_000_000L).toInt()
                    val form = String(readExact(input, maxBody), StandardCharsets.UTF_8)
                    if (pathAndQuery.startsWith("/delete")) {
                        val name = File(queryParam(form, "name")).name
                        val target = File(booksDir, name)
                        val msg = if (name.isNotEmpty() && target.isFile && target.delete()) {
                            "已刪除：$name"
                        } else {
                            "找不到檔案或權限不足"
                        }
                        replyHtml(out, 200, msg)
                    } else if (pathAndQuery.startsWith("/standby-card")) {
                        val msg = handleStandbyCardPost(form)
                        replyHtml(out, 200, msg)
                    } else if (pathAndQuery.startsWith("/rss")) {
                        val msg = handleRssDigestPost(form, booksDir)
                        replyHtml(out, 200, msg)
                    } else {
                        val text = queryParam(form, "t")
                        if (text.trim().isEmpty()) {
                            replyHtml(out, 400, "沒有內容")
                            return
                        }
                        val firstLine = text.trim().split("\n", limit = 2)[0]
                            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "")
                            .trim()
                            .take(24)
                        booksDir.mkdirs()
                        val title = firstLine.ifEmpty { "筆記" }
                        val dst = uniqueFile(booksDir, "$title.epub")
                        FileOutputStream(dst).use { it.write(EpubMaker.make(title, text)) }
                        replyHtml(out, 200, "已存成：${dst.name}")
                    }
                    return
                }

                if (method == "POST" && pathAndQuery.startsWith("/standby-upload")) {
                    if (!checkPinOrReject(out, givenPin)) return
                    if (contentLength > MAX_STANDBY_IMAGE_BYTES) {
                        replyHtml(out, 413, "待機圖片單次不可超過 24 MB")
                        return
                    }
                    val bIdx = contentType.indexOf("boundary=")
                    if (bIdx < 0) {
                        replyHtml(out, 400, "格式錯誤")
                        return
                    }
                    val boundary = contentType.substring(bIdx + 9).substringBefore(';').replace("\"", "").trim()
                    val ditherMode = MonoDitherMode.resolve(queryParam(query, "dither"))
                    val whiteClip = queryParam(query, "white_clip") != "0"
                    val applyNow = queryParam(query, "apply") == "1"
                    val title = queryParam(query, "title")
                    val savedMsg = handleStandbyImageUpload(input, boundary, title, ditherMode, whiteClip, applyNow)
                    replyHtml(out, 200, savedMsg)
                    return
                }

                if (method == "POST" && pathAndQuery.startsWith("/upload")) {
                    if (!checkPinOrReject(out, givenPin)) return
                    if (contentLength > MAX_UPLOAD_BYTES) {
                        replyHtml(out, 413, "單次上傳不可超過 ${MAX_UPLOAD_BYTES / (1024 * 1024)} MB")
                        return
                    }
                    val usable = booksDir.usableSpace
                    if (usable > 0L && contentLength > usable - MIN_FREE_SPACE_BYTES) {
                        replyHtml(out, 413, "裝置剩餘空間不足")
                        return
                    }
                    val bIdx = contentType.indexOf("boundary=")
                    if (bIdx < 0) {
                        replyHtml(out, 400, "格式錯誤")
                        return
                    }
                    val boundary = contentType.substring(bIdx + 9).substringBefore(';').replace("\"", "").trim()
                    val stripFontCss = queryParam(query, "strip_font") == "1"
                    val saved = receiveMultipart(input, boundary, booksDir, MAX_UPLOAD_BYTES, stripFontCss)
                    replyHtml(out, 200, if (saved.isEmpty()) "沒有收到檔案或超出大小上限" else "已傳到閱讀器：$saved")
                } else {
                    val unlocked = if (givenPin.isNotEmpty()) checkPinOrReject(out, givenPin) else false
                    if (givenPin.isNotEmpty() && !unlocked) return
                    renderHomePage(out, booksDir, showFiles = unlocked, activePin = if (unlocked) givenPin else "")
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun receiveMultipart(
        input: InputStream,
        boundary: String,
        booksDir: File,
        maxTotalBytes: Long,
        stripFontCss: Boolean
    ): String {
        val delim = "\r\n--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        booksDir.mkdirs()
        val saved = StringBuilder()
        var totalWritten = 0L
        readLineAscii(input)
        while (true) {
            var fileName: String? = null
            while (true) {
                val h = readLineAscii(input) ?: break
                if (h.isEmpty()) break
                val idx = h.indexOf("filename=\"")
                if (idx >= 0) {
                    val endIdx = h.indexOf('"', idx + 10)
                    if (endIdx > idx + 10) {
                        fileName = h.substring(idx + 10, endIdx)
                    }
                }
            }
            var outStream: OutputStream? = null
            var tmp: File? = null
            var dst: File? = null
            var committed = false
            try {
                if (!fileName.isNullOrEmpty()) {
                    val safeName = File(fileName.replace('\\', '/')).name.replace(Regex("[\\x00-\\x1f]"), "")
                    if (safeName.isNotEmpty()) {
                        dst = uniqueFile(booksDir, safeName)
                        tmp = File(booksDir, ".${dst.name}.part")
                        outStream = BufferedOutputStream(FileOutputStream(tmp), 65536)
                    }
                }
                val remaining = (maxTotalBytes - totalWritten).coerceAtLeast(0L)
                val result = copyUntilDelimiter(input, delim, outStream, remaining)
                totalWritten += result.bytesWritten
                if (outStream != null && tmp != null && dst != null) {
                    outStream.close()
                    outStream = null
                    if (!result.limitExceeded && tmp.length() > 0 && tmp.renameTo(dst)) {
                        committed = true
                        val stripped = if (stripFontCss && dst.name.endsWith(".epub", ignoreCase = true)) {
                            runCatching { EpubFontStripper.stripFileInPlaceIfNeeded(dst) }.getOrDefault(false)
                        } else false
                        if (saved.isNotEmpty()) saved.append("、")
                        saved.append(dst.name)
                        if (stripped) saved.append(" (已清除內嵌字型)")
                    }
                }
                lastUseMs = System.currentTimeMillis()
                if (result.limitExceeded || !result.hasMore) break
            } finally {
                runCatching { outStream?.close() }
                if (!committed) runCatching { tmp?.delete() }
            }
        }
        return saved.toString()
    }

    private data class CopyResult(val hasMore: Boolean, val bytesWritten: Long, val limitExceeded: Boolean)

    private fun copyUntilDelimiter(input: InputStream, delim: ByteArray, out: OutputStream?, maxBytes: Long): CopyResult {
        val n = delim.size
        var matched = 0
        var written = 0L
        val pend = ByteArray(n)
        while (true) {
            val c = input.read()
            if (c == -1) return CopyResult(hasMore = false, bytesWritten = written, limitExceeded = false)
            if (c == (delim[matched].toInt() and 0xFF)) {
                pend[matched++] = c.toByte()
                if (matched == n) {
                    val a = input.read()
                    val b = input.read()
                    return CopyResult(hasMore = !(a == '-'.code && b == '-'.code), bytesWritten = written, limitExceeded = false)
                }
            } else {
                if (matched > 0) {
                    if (written + matched > maxBytes) {
                        return CopyResult(hasMore = false, bytesWritten = written, limitExceeded = true)
                    }
                    out?.write(pend, 0, matched)
                    written += matched
                    matched = 0
                    if (c == (delim[0].toInt() and 0xFF)) {
                        pend[matched++] = c.toByte()
                        continue
                    }
                }
                if (written + 1 > maxBytes) {
                    return CopyResult(hasMore = false, bytesWritten = written, limitExceeded = true)
                }
                out?.write(c)
                written++
            }
        }
    }

    private fun handleStandbyCardPost(form: String): String {
        val style = queryParam(form, "style").ifBlank { "excerpt" }
        val frame = queryParam(form, "frame").ifBlank { "corners" }
        val quote = queryParam(form, "quote")
        val note = queryParam(form, "note")
        val book = queryParam(form, "book")
        val author = queryParam(form, "author")
        val intention = queryParam(form, "intention")
        val tasks = queryParam(form, "tasks")
        val barcodeType = StandbyBarcodeType.resolve(queryParam(form, "barcode_type"))
        val rawBarcode = queryParam(form, "barcode_value")
        val barcodeVal = if (barcodeType == StandbyBarcodeType.TW_CARRIER) {
            EinkBarcodeEngine.normalizeTwCarrier(rawBarcode)
        } else rawBarcode.trim()
        val audioChannel = queryParam(form, "audio_channel")
        val audioTitle = queryParam(form, "audio_title")
        val applyNow = queryParam(form, "apply") == "1"

        val haPrefs = getSharedPreferences("hacard", MODE_PRIVATE)
        haPrefs.edit()
            .putString("style", if (style == "dashboard") "" else style)
            .putString("excerpt_frame", frame)
            .putString("excerpt_quote", quote)
            .putString("excerpt_note", note)
            .putString("excerpt_book", book)
            .putString("excerpt_author", author)
            .putString("focus_intention", intention)
            .putString("focus_tasks", tasks)
            .putString("audio_channel", audioChannel)
            .putString("audio_title", audioTitle)
            .putString("barcode_type", barcodeType.id)
            .putString("barcode_value", barcodeVal)
            .commit()

        val panel = DevicePanelPrefs(this).resolveActivePanel()
        LocalReadingStats.syncToHaPrefs(this)
        val rendered = synchronized(RootTweaks.standbyLock) {
            runCatching { ReadingStandbyRenderer.render(this, panel) }.getOrNull()
        } ?: return "已儲存待機卡設定，但渲染失敗"

        return if (applyNow) {
            val ok = RootTweaks.publishStandbyFile(rendered, requireDashActive = false, context = this)
            if (ok) "已渲染並套用到待機畫面！" else "已產生預覽，但套用至系統待機失敗（需要 Root 或 SystemUI 廣播權限）"
        } else {
            "已儲存並重新渲染待機卡預覽！"
        }
    }

    private fun handleRssDigestPost(form: String, booksDir: File): String {
        val presetId = queryParam(form, "preset").trim()
        val customUrl = queryParam(form, "rss_url").trim()
        val preset = MorningRssEpubBuilder.PRESET_FEEDS.firstOrNull { it.id == presetId }
        val targetUrl = customUrl.ifEmpty { preset?.url.orEmpty() }
        val feedTitle = if (customUrl.isNotEmpty()) {
            queryParam(form, "rss_title").trim().ifEmpty { "自訂晨報" }
        } else {
            preset?.title ?: "每日晨報"
        }
        if (targetUrl.isEmpty()) return "請選擇預設來源或輸入 RSS 網址"
        val articles = runCatching { MorningRssEpubBuilder.fetchFeedArticles(targetUrl) }.getOrDefault(emptyList())
        if (articles.isEmpty()) return "無法讀取 RSS 內容或目前沒有文章（請確認裝置已連網與網址正確）"
        val today = java.time.LocalDate.now()
        val epubBytes = MorningRssEpubBuilder.buildEpub(feedTitle, articles, today)
        booksDir.mkdirs()
        val safeTitle = feedTitle.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "").take(24).ifEmpty { "晨報" }
        val dst = uniqueFile(booksDir, "[晨報]-$safeTitle-$today.epub")
        FileOutputStream(dst).use { it.write(epubBytes) }
        return "已打包 ${articles.size} 篇文章至 ${dst.name}"
    }

    private fun handleStandbyImageUpload(
        input: InputStream,
        boundary: String,
        title: String,
        ditherMode: MonoDitherMode,
        whiteClip: Boolean,
        applyNow: Boolean
    ): String {
        val delim = "\r\n--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        readLineAscii(input)
        var fileName: String? = null
        while (true) {
            val h = readLineAscii(input) ?: break
            if (h.isEmpty()) break
            val idx = h.indexOf("filename=\"")
            if (idx >= 0) {
                val endIdx = h.indexOf('"', idx + 10)
                if (endIdx > idx + 10) fileName = h.substring(idx + 10, endIdx)
            }
        }
        val baos = ByteArrayOutputStream()
        val res = copyUntilDelimiter(input, delim, baos, MAX_STANDBY_IMAGE_BYTES)
        if (res.limitExceeded || baos.size() == 0) {
            return "沒有收到圖片或圖片超過 24 MB 上限"
        }
        val panel = DevicePanelPrefs(this).resolveActivePanel()
        val repo = StandbyGalleryRepository(this, panelTypeProvider = { panel })
        val itemTitle = title.ifBlank {
            File(fileName.orEmpty().replace('\\', '/')).nameWithoutExtension.ifBlank { "區網傳圖" }
        }
        return runCatching {
            val item = repo.importCustomImage(
                rawBytes = baos.toByteArray(),
                title = itemTitle,
                sourceLabel = "網頁印刷台",
                ditherModeOverride = ditherMode,
                whiteClipOverride = whiteClip
            )
            if (applyNow) {
                val staged = repo.stageFileForItem(item)
                val published = RootTweaks.publishStandbyFile(staged, requireDashActive = false, context = this)
                if (published) "已轉檔並套用「${item.title}」為待機畫面！" else "已加入待機圖庫「${item.title}」（請於圖庫套用或授權 Root）"
            } else {
                "已轉檔並加入待機圖庫：「${item.title}」"
            }
        }.getOrElse { e ->
            "圖片轉檔失敗：${e.message ?: "格式不支援"}"
        }
    }

    private fun renderHomePage(out: OutputStream, booksDir: File, showFiles: Boolean, activePin: String) {
        val listSection = if (showFiles) {
            val listHtml = StringBuilder()
            val files = booksDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
            for (f in files) {
                if (!f.isFile || f.name.startsWith(".")) continue
                val escName = escapeHtml(f.name)
                val attrName = escName.replace("\"", "&quot;")
                listHtml.append("<li>").append(escName)
                    .append(String.format(Locale.ROOT, " <small>(%.1f MB)</small> ", f.length() / 1048576.0))
                    .append("<form method=post style='display:inline' onsubmit=\"if(!confirm('刪除？'))return false;this.action='/delete?pin='+encodeURIComponent(document.getElementById('pin').value)\">")
                    .append("<input type=hidden name=name value=\"").append(attrName).append("\"><button>刪除</button></form></li>")
            }
            "<h2>已經在閱讀器上的檔案</h2><ul>$listHtml</ul>"
        } else {
            "<p><button type=button style='font-size:18px' onclick=\"location.href='/?pin='+encodeURIComponent(document.getElementById('pin').value)\">輸入驗證碼後查看檔案／預覽待機卡</button></p>"
        }
        val haPrefs = getSharedPreferences("hacard", MODE_PRIVATE)
        val curStyle = haPrefs.getString("style", "").orEmpty().ifBlank { "dashboard" }
        val curFrame = haPrefs.getString("excerpt_frame", "corners").orEmpty()
        val curQuote = escapeHtml(haPrefs.getString("excerpt_quote", "").orEmpty())
        val curNote = escapeHtml(haPrefs.getString("excerpt_note", "").orEmpty())
        val curBook = escapeHtml(haPrefs.getString("excerpt_book", "").orEmpty())
        val curAuthor = escapeHtml(haPrefs.getString("excerpt_author", "").orEmpty())
        val curIntention = escapeHtml(haPrefs.getString("focus_intention", "").orEmpty())
        val curTasks = escapeHtml(haPrefs.getString("focus_tasks", "").orEmpty())
        val curAudioChannel = escapeHtml(haPrefs.getString("audio_channel", "").orEmpty())
        val curAudioTitle = escapeHtml(haPrefs.getString("audio_title", "").orEmpty())
        val curBarcodeType = haPrefs.getString("barcode_type", "none").orEmpty()
        val curBarcodeVal = escapeHtml(haPrefs.getString("barcode_value", "").orEmpty())
        val safePinAttr = escapeHtml(activePin).replace("\"", "&quot;")
        val previewSection = if (showFiles) {
            "<h3>即時待機圖預覽</h3><p><img src='/standby-preview.png?pin=$safePinAttr&t=${System.currentTimeMillis()}' style='max-width:260px;border:2px solid #000'></p>"
        } else ""
        val rssOptions = MorningRssEpubBuilder.PRESET_FEEDS.joinToString("") { feed ->
            "<option value='${escapeHtml(feed.id)}'>${escapeHtml(feed.title)}</option>"
        }

        fun sel(expected: String, actual: String) = if (expected == actual) " selected" else ""

        val html = """<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>
<title>momoBOOK 無線傳書 & E-Ink 印刷台</title>
<style>body{font:18px/1.5 sans-serif;margin:1.2em auto;max-width:44em;padding:0 .8em;color:#111}
section{border:2px solid #111;border-radius:8px;padding:1em;margin:1em 0}
input,textarea,select{font-size:17px;padding:.35em;box-sizing:border-box}
button{font-size:18px;padding:.4em 1.1em;cursor:pointer}</style>
<h1>momoBOOK 無線傳書 & E-Ink 待機印刷台</h1>
<p>驗證碼（閱讀器顯示的 4 位數）：<br><input id=pin value="$safePinAttr" inputmode=numeric maxlength=4 style='font-size:26px;width:5.5em'></p>
<section>
<h2>1. 傳電子書到閱讀器</h2>
<form method=post enctype=multipart/form-data onsubmit="var p=document.getElementById('pin').value,sf=this.strip_font.checked?'1':'0';this.action='/upload?pin='+encodeURIComponent(p)+'&strip_font='+sf;document.getElementById('s').textContent='傳送中…'">
<p><input type=file name=f multiple accept='.epub,.pdf,.txt,.mobi,.azw3,.cbz,.fb2,.djvu'></p>
<p><label><input type=checkbox name=strip_font checked> 移除 EPUB 內嵌字型 CSS（讓閱讀器完整套用繁體字型與粗體）</label></p>
<p><button>傳送書檔</button> <span id=s></span></p></form>
<h3>貼上文字自動轉 EPUB</h3>
<form method=post onsubmit="this.action='/text?pin='+encodeURIComponent(document.getElementById('pin').value)">
<textarea name=t rows=4 style='width:100%' placeholder='貼上文章或筆記，第一行會當作書名'></textarea>
<p><button>轉成 EPUB 存入</button></p></form>
<h3>RSS 晨報一鍵打包 EPUB</h3>
<form method=post onsubmit="this.action='/rss?pin='+encodeURIComponent(document.getElementById('pin').value)">
<p>來源：<select name=preset>$rssOptions</select> 自訂標題：<input name=rss_title placeholder='選填' style='width:8em'></p>
<p>自訂 RSS 網址：<input name=rss_url placeholder='https://... (留空則使用上方預設新聞)' style='width:100%'></p>
<p><button>抓取晨報並存成 EPUB</button></p></form>
<p><small>儲存路徑：<b>${escapeHtml(booksDir.absolutePath)}</b>（單次上限 512 MB）</small></p>
</section>
<section>
<h2>2. E-Ink 待機圖庫傳圖（16 階 / Atkinson / Kaleido 3 R3）</h2>
<form method=post enctype=multipart/form-data onsubmit="var p=document.getElementById('pin').value,d=this.dither.value,w=this.wc.checked?'1':'0',a=this.ap.checked?'1':'0',t=this.title.value;this.action='/standby-upload?pin='+encodeURIComponent(p)+'&dither='+encodeURIComponent(d)+'&white_clip='+w+'&apply='+a+'&title='+encodeURIComponent(t)">
<p>標題：<input name=title placeholder='選填（例如：今日茶花）' style='width:14em'></p>
<p>圖片：<input type=file name=img accept='image/*' required></p>
<p>黑白機抖動模式：<select name=dither><option value=grayscale16>16 階灰階（寫實攝影）</option><option value=atkinson>Atkinson 1-bit 點陣（插畫／高對比）</option></select>
<label><input type=checkbox name=wc checked> 白底吸白融合</label>
<label><input type=checkbox name=ap checked> 上傳後直接設為待機圖</label></p>
<p><button>轉檔並送至待機圖庫</button></p></form>
</section>
<section>
<h2>3. 活版桌卡印刷台（書摘 / 專注待辦 / 聆聽中 / 載具條碼）</h2>
<form method=post onsubmit="this.action='/standby-card?pin='+encodeURIComponent(document.getElementById('pin').value)">
<p>待機樣式：<select name=style>
<option value=excerpt${sel("excerpt", curStyle)}>活版書摘卡</option>
<option value=focus${sel("focus", curStyle)}>書桌專注任務卡</option>
<option value=audio${sel("audio", curStyle)}>Podcast／聆聽中</option>
<option value=dashboard${sel("dashboard", curStyle)}>閱讀儀表板</option>
<option value=cover${sel("cover", curStyle)}>最新書封</option>
<option value=deck${sel("deck", curStyle)}>圖庫輪播</option>
<option value=calibration${sel("calibration", curStyle)}>E-Ink 實機校準卡</option>
</select>
框線：<select name=frame>
<option value=corners${sel("corners", curFrame)}>四角裁切</option>
<option value=notched${sel("notched", curFrame)}>古典切角</option>
<option value=double${sel("double", curFrame)}>雙細框</option>
</select></p>
<p>書摘／金句：<br><textarea name=quote rows=3 style='width:100%' placeholder='留空則自動讀取 KOReader 最新劃線或每日書摘'>$curQuote</textarea></p>
<p>個人眉批（選填）：<br><input name=note value="$curNote" style='width:100%'></p>
<p>書名：<input name=book value="$curBook" style='width:12em'> 作者：<input name=author value="$curAuthor" style='width:10em'></p>
<p>專注主題（Focus）：<br><input name=intention value="$curIntention" style='width:100%' placeholder='例如：Less, but better.'></p>
<p>專注待辦清單（每行一項，[x] 代表已完成）：<br><textarea name=tasks rows=3 style='width:100%' placeholder='[ ] 讀完第三章&#10;[x] 寫完讀書筆記'>$curTasks</textarea></p>
<p>聆聽頻道／電台：<input name=audio_channel value="$curAudioChannel" placeholder='例如：股癌 / 飛碟聯播網' style='width:12em'> 單集：<input name=audio_title value="$curAudioTitle" placeholder='單集名稱或留空' style='width:12em'></p>
<p>頁尾條碼 / QR：<select name=barcode_type>
<option value=none${sel("none", curBarcodeType)}>不顯示</option>
<option value=tw_carrier${sel("tw_carrier", curBarcodeType)}>台灣手機載具 (Code 39)</option>
<option value=code128${sel("code128", curBarcodeType)}>通用條碼 (Code 128)</option>
<option value=qr${sel("qr", curBarcodeType)}>QR Code</option>
</select>
內容：<input name=barcode_value value="$curBarcodeVal" placeholder='/ABC123+ 或網址' style='width:12em'></p>
<p><label><input type=checkbox name=apply value=1 checked> 渲染後立即套用到待機畫面</label></p>
<p><button>生成並更新待機卡</button></p></form>
$previewSection
</section>
$listSection
<hr><p style='font-size:14px'>molauncher · GNU AGPL-3.0-or-later（原始碼與授權見專案倉庫）</p>"""
        sendHttp(out, 200, html)
    }

    private fun localWifiIp(): String {
        val wm = applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager ?: return "127.0.0.1"
        val ip = wm.connectionInfo?.ipAddress ?: 0
        if (ip == 0) return "127.0.0.1"
        return "${ip and 255}.${ip shr 8 and 255}.${ip shr 16 and 255}.${ip shr 24 and 255}"
    }

    companion object {
        const val MAX_UPLOAD_BYTES = 512L * 1024L * 1024L
        const val MAX_STANDBY_IMAGE_BYTES = 24L * 1024L * 1024L
        const val MIN_FREE_SPACE_BYTES = 32L * 1024L * 1024L
        const val MAX_CONCURRENT_CLIENTS = 6
        const val MAX_PIN_ATTEMPTS = 5
        const val PIN_LOCKOUT_MS = 60_000L

        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        var pin: String = ""
            private set

        @Volatile
        var url: String = ""
            private set

        @Volatile
        var activeDir: File = File("/sdcard/Books")
            private set

        fun start(context: Context) {
            context.startForegroundService(Intent(context, WirelessTransferService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WirelessTransferService::class.java))
        }

        fun resolveBooksDir(context: Context): File {
            val publicBooks = File("/sdcard/Books")
            val canManage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else true
            if (canManage || publicBooks.canWrite()) {
                runCatching { publicBooks.mkdirs() }
                if (publicBooks.isDirectory && publicBooks.canWrite()) return publicBooks
            }
            return context.getExternalFilesDir("Books")?.apply { mkdirs() } ?: File(context.filesDir, "Books").apply { mkdirs() }
        }

        private fun uniqueFile(dir: File, name: String): File {
            var f = File(dir, name)
            if (!f.exists()) return f
            val dot = name.lastIndexOf('.')
            val base = if (dot > 0) name.substring(0, dot) else name
            val ext = if (dot > 0) name.substring(dot) else ""
            var i = 2
            while (true) {
                f = File(dir, "$base ($i)$ext")
                if (!f.exists()) return f
                i++
            }
        }

        private fun queryParam(q: String, key: String): String {
            for (kv in q.split('&')) {
                val eq = kv.indexOf('=')
                if (eq > 0 && kv.substring(0, eq) == key) {
                    return runCatching { URLDecoder.decode(kv.substring(eq + 1), "UTF-8") }.getOrDefault("")
                }
            }
            return ""
        }

        private fun readExact(input: InputStream, n: Int): ByteArray {
            val buf = ByteArray(n.coerceAtLeast(0))
            var off = 0
            while (off < buf.size) {
                val r = input.read(buf, off, buf.size - off)
                if (r <= 0) break
                off += r
            }
            return if (off == buf.size) buf else buf.copyOf(off)
        }

        private fun readLineAscii(input: InputStream): String? {
            val b = ByteArrayOutputStream()
            while (true) {
                val c = input.read()
                if (c == -1) return if (b.size() == 0) null else b.toString("UTF-8")
                if (c == '\n'.code) break
                if (c != '\r'.code) b.write(c)
                if (b.size() > 8192) break
            }
            return b.toString("UTF-8")
        }

        private fun replyHtml(out: OutputStream, code: Int, msg: String) {
            val html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" +
                "<body style='font:20px sans-serif;margin:2em'><p>${escapeHtml(msg)}</p><p><a href='/'>返回控制台</a></p>"
            sendHttp(out, code, html)
        }

        private fun sendHttp(out: OutputStream, code: Int, html: String) {
            sendBytes(out, code, "text/html; charset=utf-8", html.toByteArray(StandardCharsets.UTF_8))
        }

        private fun sendBytes(out: OutputStream, code: Int, contentType: String, bytes: ByteArray) {
            val status = when (code) {
                200 -> "OK"
                400 -> "Bad Request"
                403 -> "Forbidden"
                413 -> "Payload Too Large"
                429 -> "Too Many Requests"
                else -> "Error"
            }
            out.write(
                ("HTTP/1.1 $code $status\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                    .toByteArray(StandardCharsets.ISO_8859_1)
            )
            out.write(bytes)
            out.flush()
        }

        private fun escapeHtml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
