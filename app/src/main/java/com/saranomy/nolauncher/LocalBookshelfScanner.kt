// molauncher contributors: added local bookshelf scanner, [category]-title-author + EPUB OPF parser, Zhuyin initial filter & FileProvider opener, 2026-12-26. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class LocalBookItem(
    val path: String,
    val fileName: String,
    val title: String,
    val author: String,
    val category: String,
    val ext: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val lastOpenedMs: Long = 0L
) {
    val authorGroup: String get() = author.ifBlank { "未分類作者" }
}

data class ParsedBookMeta(
    val category: String,
    val title: String,
    val author: String
)

object LocalBookshelfRules {
    val SUPPORTED_EXTENSIONS: Set<String> = setOf("epub", "pdf", "txt", "cbz", "mobi", "azw3", "fb2", "djvu")
    val ZHUYIN_ORDER: List<String> = listOf(
        "ㄅ", "ㄆ", "ㄇ", "ㄈ", "ㄉ", "ㄊ", "ㄋ", "ㄌ", "ㄍ", "ㄎ", "ㄏ",
        "ㄐ", "ㄑ", "ㄒ", "ㄓ", "ㄔ", "ㄕ", "ㄖ", "ㄗ", "ㄘ", "ㄙ", "ㄧ", "ㄨ", "ㄩ"
    )

    private val DATE_LIKE_TAIL = Regex("""^\d{4}(?:-\d{2}){1,2}$""")
    private val BRACKET_PREFIX = Regex("""^\[([^\]]+)\]\s*-?\s*(.+)$""")

    // Common Traditional Chinese surnames & book-title starter characters -> Zhuyin initial
    private val CHAR_TO_ZHUYIN: Map<Char, String> = buildMap {
        fun add(initial: String, chars: String) {
            for (c in chars) put(c, initial)
        }
        add("ㄅ", "白包班鮑畢邊卜貝柏百北半本必編筆標八巴")
        add("ㄆ", "潘彭龐裴皮平評破偏配品拍盤泡")
        add("ㄇ", "馬毛梅孟莫米苗麥明名每美民木目貓慢墨")
        add("ㄈ", "方范傅馮費樊封房風非飛分法繁翻福佛")
        add("ㄉ", "丁董鄧戴杜段東冬大道地大代導讀島電短")
        add("ㄊ", "唐田譚陶湯童塗太天台臺鐵通圖書探同")
        add("ㄋ", "牛倪聶農南內你年鳥女腦暖")
        add("ㄌ", "李林劉羅呂盧梁廖賴雷陸藍龍黎連柳冷老路論歷史力理六兩綠旅")
        add("ㄍ", "郭高顧龔耿葛關甘谷國古工光公更感概高哥")
        add("ㄎ", "柯康孔克快開看考科可空口課")
        add("ㄏ", "黃何胡洪侯韓郝賀華海好黑紅花化活後行合學魂")
        add("ㄐ", "江金簡姜賈季紀蔣解景焦家經紀記簡極精進九舊集界教")
        add("ㄑ", "邱錢秦齊喬戚屈全前清請秋七輕起群情")
        add("ㄒ", "謝徐許蕭薛夏向熊辛小新心學西行寫信想雪星選")
        add("ㄓ", "張趙周鄭朱鍾莊詹祝曾中正之知只這真戰朝哲重傳紙")
        add("ㄔ", "陳程蔡崔常池成重長初出傳吃產春晨超")
        add("ㄕ", "沈施史石申盛邵舒時書十世事是生說手水山少首詩深")
        add("ㄖ", "任饒容阮日人如入熱軟")
        add("ㄗ", "曾鄒左臧自字總作走早做最再在資")
        add("ㄘ", "曹崔岑從此才次參草冊")
        add("ㄙ", "孫宋蘇司思四三散色森歲所隨")
        add("ㄧ", "楊葉余袁姚嚴游尤殷易尹一以已義意音影遊夜野語銀醫")
        add("ㄨ", "王吳魏汪韋溫文武萬為無外網物味五晚問完微未我")
        add("ㄩ", "于俞岳喻虞雲與語月原元遠越閱約園")
    }

    fun parseFilenameMeta(fileName: String): ParsedBookMeta {
        val dot = fileName.lastIndexOf('.')
        val stem = (if (dot > 0) fileName.substring(0, dot) else fileName).trim()
        val bracketMatch = BRACKET_PREFIX.matchEntire(stem)
        val category = bracketMatch?.groupValues?.get(1)?.trim().orEmpty()
        val rest = bracketMatch?.groupValues?.get(2)?.trim() ?: stem

        // Support `[類別]-書名-作者` or `書名 - 作者` / `書名-作者`, avoiding date suffixes like `2026-12-26`
        val spacedIdx = rest.lastIndexOf(" - ")
        if (spacedIdx > 0 && spacedIdx < rest.length - 3) {
            val left = rest.substring(0, spacedIdx).trim()
            val right = rest.substring(spacedIdx + 3).trim()
            if (left.isNotEmpty() && right.isNotEmpty() && !DATE_LIKE_TAIL.matches(right)) {
                return ParsedBookMeta(category, left, right)
            }
        }
        val dashIdx = rest.lastIndexOf('-')
        if (dashIdx > 0 && dashIdx < rest.length - 1) {
            val left = rest.substring(0, dashIdx).trim()
            val right = rest.substring(dashIdx + 1).trim()
            val trailingDate = Regex(""".*-\d{4}-\d{2}-\d{2}$""").matches(rest)
            if (!trailingDate && left.isNotEmpty() && right.isNotEmpty() && !DATE_LIKE_TAIL.matches(right) && !right.all { it.isDigit() }) {
                return ParsedBookMeta(category, left, right)
            }
        }
        return ParsedBookMeta(category, rest.ifEmpty { stem }, "")
    }

    fun parseOpfMetadata(xml: String): Pair<String, String> {
        if (xml.isBlank()) return "" to ""
        return runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml.trimStart())))
            var title = ""
            val authors = mutableListOf<String>()
            val all = doc.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val el = all.item(i) as? Element ?: continue
                val name = (el.localName ?: el.tagName.substringAfter(':')).lowercase(Locale.ROOT)
                val v = el.textContent?.trim().orEmpty()
                if (v.isNotEmpty()) {
                    if (name == "title" && title.isEmpty()) title = v
                    else if (name == "creator") authors += v
                }
            }
            title to authors.distinct().joinToString(" · ")
        }.getOrDefault("" to "")
    }

    fun zhuyinInitialFor(text: String): String {
        val trimmed = text.trim()
        val ch = trimmed.firstOrNull { !it.isWhitespace() && it != '[' && it != '《' && it != '「' } ?: return "#"
        CHAR_TO_ZHUYIN[ch]?.let { return it }
        if (ch in 'a'..'z' || ch in 'A'..'Z') return ch.uppercaseChar().toString()
        if (ch in '0'..'9') return "#"
        return "#"
    }

    fun filterBooks(
        books: List<LocalBookItem>,
        query: String,
        selectedCategory: String?,
        selectedZhuyin: String?
    ): List<LocalBookItem> {
        val q = query.trim().lowercase(Locale.ROOT)
        return books.filter { b ->
            val catOk = selectedCategory.isNullOrEmpty() || b.category == selectedCategory
            val zyOk = selectedZhuyin.isNullOrEmpty() ||
                zhuyinInitialFor(b.authorGroup) == selectedZhuyin ||
                zhuyinInitialFor(b.title) == selectedZhuyin
            val qOk = q.isEmpty() ||
                b.title.lowercase(Locale.ROOT).contains(q) ||
                b.author.lowercase(Locale.ROOT).contains(q) ||
                b.category.lowercase(Locale.ROOT).contains(q) ||
                b.fileName.lowercase(Locale.ROOT).contains(q)
            catOk && zyOk && qOk
        }
    }

    fun mimeTypeFor(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "epub" -> "application/epub+zip"
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        "cbz" -> "application/vnd.comicbook+zip"
        else -> "*/*"
    }

    fun sha256Key(path: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(path.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
}

class AuthorBookshelfPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("author_bookshelf_theme6", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_OPENED_PREFIX = "opened_"
        private const val KEY_META_PREFIX = "meta_"
        private const val KEY_PREFERRED_READER = "preferred_reader_pkg"
    }

    var preferredReaderPkg: String
        get() = prefs.getString(KEY_PREFERRED_READER, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PREFERRED_READER, value.trim()).apply()

    fun recordOpened(path: String, timeMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_OPENED_PREFIX + LocalBookshelfRules.sha256Key(path), timeMs).apply()
    }

    fun openedTime(path: String): Long = prefs.getLong(KEY_OPENED_PREFIX + LocalBookshelfRules.sha256Key(path), 0L)

    fun getCachedOpfMeta(path: String, sizeBytes: Long, modifiedMs: Long): Pair<String, String>? {
        val raw = prefs.getString("$KEY_META_PREFIX${LocalBookshelfRules.sha256Key(path)}", null) ?: return null
        val parts = raw.split('\u0001')
        if (parts.size < 4) return null
        if (parts[0].toLongOrNull() != sizeBytes || parts[1].toLongOrNull() != modifiedMs) return null
        return parts[2] to parts[3]
    }

    fun putCachedOpfMeta(path: String, sizeBytes: Long, modifiedMs: Long, title: String, author: String) {
        val encoded = "$sizeBytes\u0001$modifiedMs\u0001${title.replace('\u0001', ' ')}\u0001${author.replace('\u0001', ' ')}"
        prefs.edit().putString("$KEY_META_PREFIX${LocalBookshelfRules.sha256Key(path)}", encoded).apply()
    }
}

object LocalBookshelfScanner {
    private const val MAX_BOOKS = 350
    private const val MAX_CANDIDATES = 2000
    private const val MAX_OPF_XML_BYTES = 512 * 1024

    private data class CandidateFile(
        val file: File,
        val canonPath: String,
        val ext: String,
        val lastModifiedMs: Long,
        val lastOpenedMs: Long
    )

    fun scanBooks(context: Context, prefs: AuthorBookshelfPrefs = AuthorBookshelfPrefs(context)): List<LocalBookItem> {
        val roots = buildList {
            add(File("/sdcard/Books"))
            add(File(Environment.getExternalStorageDirectory(), "Books"))
            add(File("/sdcard/Download"))
            context.getExternalFilesDir("Books")?.let { add(it) }
        }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }

        val seen = HashSet<String>()
        val candidates = ArrayList<CandidateFile>()
        for (root in roots) {
            if (!root.isDirectory || !root.canRead()) continue
            collectCandidates(root, depth = 0, seen = seen, out = candidates, prefs = prefs)
            if (candidates.size >= MAX_CANDIDATES) break
        }

        val topCandidates = candidates.sortedWith(
            compareByDescending<CandidateFile> { it.lastOpenedMs }
                .thenByDescending { it.lastModifiedMs }
                .thenBy { it.file.name }
        ).take(MAX_BOOKS)

        val items = ArrayList<LocalBookItem>(topCandidates.size)
        for (cand in topCandidates) {
            val f = cand.file
            val fileMeta = LocalBookshelfRules.parseFilenameMeta(f.name)
            var title = fileMeta.title
            var author = fileMeta.author
            if (cand.ext == "epub" && (author.isEmpty() || title == f.nameWithoutExtension)) {
                val cached = prefs.getCachedOpfMeta(cand.canonPath, f.length(), cand.lastModifiedMs)
                    ?: readEpubOpfMeta(f)?.also { (t, a) ->
                        prefs.putCachedOpfMeta(cand.canonPath, f.length(), cand.lastModifiedMs, t, a)
                    }
                if (cached != null) {
                    if (title.isBlank() || (author.isEmpty() && cached.first.isNotBlank())) {
                        title = cached.first.ifBlank { title }
                    }
                    if (author.isBlank() && cached.second.isNotBlank()) {
                        author = cached.second
                    }
                }
            }
            items += LocalBookItem(
                path = cand.canonPath,
                fileName = f.name,
                title = title.ifBlank { f.nameWithoutExtension },
                author = author,
                category = fileMeta.category,
                ext = cand.ext.uppercase(Locale.ROOT),
                sizeBytes = f.length(),
                lastModifiedMs = cand.lastModifiedMs,
                lastOpenedMs = cand.lastOpenedMs
            )
        }
        return items
    }

    private fun collectCandidates(
        dir: File,
        depth: Int,
        seen: MutableSet<String>,
        out: MutableList<CandidateFile>,
        prefs: AuthorBookshelfPrefs
    ) {
        if (depth > 2 || out.size >= MAX_CANDIDATES) return
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (out.size >= MAX_CANDIDATES) return
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                collectCandidates(f, depth + 1, seen, out, prefs)
                continue
            }
            if (!f.isFile || f.length() <= 0L) continue
            val ext = f.extension.lowercase(Locale.ROOT)
            if (ext !in LocalBookshelfRules.SUPPORTED_EXTENSIONS) continue
            val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            if (!seen.add(canon)) continue
            out += CandidateFile(
                file = f,
                canonPath = canon,
                ext = ext,
                lastModifiedMs = f.lastModified(),
                lastOpenedMs = prefs.openedTime(canon)
            )
        }
    }

    private fun readBoundedText(input: InputStream, limitBytes: Int = MAX_OPF_XML_BYTES): String? {
        val bo = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > limitBytes) return null
            bo.write(buf, 0, n)
        }
        return String(bo.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun readEpubOpfMeta(epubFile: File): Pair<String, String>? {
        if (epubFile.length() > 48L * 1024L * 1024L) return null
        return runCatching {
            ZipFile(epubFile).use { zip ->
                val containerEntry = zip.getEntry("META-INF/container.xml")
                var opfPath: String? = null
                if (containerEntry != null && containerEntry.size <= MAX_OPF_XML_BYTES) {
                    val containerXml = zip.getInputStream(containerEntry).use { readBoundedText(it) } ?: return@use null
                    val m = Regex("""full-path\s*=\s*["']([^"']+\.opf)["']""", RegexOption.IGNORE_CASE).find(containerXml)
                    opfPath = m?.groupValues?.getOrNull(1)
                }
                val opfEntry = opfPath?.let { zip.getEntry(it) }
                    ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }
                    ?: return@use null
                if (opfEntry.size > MAX_OPF_XML_BYTES) return@use null
                val opfXml = zip.getInputStream(opfEntry).use { readBoundedText(it) } ?: return@use null
                LocalBookshelfRules.parseOpfMetadata(opfXml)
            }
        }.getOrNull()
    }

    fun openBookFile(context: Context, book: LocalBookItem, preferredPkg: String): Boolean {
        val file = File(book.path)
        if (!file.isFile) return false
        val uri: Uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return false
        val mime = LocalBookshelfRules.mimeTypeFor(book.ext)

        if (preferredPkg.isNotBlank()) {
            val targeted = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                setPackage(preferredPkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(targeted) }.isSuccess) return true
        }

        val generic = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(generic, "選擇閱讀器開啟「${book.title}」"))
            true
        }.getOrDefault(false)
    }
}
