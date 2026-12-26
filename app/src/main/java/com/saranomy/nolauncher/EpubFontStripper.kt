// molauncher contributors: added streaming EPUB font-family CSS cleaner so reader Chinese fonts & bold weights apply cleanly, 2026-12-26. SPDX-License-Identifier: Apache-2.0
package com.saranomy.nolauncher

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Strips hardcoded `font-family` declarations and `@font-face` blocks from EPUB CSS and HTML
 * `<style>` / inline `style="..."` attributes without re-serializing XHTML DOMs, so E-Ink
 * reading apps (KOReader, Readest, momoBOOK) apply the reader's Traditional Chinese font and bold weight.
 */
object EpubFontStripper {
    private const val MAX_EPUB_BYTES = 32L * 1024L * 1024L
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 48L * 1024L * 1024L
    private const val MAX_ENTRIES = 4096
    private const val MAX_TEXT_ENTRY_BYTES = 2 * 1024 * 1024

    private val FONT_FACE_BLOCK = Regex("""@font-face\s*\{[^}]*\}""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val STYLE_BLOCK = Regex("""(<style\b[^>]*>)(.*?)(</style\s*>)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val STYLE_ATTR = Regex("""(\bstyle\s*=\s*)(["'])(.*?)(\2)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val NON_UTF8_CHARSET = Regex("""(?:encoding|charset)\s*=\s*["']?\s*(?!utf-8\b|utf8\b|us-ascii\b|ascii\b)([a-z0-9_-]+)""", RegexOption.IGNORE_CASE)

    /**
     * Removes `@font-face` blocks and exact `font-family` declarations inside CSS rules while leaving
     * CSS custom properties (like `--my-font-family`) untouched.
     */
    fun stripCss(css: String): String {
        if (!css.contains("font", ignoreCase = true)) return css
        var out = FONT_FACE_BLOCK.replace(css, "")
        out = stripInlineDeclarations(out, preserveBraces = true)
        return out
    }

    /**
     * Parses inline or stylesheet CSS text respecting quoted strings, braces, and HTML entities
     * (`&quot;`, `&#39;`, etc.) so a semicolon terminating an entity inside a font list does not
     * truncate the declaration mid-value.
     */
    private fun stripInlineDeclarations(css: String, preserveBraces: Boolean): String {
        val n = css.length
        val out = StringBuilder(n)
        var i = 0
        var declStart = 0
        var quoteChar = '\u0000'
        var inComment = false
        var inEntity = false

        fun flushDecl(endExclusive: Int, hasSemicolon: Boolean) {
            val segment = css.substring(declStart, endExclusive)
            val trimmed = segment.trimStart()
            if (isFontFamilyProperty(trimmed)) {
                val leadingWsLen = segment.length - trimmed.length
                if (leadingWsLen > 0 && out.isNotEmpty() && !hasSemicolon) {
                    // Nothing to append
                }
            } else {
                out.append(segment)
                if (hasSemicolon) out.append(';')
            }
        }

        while (i < n) {
            val ch = css[i]
            if (inComment) {
                if (ch == '*' && i + 1 < n && css[i + 1] == '/') {
                    inComment = false
                    i += 2
                    continue
                }
                i++
                continue
            }
            if (quoteChar != '\u0000') {
                if (ch == '\\' && i + 1 < n) {
                    i += 2
                    continue
                }
                if (ch == quoteChar) quoteChar = '\u0000'
                i++
                continue
            }
            if (ch == '/' && i + 1 < n && css[i + 1] == '*') {
                inComment = true
                i += 2
                continue
            }
            if (ch == '\'' || ch == '"') {
                quoteChar = ch
                inEntity = false
                i++
                continue
            }
            if (ch == '&') {
                inEntity = true
                i++
                continue
            }
            if (inEntity) {
                if (ch == ';') {
                    inEntity = false
                    i++
                    continue
                }
                if (!ch.isLetterOrDigit() && ch != '#') {
                    inEntity = false
                }
            }
            if (preserveBraces && (ch == '{' || ch == '}')) {
                flushDecl(i, hasSemicolon = false)
                out.append(ch)
                declStart = i + 1
                i++
                continue
            }
            if (ch == ';') {
                flushDecl(i, hasSemicolon = true)
                declStart = i + 1
                i++
                continue
            }
            i++
        }
        if (declStart < n) {
            flushDecl(n, hasSemicolon = false)
        }
        return out.toString()
    }

    private fun isFontFamilyProperty(trimmedDecl: String): Boolean {
        if (trimmedDecl.startsWith("--")) return false
        val colon = trimmedDecl.indexOf(':')
        if (colon <= 0) return false
        val prop = trimmedDecl.substring(0, colon).trim().lowercase(Locale.ROOT)
        return prop == "font-family"
    }

    fun stripHtmlMarkup(html: String): String {
        if (!html.contains("font", ignoreCase = true)) return html
        var out = STYLE_BLOCK.replace(html) { mr ->
            val cleaned = stripCss(mr.groupValues[2])
            mr.groupValues[1] + cleaned + mr.groupValues[3]
        }
        out = STYLE_ATTR.replace(out) { mr ->
            val q = mr.groupValues[2]
            val body = mr.groupValues[3]
            if (!body.contains("font", ignoreCase = true)) {
                mr.value
            } else {
                val cleaned = stripInlineDeclarations(body, preserveBraces = false).trim()
                if (cleaned.isEmpty()) "" else "${mr.groupValues[1]}$q$cleaned$q"
            }
        }
        return out
    }

    private fun decodeUtf8StrictlyOrNull(raw: ByteArray): String? {
        // Skip UTF-16/UTF-32 BOM files cleanly
        if (raw.size >= 2) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            if ((b0 == 0xFE && b1 == 0xFF) || (b0 == 0xFF && b1 == 0xFE)) return null
        }
        val decoded = try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(raw))
                .toString()
        } catch (_: CharacterCodingException) {
            return null
        }
        val head = decoded.take(1024)
        if (NON_UTF8_CHARSET.containsMatchIn(head)) return null
        return decoded
    }

    data class ProcessResult(
        val bytes: ByteArray,
        val modified: Boolean
    )

    fun processBytes(inputBytes: ByteArray): ProcessResult {
        if (inputBytes.size.toLong() > MAX_EPUB_BYTES) {
            return ProcessResult(inputBytes, modified = false)
        }
        val entries = ArrayList<Pair<String, ByteArray>>()
        val seenEntries = HashSet<String>()
        var anyModified = false
        var entryCount = 0
        var totalUncompressed = 0L

        val parsed = runCatching {
            ZipInputStream(inputBytes.inputStream()).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ENTRIES) return@use false
                    val name = e.name
                    if (e.isDirectory) continue
                    if (!seenEntries.add(name)) return@use false

                    val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES - totalUncompressed)
                        .coerceIn(0L, MAX_EPUB_BYTES)
                        .toInt()
                    val raw = readBounded(zis, remainingBudget) ?: return@use false
                    totalUncompressed += raw.size.toLong()
                    if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) return@use false

                    val lower = name.lowercase(Locale.ROOT)
                    val updated = if (raw.size <= MAX_TEXT_ENTRY_BYTES && isStyleOrMarkup(lower)) {
                        val text = decodeUtf8StrictlyOrNull(raw)
                        if (text != null) {
                            val cleaned = if (lower.endsWith(".css")) stripCss(text) else stripHtmlMarkup(text)
                            if (cleaned != text) {
                                anyModified = true
                                cleaned.toByteArray(StandardCharsets.UTF_8)
                            } else raw
                        } else raw
                    } else raw
                    entries += name to updated
                }
                true
            }
        }.getOrDefault(false)

        if (!parsed || !anyModified) {
            return ProcessResult(inputBytes, modified = false)
        }
        val bo = ByteArrayOutputStream(inputBytes.size)
        ZipOutputStream(bo).use { zos ->
            val mimeEntry = entries.firstOrNull { it.first == "mimetype" }
            if (mimeEntry != null) {
                writeStoredEntry(zos, "mimetype", mimeEntry.second)
            }
            for ((name, data) in entries) {
                if (name == "mimetype") continue
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return ProcessResult(bo.toByteArray(), modified = true)
    }

    /**
     * Rewrites [epubFile] in place if it contains hardcoded font CSS (safely skipped if > 32 MiB or malformed).
     * Returns true when the file was modified.
     */
    fun stripFileInPlaceIfNeeded(epubFile: File): Boolean {
        if (!epubFile.isFile || epubFile.length() <= 0L || epubFile.length() > MAX_EPUB_BYTES) return false
        val original = runCatching {
            FileInputStream(epubFile).use { input -> readBounded(input, MAX_EPUB_BYTES.toInt()) }
        }.getOrNull() ?: return false
        val res = runCatching { processBytes(original) }.getOrNull() ?: return false
        if (!res.modified) return false
        val tmp = File(epubFile.parentFile, ".${epubFile.name}.fontfix.tmp")
        return runCatching {
            FileOutputStream(tmp).use { it.write(res.bytes) }
            if (!tmp.renameTo(epubFile)) {
                tmp.copyTo(epubFile, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
    }

    private fun isStyleOrMarkup(lowerName: String): Boolean =
        lowerName.endsWith(".css") ||
            lowerName.endsWith(".xhtml") ||
            lowerName.endsWith(".html") ||
            lowerName.endsWith(".htm")

    private fun writeStoredEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = data.size.toLong()
            crc = CRC32().apply { update(data) }.value
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray? {
        val bo = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > limit) return null
            bo.write(buf, 0, n)
        }
        return bo.toByteArray()
    }
}
