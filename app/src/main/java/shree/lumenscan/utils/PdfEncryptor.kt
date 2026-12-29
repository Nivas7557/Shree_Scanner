package shree.lumenscan.utils

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Pure-Kotlin ISO 32000-1 (PDF 1.4) Standard Security Handler (V=2, R=3, 128-bit RC4).
 * Zero external library dependencies (0 KB APK bloat) and 100% offline.
 * Encrypts exported PDFs on the fly so any standard PDF viewer (Acrobat, Chrome,
 * Android Drive PDF Viewer, Apple Preview) prompts for the export password.
 */
object PdfEncryptor {

    // ISO 32000-1 Table 28 standard 32-byte padding string
    private val PADDING = byteArrayOf(
        0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41,
        0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
        0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(),
        0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A
    )

    // Permissions: allow print + copy + accessibility once unlocked (bits 1-2 = 0 -> -4 / 0xFFFFFFFC)
    private const val PERMISSIONS_P = -4

    private data class ParsedObject(
        val objNum: Int,
        val genNum: Int,
        val body: ByteArray
    )

    /**
     * Returns true when every character in the password fits cleanly in ISO-8859-1 (PDF 1.4 Standard Security Handler).
     * Prevents non-ASCII characters (e.g., Telugu, Hindi, emojis) from silently collapsing to '?'.
     */
    fun isValidPassword(password: String): Boolean {
        val cleanPwd = password.trim()
        return cleanPwd.isNotEmpty() && cleanPwd.all { it.code in 0x20..0xFF }
    }

    /**
     * Encrypts an existing standard PDF 1.4 file in place with the supplied password.
     * Returns true if encryption succeeded cleanly.
     */
    fun encryptPdfFile(pdfFile: File, password: String): Boolean {
        val cleanPwd = password.trim()
        if (!isValidPassword(cleanPwd) || !pdfFile.exists() || !pdfFile.isFile) return false
        val raw = try {
            if (pdfFile.length() > 96L * 1024L * 1024L) return false
            pdfFile.readBytes()
        } catch (_: Throwable) {
            return false
        }
        val encrypted = try {
            encryptPdfBytes(raw, cleanPwd)
        } catch (_: Throwable) {
            null
        } ?: return false
        val tmp = File(pdfFile.parentFile, "${pdfFile.name}.enc.tmp")
        val bak = File(pdfFile.parentFile, "${pdfFile.name}.enc.bak")
        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(encrypted)
                fos.flush()
            }
            if (!tmp.exists() || tmp.length() <= 64L) {
                tmp.delete()
                return false
            }
            if (tmp.renameTo(pdfFile)) {
                true
            } else {
                // Non-atomic fallback with .bak preservation so source PDF is never lost
                if (pdfFile.exists()) {
                    bak.delete()
                    pdfFile.copyTo(bak, overwrite = true)
                }
                val copied = runCatching {
                    tmp.copyTo(pdfFile, overwrite = true)
                    true
                }.getOrDefault(false)
                if (!copied && bak.exists()) {
                    runCatching { bak.copyTo(pdfFile, overwrite = true) }
                }
                bak.delete()
                tmp.delete()
                copied
            }
        } catch (_: Throwable) {
            tmp.delete()
            bak.delete()
            false
        }
    }

    /**
     * Encrypts raw PDF 1.4 bytes with Standard Security Handler (V=2, R=3, 128-bit RC4).
     */
    fun encryptPdfBytes(raw: ByteArray, password: String): ByteArray? {
        if (raw.size < 32) return null

        val rootRef = extractTrailerRef(raw, "/Root") ?: return null
        val infoRef = extractTrailerRef(raw, "/Info")
        val objects = parseIndirectObjects(raw)
        if (objects.isEmpty()) return null

        // Map simple integer objects (e.g., "7 0 obj 12345 endobj") so indirect /Length refs resolve accurately
        val intObjectValues = HashMap<Int, Int>()
        for (obj in objects) {
            val trimmed = String(obj.body, Charsets.ISO_8859_1).trim()
            if (trimmed.isNotEmpty() && trimmed.all { it in '0'..'9' }) {
                trimmed.toIntOrNull()?.let { intObjectValues[obj.objNum] = it }
            }
        }

        // Generate 16-byte random PDF File ID
        val fileId = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val ownerEntry = computeOwnerValue(password, password)
        val fileKey = computeEncryptionKey(password, ownerEntry, PERMISSIONS_P, fileId)
        val userEntry = computeUserValue(fileKey, fileId)

        val maxObjNum = objects.maxOf { it.objNum }
        val encryptObjNum = maxObjNum + 1
        val totalSize = encryptObjNum + 1

        val out = ByteArrayOutputStream(raw.size + 2048)
        out.write("%PDF-1.4\n".toByteArray(Charsets.ISO_8859_1))
        out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        val offsets = HashMap<Int, Pair<Int, Int>>() // objNum -> (offset, genNum)

        for (obj in objects.sortedBy { it.objNum }) {
            val objKey = computeObjectKey(fileKey, obj.objNum, obj.genNum)
            val encBody = encryptObjectBody(obj.body, objKey, intObjectValues)
            offsets[obj.objNum] = out.size() to obj.genNum
            out.write("${obj.objNum} ${obj.genNum} obj\n".toByteArray(Charsets.ISO_8859_1))
            out.write(encBody)
            if (encBody.isEmpty() || encBody.last() != '\n'.code.toByte()) {
                out.write('\n'.code)
            }
            out.write("endobj\n".toByteArray(Charsets.ISO_8859_1))
        }

        // Append unencrypted /Encrypt dictionary object
        offsets[encryptObjNum] = out.size() to 0
        val encDict = buildString {
            append("$encryptObjNum 0 obj\n")
            append("<<\n")
            append("/Filter /Standard\n")
            append("/V 2\n")
            append("/R 3\n")
            append("/Length 128\n")
            append("/P $PERMISSIONS_P\n")
            append("/O <${toHex(ownerEntry)}>\n")
            append("/U <${toHex(userEntry)}>\n")
            append(">>\n")
            append("endobj\n")
        }
        out.write(encDict.toByteArray(Charsets.ISO_8859_1))

        // Build clean classic PDF 1.4 xref table
        val xrefOffset = out.size()
        out.write("xref\n0 $totalSize\n".toByteArray(Charsets.ISO_8859_1))
        out.write("0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
        for (i in 1 until totalSize) {
            val entry = offsets[i]
            if (entry != null) {
                val line = String.format(Locale.US, "%010d %05d n \n", entry.first, entry.second)
                out.write(line.toByteArray(Charsets.ISO_8859_1))
            } else {
                out.write("0000000000 65535 f \n".toByteArray(Charsets.ISO_8859_1))
            }
        }

        val idHex = toHex(fileId)
        val trailer = buildString {
            append("trailer\n<<\n")
            append("/Size $totalSize\n")
            append("/Root $rootRef\n")
            if (infoRef != null) {
                append("/Info $infoRef\n")
            }
            append("/Encrypt $encryptObjNum 0 R\n")
            append("/ID [<$idHex> <$idHex>]\n")
            append(">>\n")
            append("startxref\n")
            append("$xrefOffset\n")
            append("%%EOF\n")
        }
        out.write(trailer.toByteArray(Charsets.ISO_8859_1))
        return out.toByteArray()
    }

    // ISO 32000-1 Algorithm 3.3: Compute /O (32 bytes) for R=3, 128-bit
    private fun computeOwnerValue(ownerPwd: String, userPwd: String): ByteArray {
        val paddedOwner = padPassword(ownerPwd.ifEmpty { userPwd })
        var hash = md5(paddedOwner)
        repeat(50) {
            hash = md5(hash)
        }
        val baseKey = hash.copyOf(16)
        var data = padPassword(userPwd)
        for (i in 0 until 20) {
            val iterKey = ByteArray(16) { idx -> (baseKey[idx].toInt() xor i).toByte() }
            data = rc4(iterKey, data)
        }
        return data
    }

    // ISO 32000-1 Algorithm 3.2: Compute 16-byte file encryption key for R=3, 128-bit
    private fun computeEncryptionKey(
        userPwd: String,
        ownerEntry: ByteArray,
        permissions: Int,
        fileId: ByteArray
    ): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(padPassword(userPwd))
        md.update(ownerEntry)
        md.update(
            byteArrayOf(
                (permissions and 0xFF).toByte(),
                ((permissions ushr 8) and 0xFF).toByte(),
                ((permissions ushr 16) and 0xFF).toByte(),
                ((permissions ushr 24) and 0xFF).toByte()
            )
        )
        md.update(fileId)
        var hash = md.digest()
        repeat(50) {
            hash = md5(hash.copyOf(16))
        }
        return hash.copyOf(16)
    }

    // ISO 32000-1 Algorithm 3.5: Compute /U (32 bytes) for R=3, 128-bit
    private fun computeUserValue(fileKey: ByteArray, fileId: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(PADDING)
        md.update(fileId)
        var data = md.digest()
        for (i in 0 until 20) {
            val iterKey = ByteArray(16) { idx -> (fileKey[idx].toInt() xor i).toByte() }
            data = rc4(iterKey, data)
        }
        val out = ByteArray(32)
        System.arraycopy(data, 0, out, 0, 16)
        return out
    }

    // ISO 32000-1 Algorithm 3.1: Derive per-object RC4 key (16 bytes for 128-bit file key)
    private fun computeObjectKey(fileKey: ByteArray, objNum: Int, genNum: Int): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(fileKey)
        md.update(
            byteArrayOf(
                (objNum and 0xFF).toByte(),
                ((objNum ushr 8) and 0xFF).toByte(),
                ((objNum ushr 16) and 0xFF).toByte(),
                (genNum and 0xFF).toByte(),
                ((genNum ushr 8) and 0xFF).toByte()
            )
        )
        return md.digest().copyOf(16)
    }

    private fun padPassword(pwd: String): ByteArray {
        require(pwd.all { it.code in 0x00..0xFF }) { "PDF password contains unsupported non-Latin-1 characters." }
        val bytes = pwd.toByteArray(Charsets.ISO_8859_1)
        val out = ByteArray(32)
        val len = minOf(bytes.size, 32)
        System.arraycopy(bytes, 0, out, 0, len)
        if (len < 32) {
            System.arraycopy(PADDING, 0, out, len, 32 - len)
        }
        return out
    }

    private fun md5(input: ByteArray): ByteArray =
        MessageDigest.getInstance("MD5").digest(input)

    private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val tmp = s[i]
            s[i] = s[j]
            s[j] = tmp
        }
        val out = ByteArray(data.size)
        var i = 0
        j = 0
        for (k in data.indices) {
            i = (i + 1) and 0xFF
            j = (j + s[i]) and 0xFF
            val tmp = s[i]
            s[i] = s[j]
            s[j] = tmp
            val keystreamByte = s[(s[i] + s[j]) and 0xFF]
            out[k] = ((data[k].toInt() and 0xFF) xor keystreamByte).toByte()
        }
        return out
    }

    private fun toHex(bytes: ByteArray): String {
        val hex = "0123456789ABCDEF"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4])
            sb.append(hex[v and 0x0F])
        }
        return sb.toString()
    }

    private fun extractTrailerRef(raw: ByteArray, key: String): String? {
        val text = String(raw, Charsets.ISO_8859_1)
        val trailerIdx = text.lastIndexOf("trailer")
        val searchRegion = if (trailerIdx >= 0) text.substring(trailerIdx) else text
        val regex = Regex("""${Regex.escape(key)}\s+(\d+\s+\d+\s+R)""")
        return regex.find(searchRegion)?.groupValues?.getOrNull(1)
    }

    // Parses all indirect objects ("N G obj ... endobj") respecting exact binary stream lengths
    private fun parseIndirectObjects(raw: ByteArray): List<ParsedObject> {
        val text = String(raw, Charsets.ISO_8859_1)
        val xrefPos = text.lastIndexOf("\nxref").let { if (it >= 0) it else text.length }
        val headerRegex = Regex("""(?:^|[\r\n])(\d+)\s+(\d+)\s+obj(?:\r\n|\n|\r|\s)""")

        // Quick first pass to capture simple integer objects for indirect /Length lookup
        val simpleIntRegex = Regex("""(?:^|[\r\n])(\d+)\s+0\s+obj\s+(\d+)\s+endobj""")
        val intLookup = HashMap<Int, Int>()
        simpleIntRegex.findAll(text.substring(0, xrefPos)).forEach { m ->
            val num = m.groupValues[1].toIntOrNull()
            val value = m.groupValues[2].toIntOrNull()
            if (num != null && value != null) intLookup[num] = value
        }

        val results = mutableListOf<ParsedObject>()
        var cursor = 0
        while (cursor < xrefPos) {
            val match = headerRegex.find(text, cursor) ?: break
            if (match.range.first >= xrefPos) break

            val objNum = match.groupValues[1].toInt()
            val genNum = match.groupValues[2].toInt()
            val bodyStart = match.range.last + 1

            // Find where this object ends — skip safely over binary stream bytes if present
            val nextStreamIdx = findStreamKeywordInObject(raw, bodyStart, xrefPos)
            val bodyEnd: Int
            if (nextStreamIdx >= 0) {
                val dictStr = String(raw, bodyStart, nextStreamIdx - bodyStart, Charsets.ISO_8859_1)
                val streamDataStart = skipStreamHeaderEol(raw, nextStreamIdx + 6)
                val declaredLen = resolveStreamLength(dictStr, intLookup)
                val endStreamIdx = if (declaredLen != null && declaredLen >= 0 && declaredLen <= xrefPos - streamDataStart) {
                    findBytes(raw, "endstream".toByteArray(Charsets.ISO_8859_1), streamDataStart + declaredLen, xrefPos)
                } else {
                    findBytes(raw, "endstream".toByteArray(Charsets.ISO_8859_1), streamDataStart, xrefPos)
                }
                if (endStreamIdx < 0) break
                val endObjIdx = findBytes(raw, "endobj".toByteArray(Charsets.ISO_8859_1), endStreamIdx + 9, xrefPos)
                if (endObjIdx < 0) break
                bodyEnd = endObjIdx
                cursor = endObjIdx + 6
            } else {
                val endObjIdx = findBytes(raw, "endobj".toByteArray(Charsets.ISO_8859_1), bodyStart, xrefPos)
                if (endObjIdx < 0) break
                bodyEnd = endObjIdx
                cursor = endObjIdx + 6
            }

            if (bodyEnd >= bodyStart) {
                val body = raw.copyOfRange(bodyStart, bodyEnd)
                results.add(ParsedObject(objNum, genNum, body))
            }
        }
        return results
    }

    // Encrypts all PDF strings (literal/hex) in the dictionary/array section + binary payload of any stream
    private fun encryptObjectBody(
        body: ByteArray,
        objKey: ByteArray,
        intLookup: Map<Int, Int>
    ): ByteArray {
        val streamIdx = findStreamKeywordInObject(body, 0, body.size)
        if (streamIdx < 0) {
            return encryptStringsInNonStream(body, objKey)
        }

        val dictPart = body.copyOfRange(0, streamIdx)
        val dictStr = String(dictPart, Charsets.ISO_8859_1)
        val encryptedDict = encryptStringsInNonStream(dictPart, objKey)

        val streamDataStart = skipStreamHeaderEol(body, streamIdx + 6)
        val declaredLen = resolveStreamLength(dictStr, intLookup)
        val endStreamIdx = if (declaredLen != null && streamDataStart + declaredLen <= body.size) {
            findBytes(body, "endstream".toByteArray(Charsets.ISO_8859_1), streamDataStart + declaredLen, body.size)
        } else {
            findBytes(body, "endstream".toByteArray(Charsets.ISO_8859_1), streamDataStart, body.size)
        }
        if (endStreamIdx < 0 || streamDataStart > endStreamIdx) {
            return body
        }

        // Exact stream byte range per ISO 32000-1: use declared /Length if valid, else strip 1 trailing EOL before endstream
        val streamDataEnd = if (declaredLen != null && streamDataStart + declaredLen <= endStreamIdx) {
            streamDataStart + declaredLen
        } else {
            var end = endStreamIdx
            if (end >= streamDataStart + 2 && body[end - 2] == '\r'.code.toByte() && body[end - 1] == '\n'.code.toByte()) {
                end -= 2
            } else if (end >= streamDataStart + 1 && (body[end - 1] == '\n'.code.toByte() || body[end - 1] == '\r'.code.toByte())) {
                end -= 1
            }
            end
        }

        val rawStreamBytes = body.copyOfRange(streamDataStart, streamDataEnd)
        val encryptedStreamBytes = rc4(objKey, rawStreamBytes)

        val out = ByteArrayOutputStream(body.size + 32)
        out.write(encryptedDict)
        out.write(body, streamIdx, streamDataStart - streamIdx)
        out.write(encryptedStreamBytes)
        out.write(body, streamDataEnd, body.size - streamDataEnd)
        return out.toByteArray()
    }

    // Encrypts literal strings (...) and hex strings <...> in non-stream PDF syntax
    private fun encryptStringsInNonStream(data: ByteArray, objKey: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size + 32)
        var i = 0
        val n = data.size
        while (i < n) {
            val b = data[i].toInt() and 0xFF
            when {
                // Comment until EOL
                b == '%'.code -> {
                    while (i < n && data[i] != '\n'.code.toByte() && data[i] != '\r'.code.toByte()) {
                        out.write(data[i].toInt() and 0xFF)
                        i++
                    }
                }
                // Dictionary delimiter << or >>
                b == '<'.code && i + 1 < n && data[i + 1] == '<'.code.toByte() -> {
                    out.write('<'.code)
                    out.write('<'.code)
                    i += 2
                }
                b == '>'.code && i + 1 < n && data[i + 1] == '>'.code.toByte() -> {
                    out.write('>'.code)
                    out.write('>'.code)
                    i += 2
                }
                // Hex string <...>
                b == '<'.code -> {
                    val end = findByte(data, '>'.code.toByte(), i + 1)
                    if (end > i) {
                        val hexBody = String(data, i + 1, end - (i + 1), Charsets.ISO_8859_1)
                            .filter { !it.isWhitespace() }
                        val decoded = decodeHexString(hexBody)
                        if (decoded != null) {
                            val enc = rc4(objKey, decoded)
                            out.write('<'.code)
                            out.write(toHex(enc).toByteArray(Charsets.ISO_8859_1))
                            out.write('>'.code)
                            i = end + 1
                        } else {
                            out.write(b)
                            i++
                        }
                    } else {
                        out.write(b)
                        i++
                    }
                }
                // Literal string (...) with nested parens and backslash escapes
                b == '('.code -> {
                    val parsed = readLiteralString(data, i)
                    if (parsed != null) {
                        val (rawStringBytes, nextIdx) = parsed
                        val enc = rc4(objKey, rawStringBytes)
                        // Emit as clean PDF hex string (100% immune to escaping issues!)
                        out.write('<'.code)
                        out.write(toHex(enc).toByteArray(Charsets.ISO_8859_1))
                        out.write('>'.code)
                        i = nextIdx
                    } else {
                        out.write(b)
                        i++
                    }
                }
                else -> {
                    out.write(b)
                    i++
                }
            }
        }
        return out.toByteArray()
    }

    private fun readLiteralString(data: ByteArray, startIdx: Int): Pair<ByteArray, Int>? {
        val buf = ByteArrayOutputStream()
        var i = startIdx + 1
        var depth = 1
        val n = data.size
        while (i < n && depth > 0) {
            val ch = data[i].toInt() and 0xFF
            when (ch) {
                '\\'.code -> {
                    if (i + 1 >= n) return null
                    val next = data[i + 1].toInt() and 0xFF
                    when (next) {
                        'n'.code -> { buf.write('\n'.code); i += 2 }
                        'r'.code -> { buf.write('\r'.code); i += 2 }
                        't'.code -> { buf.write('\t'.code); i += 2 }
                        'b'.code -> { buf.write(0x08); i += 2 }
                        'f'.code -> { buf.write(0x0C); i += 2 }
                        '('.code, ')'.code, '\\'.code -> { buf.write(next); i += 2 }
                        '\r'.code -> {
                            i += if (i + 2 < n && data[i + 2] == '\n'.code.toByte()) 3 else 2
                        }
                        '\n'.code -> { i += 2 }
                        in '0'.code..'7'.code -> {
                            var oct = next - '0'.code
                            var consumed = 2
                            if (i + 2 < n && data[i + 2] in '0'.code.toByte()..'7'.code.toByte()) {
                                oct = (oct shl 3) + (data[i + 2] - '0'.code.toByte())
                                consumed++
                                if (i + 3 < n && data[i + 3] in '0'.code.toByte()..'7'.code.toByte()) {
                                    oct = (oct shl 3) + (data[i + 3] - '0'.code.toByte())
                                    consumed++
                                }
                            }
                            buf.write(oct and 0xFF)
                            i += consumed
                        }
                        else -> { buf.write(next); i += 2 }
                    }
                }
                '('.code -> {
                    depth++
                    buf.write(ch)
                    i++
                }
                ')'.code -> {
                    depth--
                    if (depth > 0) buf.write(ch)
                    i++
                }
                else -> {
                    buf.write(ch)
                    i++
                }
            }
        }
        return if (depth == 0) buf.toByteArray() to i else null
    }

    private fun decodeHexString(hex: String): ByteArray? {
        if (hex.isEmpty()) return ByteArray(0)
        val padded = if (hex.length % 2 == 1) "${hex}0" else hex
        val out = ByteArray(padded.length / 2)
        for (idx in out.indices) {
            val hi = Character.digit(padded[idx * 2], 16)
            val lo = Character.digit(padded[idx * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[idx] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun resolveStreamLength(dictStr: String, intLookup: Map<Int, Int>): Int? {
        val indirectMatch = Regex("""/Length\s+(\d+)\s+0\s+R""").find(dictStr)
        if (indirectMatch != null) {
            val refObj = indirectMatch.groupValues[1].toIntOrNull()
            return if (refObj != null) intLookup[refObj] else null
        }
        val directMatch = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""").find(dictStr)
        return directMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    // Finds the PDF "stream" keyword inside an object body BEFORE any "endobj"
    private fun findStreamKeywordInObject(raw: ByteArray, start: Int, limit: Int): Int {
        val streamBytes = "stream".toByteArray(Charsets.ISO_8859_1)
        val endObjBytes = "endobj".toByteArray(Charsets.ISO_8859_1)
        val endObjPos = findBytes(raw, endObjBytes, start, limit).let { if (it < 0) limit else it }
        var searchPos = start
        while (searchPos < endObjPos) {
            val idx = findBytes(raw, streamBytes, searchPos, endObjPos)
            if (idx < 0) return -1
            val beforeOk = idx == start || isPdfDelimiterOrSpace(raw[idx - 1])
            val afterPos = idx + 6
            val afterOk = afterPos < endObjPos && (
                raw[afterPos] == '\n'.code.toByte() ||
                    (raw[afterPos] == '\r'.code.toByte() && afterPos + 1 < endObjPos && raw[afterPos + 1] == '\n'.code.toByte())
                )
            if (beforeOk && afterOk) return idx
            searchPos = idx + 6
        }
        return -1
    }

    private fun skipStreamHeaderEol(raw: ByteArray, afterStreamIdx: Int): Int {
        if (afterStreamIdx + 1 < raw.size && raw[afterStreamIdx] == '\r'.code.toByte() && raw[afterStreamIdx + 1] == '\n'.code.toByte()) {
            return afterStreamIdx + 2
        }
        if (afterStreamIdx < raw.size && (raw[afterStreamIdx] == '\n'.code.toByte() || raw[afterStreamIdx] == '\r'.code.toByte())) {
            return afterStreamIdx + 1
        }
        return afterStreamIdx
    }

    private fun isPdfDelimiterOrSpace(b: Byte): Boolean {
        val c = b.toInt() and 0xFF
        return c == ' '.code || c == '\n'.code || c == '\r'.code || c == '\t'.code || c == '>'.code
    }

    private fun findByte(data: ByteArray, target: Byte, start: Int): Int {
        for (i in start until data.size) {
            if (data[i] == target) return i
        }
        return -1
    }

    private fun findBytes(data: ByteArray, needle: ByteArray, start: Int, limit: Int): Int {
        val maxStart = minOf(limit, data.size) - needle.size
        if (maxStart < start) return -1
        val first = needle[0]
        outer@ for (i in start..maxStart) {
            if (data[i] != first) continue
            for (j in 1 until needle.size) {
                if (data[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
