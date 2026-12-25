// molauncher contributors: added for momoBOOK E-Ink standby gallery, Bing daily & random images, 2026-12-17. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class BingDailyEntry(
    val startDate: String,
    val urlBase: String,
    val title: String,
    val copyright: String
)

data class StandbyItem(
    val id: String,
    val title: String,
    val sourceLabel: String,
    val fileName: String,
    val isBuiltIn: Boolean,
    val assetPath: String?,
    val filePath: String?,
    val createdAt: Long
)

object BingArchiveParser {
    fun parse(raw: String): List<BingDailyEntry> {
        val root = MiniJson.parseObject(raw)
        val arr = root.arr("images") ?: throw IOException("Missing Bing images array")
        return arr.items.mapNotNull { item ->
            val obj = item as? JsonObj ?: return@mapNotNull null
            val startDate = obj.str("startdate")?.trim().orEmpty()
            val urlBase = obj.str("urlbase")?.trim().orEmpty()
            if (startDate.isBlank() || urlBase.isBlank()) return@mapNotNull null
            val title = obj.str("title")?.trim().orEmpty()
            val copyright = obj.str("copyright")?.trim().orEmpty()
            BingDailyEntry(
                startDate = startDate,
                urlBase = urlBase,
                title = title.ifBlank { "Bing 每日精選 ($startDate)" },
                copyright = copyright
            )
        }
    }

    fun sanitizeFileName(raw: String): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return clean.ifBlank { "standby_wallpaper.png" }
    }
}

class StandbyGalleryRepository(
    private val context: Context,
    private val panelTypeProvider: () -> PanelType? = { DevicePanelPrefs(context).resolveActivePanel() },
    private val httpGetText: suspend (String) -> String = { url -> NetworkUtil.httpGetBounded(url) },
    private val httpGetBytes: suspend (String) -> ByteArray = { url ->
        NetworkUtil.httpGetBytesBounded(url, deadlineMs = 20_000L, maxBytes = 10 * 1024 * 1024, accept = "image/*")
    },
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val TARGET_W = 1264
        const val TARGET_H = 1680
        private const val META_KEY = "items_v1"
        private const val ACTIVE_KEY = "active_id"
        private const val DECK_KEY = "deck_ids_v1"
        private const val DITHER_MODE_KEY = "mono_dither_mode"
        private const val WHITE_CLIP_KEY = "mono_white_clip"
        const val ORIGINAL_BACKUP_PATH = "/sdcard/Wallpaper/standby_backup_orig.png"

        val BUILT_INS = listOf(
            StandbyItem(
                id = "builtin_doraemon",
                title = "哆啦A夢夕陽",
                sourceLabel = "內建圖庫",
                fileName = "doraemon_sunset.png",
                isBuiltIn = true,
                assetPath = "standby/doraemon_sunset.png",
                filePath = null,
                createdAt = 2L
            ),
            StandbyItem(
                id = "builtin_adventure",
                title = "探險活寶夕陽",
                sourceLabel = "內建圖庫",
                fileName = "adventure_time_sunset.png",
                isBuiltIn = true,
                assetPath = "standby/adventure_time_sunset.png",
                filePath = null,
                createdAt = 1L
            )
        )
    }

    private val prefs = context.getSharedPreferences("standby_gallery", Context.MODE_PRIVATE)
    private val galleryDir = File(context.filesDir, "standby_gallery").apply { mkdirs() }

    var activeId: String?
        get() = prefs.getString(ACTIVE_KEY, null)
        private set(value) = prefs.edit().putString(ACTIVE_KEY, value).apply()

    var monoDitherMode: MonoDitherMode
        get() = MonoDitherMode.resolve(prefs.getString(DITHER_MODE_KEY, null))
        set(value) = prefs.edit().putString(DITHER_MODE_KEY, value.id).apply()

    var whiteClipEnabled: Boolean
        get() = prefs.getBoolean(WHITE_CLIP_KEY, true)
        set(value) = prefs.edit().putBoolean(WHITE_CLIP_KEY, value).apply()

    var deckIds: Set<String>
        get() {
            val saved = prefs.getStringSet(DECK_KEY, null)
            return saved?.toSet() ?: BUILT_INS.map { it.id }.toSet()
        }
        set(value) = prefs.edit().putStringSet(DECK_KEY, value.toSet()).apply()

    fun isInDeck(id: String): Boolean = id in deckIds

    fun toggleDeck(id: String): Boolean {
        val next = deckIds.toMutableSet()
        val added = if (id in next) {
            next.remove(id)
            false
        } else {
            next.add(id)
            true
        }
        deckIds = next
        return added
    }

    fun nextDeckItem(): StandbyItem? {
        val all = listItems()
        if (all.isEmpty()) return null
        val ids = deckIds
        val pool = all.filter { it.id in ids }.ifEmpty { all }
        if (pool.size == 1) return pool.first()
        val cur = activeId
        val candidates = pool.filterNot { it.id == cur }.ifEmpty { pool }
        return candidates.random()
    }

    fun findItemById(id: String?): StandbyItem? {
        if (id.isNullOrBlank()) return null
        return listItems().firstOrNull { it.id == id }
    }

    fun stageFileForItem(item: StandbyItem): File {
        val dst = File(context.cacheDir, "standby_stage_${item.id.hashCode()}.png")
        openBytesStream(item).use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output) }
        }
        return dst
    }

    fun listItems(): List<StandbyItem> {
        val custom = loadMetadata().filter { item ->
            item.filePath != null && File(item.filePath).isFile
        }.sortedByDescending { it.createdAt }
        return BUILT_INS + custom
    }

    suspend fun fetchNextBingDaily(): StandbyItem {
        currentCoroutineContext().ensureActive()
        val raw = httpGetText("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=zh-TW")
        val entries = BingArchiveParser.parse(raw)
        if (entries.isEmpty()) throw IOException("Bing 沒有回傳可用圖片")
        val existingIds = loadMetadata().map { it.id }.toSet()
        val target = entries.firstOrNull { "bing_${it.startDate}" !in existingIds } ?: entries.first()

        var bytes: ByteArray? = null
        var lastErr: Exception? = null
        for (suffix in listOf("_1080x1920.jpg", "_UHD.jpg")) {
            currentCoroutineContext().ensureActive()
            try {
                bytes = httpGetBytes("https://www.bing.com${target.urlBase}$suffix")
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
            }
        }
        val imageBytes = bytes ?: throw (lastErr ?: IOException("無法下載 Bing 圖片"))
        val safeName = BingArchiveParser.sanitizeFileName("bing_${target.startDate}.png")
        val dst = File(galleryDir, safeName)
        convertBytesToEinkPng(imageBytes, dst)

        val item = StandbyItem(
            id = "bing_${target.startDate}",
            title = target.title,
            sourceLabel = "Bing ${target.startDate}",
            fileName = safeName,
            isBuiltIn = false,
            assetPath = null,
            filePath = dst.absolutePath,
            createdAt = clock()
        )
        upsertMetadata(item)
        return item
    }

    suspend fun fetchRandomImage(): StandbyItem {
        currentCoroutineContext().ensureActive()
        val now = clock()
        val bytes = httpGetBytes("https://picsum.photos/$TARGET_W/$TARGET_H?random=$now")
        val safeName = BingArchiveParser.sanitizeFileName("random_$now.png")
        val dst = File(galleryDir, safeName)
        convertBytesToEinkPng(bytes, dst)

        val item = StandbyItem(
            id = "random_$now",
            title = "隨機精選風景",
            sourceLabel = "隨機圖庫",
            fileName = safeName,
            isBuiltIn = false,
            assetPath = null,
            filePath = dst.absolutePath,
            createdAt = now
        )
        upsertMetadata(item)
        return item
    }

    fun importCustomImage(
        rawBytes: ByteArray,
        title: String,
        sourceLabel: String = "自訂上傳",
        ditherModeOverride: MonoDitherMode? = null,
        whiteClipOverride: Boolean? = null
    ): StandbyItem {
        val now = clock()
        val cleanTitle = title.trim().ifBlank { "自訂待機圖" }
        val safeName = BingArchiveParser.sanitizeFileName("custom_${now}_${cleanTitle.take(18)}.png")
        val dst = File(galleryDir, safeName)
        convertBytesToEinkPng(rawBytes, dst, ditherModeOverride, whiteClipOverride)

        val item = StandbyItem(
            id = "custom_$now",
            title = cleanTitle,
            sourceLabel = sourceLabel,
            fileName = safeName,
            isBuiltIn = false,
            assetPath = null,
            filePath = dst.absolutePath,
            createdAt = now
        )
        upsertMetadata(item)
        deckIds = deckIds + item.id
        return item
    }

    fun deleteItem(item: StandbyItem) {
        if (item.isBuiltIn) return
        item.filePath?.let { runCatching { File(it).delete() } }
        val updated = loadMetadata().filterNot { it.id == item.id }
        saveMetadata(updated)
        deckIds = deckIds - item.id
    }

    fun loadThumbnail(item: StandbyItem, maxWidth: Int = 340): Bitmap? = runCatching {
        val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openBytesStream(item).use { BitmapFactory.decodeStream(it, null, optsBounds) }
        var sample = 1
        while (optsBounds.outWidth / sample > maxWidth * 2) sample *= 2
        val optsDecode = BitmapFactory.Options().apply { inSampleSize = sample }
        openBytesStream(item).use { BitmapFactory.decodeStream(it, null, optsDecode) }
    }.getOrNull()

    suspend fun rotateDeckAndApply(): String {
        val next = nextDeckItem() ?: throw IOException("圖庫沒有可用的圖片")
        return applyAsStandby(next)
    }

    suspend fun restoreOriginalStandby(): String = withContext(Dispatchers.IO) {
        val suBin = RootTweaks.suBinary()
            ?: throw IOException("需要 Root 權限才能還原 /data/mogu/1315464001.png")
        val cmd = buildString {
            append("[ -f '$ORIGINAL_BACKUP_PATH' ] || { echo '尚未建立原廠備份'; exit 2; }; ")
            append("OWNER=\$(stat -c %u:%g /data/mogu/1315464001.png 2>/dev/null || echo 0:0) && ")
            append("cp '$ORIGINAL_BACKUP_PATH' /data/mogu/1315464001.png && ")
            append("chown \"\$OWNER\" /data/mogu/1315464001.png && ")
            append("chmod 644 /data/mogu/1315464001.png && ")
            append("(restorecon /data/mogu/1315464001.png 2>/dev/null || true); ")
            append("rm -f /data/adb/momobook-ha/dash 2>/dev/null || true; ")
            append("resetprop -p --delete persist.sys.mogu.wallpaper 2>/dev/null || true; ")
            append("setprop persist.sys.mogu.wallpaper data/mogu/1315464001.png")
        }
        val proc = ProcessBuilder(suBin, "-c", cmd).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        val exit = proc.waitFor()
        if (exit == 0) {
            context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putInt("dash", -1).apply()
            context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE).edit().putInt("minutes", 0).apply()
            DashAlarmReceiver.schedule(context, 0)
            activeId = null
            return@withContext "已從 $ORIGINAL_BACKUP_PATH 還原原廠待機圖！"
        }
        throw IOException(out.ifBlank { "還原原廠待機圖失敗（exit=$exit）" })
    }

    suspend fun applyAsStandby(item: StandbyItem): String = withContext(Dispatchers.IO) {
        val stageFile = File(context.cacheDir, "standby_stage.png")
        openBytesStream(item).use { input ->
            FileOutputStream(stageFile).use { output -> input.copyTo(output) }
        }
        val safeName = BingArchiveParser.sanitizeFileName(item.fileName)
        val suBin = RootTweaks.suBinary()
        val moguDirExists = File("/data/mogu").exists()

        if (moguDirExists) {
            if (suBin == null) {
                throw IOException("momoBOOK 需要 Root 權限才能寫入 /data/mogu/1315464001.png（目前找不到 su）")
            }
            val cmd = buildString {
                append("mkdir -p /sdcard/Wallpaper && ")
                append("if [ -f /data/mogu/1315464001.png ] && [ ! -f '$ORIGINAL_BACKUP_PATH' ]; then ")
                append("cp /data/mogu/1315464001.png '$ORIGINAL_BACKUP_PATH' && chmod 660 '$ORIGINAL_BACKUP_PATH'; ")
                append("fi && ")
                append("cp '${stageFile.absolutePath}' '/sdcard/Wallpaper/$safeName' && ")
                append("chmod 660 '/sdcard/Wallpaper/$safeName' && ")
                append("OWNER=\$(stat -c %u:%g /data/mogu/1315464001.png 2>/dev/null || echo 0:0) && ")
                append("cp '${stageFile.absolutePath}' /data/mogu/1315464001.png && ")
                append("chown \"\$OWNER\" /data/mogu/1315464001.png && ")
                append("chmod 644 /data/mogu/1315464001.png && ")
                append("(restorecon /data/mogu/1315464001.png 2>/dev/null || true); ")
                append("rm -f /data/adb/momobook-ha/dash 2>/dev/null || true; ")
                append("resetprop -p --delete persist.sys.mogu.wallpaper 2>/dev/null || true; ")
                append("setprop persist.sys.mogu.wallpaper data/mogu/1315464001.png")
            }
            val proc = ProcessBuilder(suBin, "-c", cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            val exit = proc.waitFor()
            if (exit == 0) {
                context.getSharedPreferences("root_tweaks", Context.MODE_PRIVATE).edit().putInt("dash", -1).apply()
                context.getSharedPreferences("dash_alarm", Context.MODE_PRIVATE).edit().putInt("minutes", 0).apply()
                DashAlarmReceiver.schedule(context, 0)
                activeId = item.id
                return@withContext "已設為 momoBOOK 待機背景並同步至 /sdcard/Wallpaper！"
            }
            val detail = out.takeIf { it.isNotBlank() }?.let { "（$it）" } ?: ""
            throw IOException("momoBOOK 寫入待機圖失敗$detail：請於 Magisk 授權「moobook-888-launcher」Root 權限")
        }

        // Standard Android / unrooted fallback: export to MediaStore Pictures/Wallpaper & set lock screen
        val savedToMedia = runCatching { saveToMediaStore(stageFile, safeName) }.isSuccess
        val bmp = BitmapFactory.decodeFile(stageFile.absolutePath)
        val wallpaperOk = if (bmp != null) {
            try {
                val wm = WallpaperManager.getInstance(context)
                wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
                true
            } catch (_: Exception) {
                false
            } finally {
                bmp.recycle()
            }
        } else false

        activeId = item.id
        when {
            wallpaperOk && savedToMedia -> "已設為鎖定背景並存至 Pictures/Wallpaper"
            savedToMedia -> "已存至 Pictures/Wallpaper（請至系統桌布選擇套用）"
            wallpaperOk -> "已設為系統鎖定背景"
            else -> throw IOException("無法寫入系統待機圖片，請確認權限或改用電腦 adb 腳本推送")
        }
    }

    private fun saveToMediaStore(src: File, safeName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Wallpaper")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { inp -> inp.copyTo(out) }
                } ?: throw IOException("Cannot open MediaStore stream")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }
    }

    private fun openBytesStream(item: StandbyItem) = when {
        item.assetPath != null -> context.assets.open(item.assetPath)
        item.filePath != null -> File(item.filePath).inputStream()
        else -> throw IOException("Missing standby image source")
    }

    private fun convertBytesToEinkPng(
        rawBytes: ByteArray,
        dst: File,
        ditherModeOverride: MonoDitherMode? = null,
        whiteClipOverride: Boolean? = null
    ) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("無效的圖片格式")

        var sample = 1
        while (bounds.outWidth / sample > TARGET_W * 2 && bounds.outHeight / sample > TARGET_H * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val src = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: throw IOException("無法解碼圖片")

        val out = Bitmap.createBitmap(TARGET_W, TARGET_H, Bitmap.Config.ARGB_8888)
        var finalBmp: Bitmap? = null
        try {
            val canvas = Canvas(out)
            canvas.drawColor(android.graphics.Color.WHITE)

            // Center-crop source to 1264:1680 aspect ratio
            val targetAspect = TARGET_W.toFloat() / TARGET_H.toFloat()
            val srcAspect = src.width.toFloat() / src.height.toFloat()
            val srcRect = if (srcAspect > targetAspect) {
                val cropW = (src.height * targetAspect).toInt().coerceIn(1, src.width)
                val left = (src.width - cropW) / 2
                Rect(left, 0, left + cropW, src.height)
            } else {
                val cropH = (src.width / targetAspect).toInt().coerceIn(1, src.height)
                val top = (src.height - cropH) / 2
                Rect(0, top, src.width, top + cropH)
            }
            val isColor = panelTypeProvider() == PanelType.COLOR
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(src, srcRect, Rect(0, 0, TARGET_W, TARGET_H), paint)
            finalBmp = if (isColor) {
                EinkImageProcessor.applyKaleido3R3(out)
            } else {
                val mode = ditherModeOverride ?: monoDitherMode
                val clip = if (whiteClipOverride ?: whiteClipEnabled) 248 else 256
                EinkImageProcessor.applyMonoDither(out, mode = mode, contrast = 1.06f, whiteClip = clip)
            }

            dst.parentFile?.mkdirs()
            FileOutputStream(dst).use { fos ->
                if (!finalBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    throw IOException("儲存 PNG 失敗")
                }
            }
        } finally {
            if (finalBmp != null && finalBmp !== out && !finalBmp.isRecycled) {
                finalBmp.recycle()
            }
            src.recycle()
            out.recycle()
        }
    }

    private fun loadMetadata(): List<StandbyItem> {
        val raw = prefs.getString(META_KEY, null) ?: return emptyList()
        return runCatching {
            val arr = MiniJson.parseArray(raw)
            arr.items.mapNotNull { entry ->
                val o = entry as? JsonObj ?: return@mapNotNull null
                StandbyItem(
                    id = o.str("id") ?: return@mapNotNull null,
                    title = o.str("title") ?: return@mapNotNull null,
                    sourceLabel = o.str("sourceLabel") ?: return@mapNotNull null,
                    fileName = o.str("fileName") ?: return@mapNotNull null,
                    isBuiltIn = false,
                    assetPath = null,
                    filePath = o.str("filePath") ?: return@mapNotNull null,
                    createdAt = o.num("createdAt")?.toLong() ?: 0L
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun upsertMetadata(item: StandbyItem) {
        val list = loadMetadata().filterNot { it.id == item.id } + item
        saveMetadata(list)
    }

    private fun saveMetadata(items: List<StandbyItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("sourceLabel", item.sourceLabel)
                    .put("fileName", item.fileName)
                    .put("filePath", item.filePath)
                    .put("createdAt", item.createdAt)
            )
        }
        prefs.edit().putString(META_KEY, arr.toString()).apply()
    }
}

@Composable
fun StandbyGalleryDialog(
    repository: StandbyGalleryRepository,
    panelType: PanelType?,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(emptyList<StandbyItem>()) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf("") }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    val activeId = remember(refreshTick) { repository.activeId }
    val ditherMode = remember(refreshTick) { repository.monoDitherMode }
    val whiteClip = remember(refreshTick) { repository.whiteClipEnabled }
    val deckIds = remember(refreshTick) { repository.deckIds }

    LaunchedEffect(refreshTick) {
        items = withContext(Dispatchers.IO) { repository.listItems() }
    }

    val previewItem = items.firstOrNull { it.id == previewId }
    if (previewItem != null) {
        var fullPreview by remember(previewItem.id) { mutableStateOf<ImageBitmap?>(null) }
        val inDeck = previewItem.id in deckIds
        LaunchedEffect(previewItem.id) {
            fullPreview = withContext(Dispatchers.IO) {
                repository.loadThumbnail(previewItem, maxWidth = 640)?.asImageBitmap()
            }
        }
        EInkDialogFrame(
            onDismissRequest = { previewId = null },
            title = {
                Column {
                    Text(previewItem.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(previewItem.sourceLabel, fontSize = 14.sp, color = Color(0xFF1A1A1A))
                }
            },
            actions = {
                if (!previewItem.isBuiltIn) {
                    TextButton(
                        enabled = busyAction == null,
                        onClick = {
                            repository.deleteItem(previewItem)
                            previewId = null
                            refreshTick++
                        }
                    ) {
                        Text("刪除", fontSize = 15.sp, color = Color.Black)
                    }
                }
                TextButton(
                    enabled = busyAction == null,
                    onClick = {
                        val added = repository.toggleDeck(previewItem.id)
                        statusText = if (added) "已加入輪播組" else "已移出輪播組"
                        refreshTick++
                    }
                ) {
                    Text(if (inDeck) "移出輪播" else "加入輪播", fontSize = 15.sp, color = Color.Black)
                }
                TextButton(onClick = { previewId = null }) {
                    Text("返回", fontSize = 15.sp, color = Color.Black)
                }
                TextButton(
                    enabled = busyAction == null,
                    onClick = {
                        busyAction = "套用中…"
                        scope.launch {
                            try {
                                val msg = repository.applyAsStandby(previewItem)
                                statusText = msg
                                onMessage(msg)
                                refreshTick++
                                previewId = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                val err = e.message ?: "套用失敗"
                                statusText = err
                                onMessage(err)
                            } finally {
                                busyAction = null
                            }
                        }
                    }
                ) {
                    Text(if (busyAction != null) "套用中…" else "設為待機背景", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .aspectRatio(1264f / 1680f)
                        .border(1.5.dp, Color.Black, RoundedCornerShape(6.dp))
                        .clip(RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = fullPreview
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = previewItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("載入預覽中…", fontSize = 14.5.sp, color = Color(0xFF1A1A1A))
                    }
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()
    EInkDialogFrame(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("momoBOOK 待機背景圖庫（${items.size} 張 · 輪播 ${deckIds.size} 張）", fontSize = 17.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (panelType == PanelType.COLOR) "自動套用 1264×1680 彩色 Kaleido 3 R3 配方（首次寫入自動備份原圖）"
                    else "1264×1680 ${ditherMode.label}${if (whiteClip) " · 白底吸白" else ""}（首次寫入自動備份原圖）",
                    fontSize = 13.5.sp,
                    color = Color(0xFF1A1A1A)
                )
            }
        },
        footerHint = if (listState.canScrollForward) {
            { Text("▼ 向下滑動查看更多圖片", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
        } else null,
        actions = {
            TextButton(
                enabled = busyAction == null,
                onClick = {
                    busyAction = "restore"
                    scope.launch {
                        try {
                            val msg = repository.restoreOriginalStandby()
                            statusText = msg
                            onMessage(msg)
                            refreshTick++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            val err = e.message ?: "還原失敗"
                            statusText = err
                            onMessage(err)
                        } finally {
                            busyAction = null
                        }
                    }
                }
            ) {
                Text("還原原廠", fontSize = 14.5.sp, color = Color.Black)
            }
            TextButton(onClick = onDismiss) {
                Text("關閉", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GalleryActionChip(
                    text = if (busyAction == "bing") "抓取中…" else "Bing 每日圖",
                    enabled = busyAction == null,
                    modifier = Modifier.weight(1f)
                ) {
                    busyAction = "bing"
                    statusText = "正在下載 Bing 每日圖片…"
                    scope.launch {
                        try {
                            val added = repository.fetchNextBingDaily()
                            statusText = "已加入：${added.title}"
                            refreshTick++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            statusText = "Bing 抓圖失敗：${e.message ?: "請檢查網路"}"
                        } finally {
                            busyAction = null
                        }
                    }
                }
                GalleryActionChip(
                    text = if (busyAction == "random") "抓取中…" else "隨機圖",
                    enabled = busyAction == null,
                    modifier = Modifier.weight(1f)
                ) {
                    busyAction = "random"
                    statusText = "正在下載隨機圖片…"
                    scope.launch {
                        try {
                            val added = repository.fetchRandomImage()
                            statusText = "已加入：${added.title}"
                            refreshTick++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            statusText = "隨機抓圖失敗：${e.message ?: "請檢查網路"}"
                        } finally {
                            busyAction = null
                        }
                    }
                }
                GalleryActionChip(
                    text = if (busyAction == "deck") "輪播中…" else "輪播下一張",
                    enabled = busyAction == null,
                    modifier = Modifier.weight(1f)
                ) {
                    busyAction = "deck"
                    scope.launch {
                        try {
                            val msg = repository.rotateDeckAndApply()
                            statusText = msg
                            onMessage(msg)
                            refreshTick++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            statusText = "輪播失敗：${e.message ?: "請確認權限"}"
                        } finally {
                            busyAction = null
                        }
                    }
                }
            }
            if (panelType != PanelType.COLOR) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MonoDitherMode.entries.forEach { mode ->
                        val selected = ditherMode == mode
                        GalleryActionChip(
                            text = if (selected) "● ${if (mode == MonoDitherMode.ATKINSON_1BIT) "Atkinson 1-bit" else "16 階灰階"}" else if (mode == MonoDitherMode.ATKINSON_1BIT) "Atkinson 1-bit" else "16 階灰階",
                            enabled = busyAction == null,
                            modifier = Modifier.weight(1f)
                        ) {
                            repository.monoDitherMode = mode
                            refreshTick++
                        }
                    }
                    GalleryActionChip(
                        text = if (whiteClip) "● 白底吸白" else "白底吸白",
                        enabled = busyAction == null,
                        modifier = Modifier.weight(0.9f)
                    ) {
                        repository.whiteClipEnabled = !whiteClip
                        refreshTick++
                    }
                }
            }
            if (statusText.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(statusText, fontSize = 14.sp, color = Color(0xFF1A1A1A), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = Color(0xFFCCCCCC))
            Spacer(Modifier.height(8.dp))

            val rows = remember(items) { items.chunked(2) }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .einkLazyListScrollbar(listState)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rows, key = { row -> row.joinToString("|") { it.id } }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (i in 0 until 2) {
                            val item = row.getOrNull(i)
                            if (item == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                StandbyGridCard(
                                    item = item,
                                    isActive = item.id == activeId,
                                    inDeck = item.id in deckIds,
                                    repository = repository,
                                    onClick = { previewId = item.id },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StandbyGridCard(
    item: StandbyItem,
    isActive: Boolean,
    inDeck: Boolean,
    repository: StandbyGalleryRepository,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var thumb by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(item.id) {
        thumb = withContext(Dispatchers.IO) { repository.loadThumbnail(item)?.asImageBitmap() }
    }

    Column(
        modifier = modifier
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) Color.Black else Color(0xFF888888),
                shape = RoundedCornerShape(8.dp)
            )
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1264f / 1680f)
                .background(Color(0xFFF3F3F3))
                .border(0.8.dp, Color(0xFFCCCCCC)),
            contentAlignment = Alignment.Center
        ) {
            val img = thumb
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("載入中", fontSize = 14.sp, color = Color(0xFF1A1A1A))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (isActive) "★ ${item.title}" else item.title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (inDeck) "${item.sourceLabel} · 輪播" else item.sourceLabel,
            fontSize = 13.5.sp,
            color = Color(0xFF1A1A1A),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun GalleryActionChip(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(1.2.dp, if (enabled) Color.Black else Color(0xFFAAAAAA), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) Color.Black else Color(0xFF888888),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
