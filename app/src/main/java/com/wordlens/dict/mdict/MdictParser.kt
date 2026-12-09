package com.wordlens.dict.mdict

import org.anarres.lzo.LzoAlgorithm
import org.anarres.lzo.LzoDecompressor
import org.anarres.lzo.LzoLibrary
import org.anarres.lzo.lzo_uintp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.util.zip.Inflater

data class MdictHeader(
    val title: String,
    val description: String,
    val encodingName: String,
    val version: Float,
    val encryptedFlags: Int,
    val styleSheet: Map<String, Pair<String, String>>
) {
    val numberWidth: Int get() = if (version >= 2.0f) 8 else 4
    val charset: Charset
        get() = when (encodingName.uppercase()) {
            "UTF-16", "UTF-16LE" -> Charsets.UTF_16LE
            "UTF-16BE" -> Charsets.UTF_16BE
            "GBK", "GB2312", "GB18030" -> runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.UTF_8)
            "BIG5" -> runCatching { Charset.forName("Big5") }.getOrDefault(Charsets.UTF_8)
            else -> Charsets.UTF_8
        }
}

data class RecordBlockInfo(
    val fileOffset: Long,
    val compressedSize: Long,
    val decompressedSize: Long,
    val virtualOffset: Long
)

data class ParsedKeyEntry(
    val keyText: String,
    val recordOffset: Long,
    var recordLength: Long = 0L
)

data class MdictParseResult(
    val header: MdictHeader,
    val entries: List<ParsedKeyEntry>,
    val recordBlocks: List<RecordBlockInfo>,
    val totalRecordDecompressedSize: Long
)

/**
 * Pure-Kotlin parser for MDict (.mdx / .mdd) dictionary & resource archives (v1.2 and v2.0).
 */
object MdictParser {

    private val lzoDecompressor: LzoDecompressor by lazy {
        LzoLibrary.getInstance().newDecompressor(LzoAlgorithm.LZO1X, null)
    }

    fun parse(file: File, isMdd: Boolean): MdictParseResult {
        RandomAccessFile(file, "r").use { raf ->
            val header = readHeader(raf, isMdd)
            val keyBlocksAndRecordOffset = readKeyEntries(raf, header)
            val entries = keyBlocksAndRecordOffset.first
            val recordSectionPos = keyBlocksAndRecordOffset.second

            raf.seek(recordSectionPos)
            val numRecordBlocks = readNumber(raf, header.numberWidth)
            @Suppress("UNUSED_VARIABLE")
            val numEntriesCheck = readNumber(raf, header.numberWidth)
            @Suppress("UNUSED_VARIABLE")
            val recordBlockInfoSize = readNumber(raf, header.numberWidth)
            @Suppress("UNUSED_VARIABLE")
            val recordBlockSize = readNumber(raf, header.numberWidth)

            val rawSizes = ArrayList<Pair<Long, Long>>(numRecordBlocks.toInt().coerceAtLeast(0))
            for (i in 0 until numRecordBlocks) {
                val compSize = readNumber(raf, header.numberWidth)
                val decompSize = readNumber(raf, header.numberWidth)
                rawSizes.add(compSize to decompSize)
            }

            var currentFileOffset = raf.filePointer
            var currentVirtualOffset = 0L
            val recordBlocks = ArrayList<RecordBlockInfo>(rawSizes.size)
            for ((compSize, decompSize) in rawSizes) {
                recordBlocks.add(
                    RecordBlockInfo(
                        fileOffset = currentFileOffset,
                        compressedSize = compSize,
                        decompressedSize = decompSize,
                        virtualOffset = currentVirtualOffset
                    )
                )
                currentFileOffset += compSize
                currentVirtualOffset += decompSize
            }

            assignRecordLengths(entries, currentVirtualOffset)

            return MdictParseResult(
                header = header,
                entries = entries,
                recordBlocks = recordBlocks,
                totalRecordDecompressedSize = currentVirtualOffset
            )
        }
    }

    private fun assignRecordLengths(entries: List<ParsedKeyEntry>, totalDecompressedSize: Long) {
        if (entries.isEmpty()) return
        val order = entries.indices.sortedBy { entries[it].recordOffset }
        var i = 0
        while (i < order.size) {
            val currentOffset = entries[order[i]].recordOffset
            var j = i + 1
            while (j < order.size && entries[order[j]].recordOffset == currentOffset) {
                j++
            }
            val nextOffset = if (j < order.size) {
                entries[order[j]].recordOffset
            } else {
                totalDecompressedSize
            }
            val len = (nextOffset - currentOffset).coerceAtLeast(0L)
            for (k in i until j) {
                entries[order[k]].recordLength = len
            }
            i = j
        }
    }

    fun readRecordBytes(
        file: File,
        recordBlocks: List<RecordBlockInfo>,
        offset: Long,
        length: Long
    ): ByteArray {
        if (length <= 0L || recordBlocks.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream(length.toInt().coerceIn(64, 1024 * 1024))
        var remaining = length
        var curOffset = offset

        var blockIdx = findBlockIndex(recordBlocks, curOffset)
        if (blockIdx < 0) return ByteArray(0)

        RandomAccessFile(file, "r").use { raf ->
            while (remaining > 0L && blockIdx < recordBlocks.size) {
                val block = recordBlocks[blockIdx]
                val compBuf = ByteArray(block.compressedSize.toInt())
                raf.seek(block.fileOffset)
                raf.readFully(compBuf)

                val decompressed = decompressBlock(compBuf, block.decompressedSize.toInt())
                val localStart = (curOffset - block.virtualOffset).toInt().coerceAtLeast(0)
                if (localStart < decompressed.size) {
                    val available = decompressed.size - localStart
                    val toCopy = minOf(available.toLong(), remaining).toInt()
                    out.write(decompressed, localStart, toCopy)
                    remaining -= toCopy
                    curOffset += toCopy
                } else {
                    break
                }
                blockIdx++
            }
        }
        return out.toByteArray()
    }

    fun decodeRecordText(raw: ByteArray, header: MdictHeader): String {
        if (raw.isEmpty()) return ""
        val text = String(raw, header.charset).trimEnd('\u0000')
        return applyStyleSheet(text, header.styleSheet)
    }

    private fun findBlockIndex(blocks: List<RecordBlockInfo>, targetOffset: Long): Int {
        var low = 0
        var high = blocks.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val b = blocks[mid]
            val end = b.virtualOffset + b.decompressedSize
            when {
                targetOffset < b.virtualOffset -> high = mid - 1
                targetOffset >= end -> low = mid + 1
                else -> return mid
            }
        }
        return -1
    }

    private fun readHeader(raf: RandomAccessFile, isMdd: Boolean): MdictHeader {
        raf.seek(0)
        val headerSizeBytes = ByteArray(4)
        raf.readFully(headerSizeBytes)
        val headerByteLen = ByteBuffer.wrap(headerSizeBytes).order(ByteOrder.BIG_ENDIAN).int

        val headerBytes = ByteArray(headerByteLen)
        raf.readFully(headerBytes)
        // Skip 4-byte Adler32 checksum
        raf.skipBytes(4)

        val headerXml = String(headerBytes, Charsets.UTF_16LE).trimEnd('\u0000', ' ', '\r', '\n')
        val attrs = parseHeaderAttributes(headerXml)

        val version = attrs["GeneratedByEngineVersion"]?.toFloatOrNull() ?: 2.0f
        val encAttr = attrs["Encrypted"]?.trim().orEmpty()
        val encryptedFlags = when {
            encAttr.equals("Yes", ignoreCase = true) -> 1
            encAttr.equals("No", ignoreCase = true) || encAttr.isEmpty() -> 0
            else -> encAttr.toIntOrNull() ?: 0
        }

        val rawEncoding = attrs["Encoding"]?.trim().orEmpty()
        val encodingName = when {
            isMdd -> "UTF-16LE"
            rawEncoding.isEmpty() -> "UTF-8"
            rawEncoding.equals("UTF-16", ignoreCase = true) -> "UTF-16LE"
            else -> rawEncoding
        }

        val title = unescapeXml(attrs["Title"].orEmpty()).ifBlank { "MDict 词典" }
        val description = unescapeXml(attrs["Description"].orEmpty())
        val styleSheet = parseStyleSheet(attrs["StyleSheet"].orEmpty())

        return MdictHeader(
            title = title,
            description = description,
            encodingName = encodingName,
            version = version,
            encryptedFlags = encryptedFlags,
            styleSheet = styleSheet
        )
    }

    private fun readKeyEntries(
        raf: RandomAccessFile,
        header: MdictHeader
    ): Pair<List<ParsedKeyEntry>, Long> {
        val numKeyBlocks: Long
        val numEntries: Long
        @Suppress("UNUSED_VARIABLE")
        val keyBlockInfoDecompSize: Long
        val keyBlockInfoSize: Long
        val keyBlockSize: Long

        if (header.version >= 2.0f) {
            numKeyBlocks = raf.readLong()
            numEntries = raf.readLong()
            keyBlockInfoDecompSize = raf.readLong()
            keyBlockInfoSize = raf.readLong()
            keyBlockSize = raf.readLong()
            raf.skipBytes(4) // 4-byte adler32 checksum of the 40-byte key header
        } else {
            numKeyBlocks = raf.readInt().toLong() and 0xFFFFFFFFL
            numEntries = raf.readInt().toLong() and 0xFFFFFFFFL
            keyBlockInfoDecompSize = 0L
            keyBlockInfoSize = raf.readInt().toLong() and 0xFFFFFFFFL
            keyBlockSize = raf.readInt().toLong() and 0xFFFFFFFFL
        }

        val keyBlockInfoComp = ByteArray(keyBlockInfoSize.toInt())
        raf.readFully(keyBlockInfoComp)

        val keyBlockInfo = decodeKeyBlockInfo(keyBlockInfoComp, header, keyBlockInfoDecompSize.toInt())
        val blockInfos = parseKeyBlockInfoList(keyBlockInfo, numKeyBlocks.toInt(), header)

        val entries = ArrayList<ParsedKeyEntry>(numEntries.toInt().coerceAtLeast(16))
        val unitSize = if (header.charset == Charsets.UTF_16LE || header.charset == Charsets.UTF_16BE) 2 else 1

        val keySectionStart = raf.filePointer
        for ((compSize, decompSize) in blockInfos) {
            val compBlock = ByteArray(compSize.toInt())
            raf.readFully(compBlock)
            val decompressed = decompressBlock(compBlock, decompSize.toInt())
            extractKeysFromBlock(decompressed, header.numberWidth, unitSize, header.charset, entries)
        }

        // Ensure file pointer sits exactly after keyBlockSize even if padding existed
        val expectedEnd = keySectionStart + keyBlockSize
        if (raf.filePointer != expectedEnd) {
            raf.seek(expectedEnd)
        }
        return entries to raf.filePointer
    }

    private fun decodeKeyBlockInfo(comp: ByteArray, header: MdictHeader, expectedSize: Int): ByteArray {
        if (header.version < 2.0f) {
            return comp
        }
        val compType = comp[0].toInt() and 0xFF
        val payload = if ((header.encryptedFlags and 2) != 0) {
            Ripemd128.mdxDecrypt(comp)
        } else {
            comp.copyOfRange(8, comp.size)
        }
        return decompressPayload(compType, payload, expectedSize = expectedSize)
    }

    private fun parseKeyBlockInfoList(
        data: ByteArray,
        numKeyBlocks: Int,
        header: MdictHeader
    ): List<Pair<Long, Long>> {
        val result = ArrayList<Pair<Long, Long>>(numKeyBlocks.coerceAtLeast(0))
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        val unitSize = if (header.charset == Charsets.UTF_16LE || header.charset == Charsets.UTF_16BE) 2 else 1
        val textTerm = if (header.version >= 2.0f) 1 else 0

        while (buf.hasRemaining() && result.size < numKeyBlocks) {
            // entry count in this block
            readBufNumber(buf, header.numberWidth)

            val firstSize = if (header.version >= 2.0f) {
                buf.short.toInt() and 0xFFFF
            } else {
                buf.get().toInt() and 0xFF
            }
            val skipFirst = (firstSize + textTerm) * unitSize
            buf.position((buf.position() + skipFirst).coerceAtMost(buf.limit()))

            val lastSize = if (header.version >= 2.0f) {
                buf.short.toInt() and 0xFFFF
            } else {
                buf.get().toInt() and 0xFF
            }
            val skipLast = (lastSize + textTerm) * unitSize
            buf.position((buf.position() + skipLast).coerceAtMost(buf.limit()))

            val compSize = readBufNumber(buf, header.numberWidth)
            val decompSize = readBufNumber(buf, header.numberWidth)
            result.add(compSize to decompSize)
        }
        return result
    }

    private fun extractKeysFromBlock(
        block: ByteArray,
        numberWidth: Int,
        unitSize: Int,
        charset: Charset,
        out: MutableList<ParsedKeyEntry>
    ) {
        var pos = 0
        while (pos + numberWidth <= block.size) {
            val recordOffset = readArrayNumber(block, pos, numberWidth)
            pos += numberWidth

            var keyEnd = pos
            if (unitSize == 2) {
                while (keyEnd + 1 < block.size) {
                    if (block[keyEnd].toInt() == 0 && block[keyEnd + 1].toInt() == 0) {
                        break
                    }
                    keyEnd += 2
                }
                val keyText = String(block, pos, (keyEnd - pos).coerceAtLeast(0), charset)
                out.add(ParsedKeyEntry(keyText = keyText, recordOffset = recordOffset))
                pos = (keyEnd + 2).coerceAtMost(block.size)
            } else {
                while (keyEnd < block.size && block[keyEnd].toInt() != 0) {
                    keyEnd++
                }
                val keyText = String(block, pos, (keyEnd - pos).coerceAtLeast(0), charset)
                out.add(ParsedKeyEntry(keyText = keyText, recordOffset = recordOffset))
                pos = (keyEnd + 1).coerceAtMost(block.size)
            }
        }
    }

    private fun decompressBlock(compBlock: ByteArray, expectedSize: Int): ByteArray {
        if (compBlock.size < 8) return compBlock
        val compType = compBlock[0].toInt() and 0xFF
        val payload = compBlock.copyOfRange(8, compBlock.size)
        return decompressPayload(compType, payload, expectedSize)
    }

    private fun decompressPayload(compType: Int, payload: ByteArray, expectedSize: Int): ByteArray {
        return when (compType) {
            0 -> payload
            1 -> {
                val targetSize = if (expectedSize > 0) expectedSize else (payload.size * 8).coerceAtLeast(4096)
                val dst = ByteArray(targetSize)
                val outLen = lzo_uintp(dst.size)
                lzoDecompressor.decompress(payload, 0, payload.size, dst, 0, outLen)
                if (outLen.value == dst.size) dst else dst.copyOf(outLen.value)
            }
            2 -> inflateZlib(payload, expectedSize)
            else -> payload
        }
    }

    private fun inflateZlib(data: ByteArray, expectedSize: Int): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(data)
            val initCap = if (expectedSize > 0) expectedSize else (data.size * 4).coerceAtLeast(1024)
            val baos = ByteArrayOutputStream(initCap)
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    baos.write(buffer, 0, count)
                } else {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                }
            }
            return baos.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun readNumber(raf: RandomAccessFile, width: Int): Long {
        return if (width == 8) raf.readLong() else (raf.readInt().toLong() and 0xFFFFFFFFL)
    }

    private fun readBufNumber(buf: ByteBuffer, width: Int): Long {
        return if (width == 8) buf.long else (buf.int.toLong() and 0xFFFFFFFFL)
    }

    private fun readArrayNumber(arr: ByteArray, offset: Int, width: Int): Long {
        var res = 0L
        for (i in 0 until width) {
            res = (res shl 8) or (arr[offset + i].toLong() and 0xFFL)
        }
        return res
    }

    private fun parseHeaderAttributes(xml: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val regex = Regex("""(\w+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
        for (m in regex.findAll(xml)) {
            val value = if (m.groupValues[2].isNotEmpty() || xml.contains("${m.groupValues[1]}=\"")) {
                m.groupValues[2]
            } else {
                m.groupValues[3]
            }
            map[m.groupValues[1]] = value
        }
        return map
    }

    private fun unescapeXml(s: String): String {
        return s.replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }

    private fun parseStyleSheet(raw: String): Map<String, Pair<String, String>> {
        if (raw.isBlank()) return emptyMap()
        val lines = raw.replace("\r\n", "\n").split("\n")
        val map = LinkedHashMap<String, Pair<String, String>>()
        var i = 0
        while (i + 2 < lines.size) {
            val id = lines[i].trim()
            val prefix = lines[i + 1]
            val suffix = lines[i + 2]
            if (id.isNotEmpty()) {
                map[id] = prefix to suffix
            }
            i += 3
        }
        return map
    }

    private fun applyStyleSheet(text: String, styleSheet: Map<String, Pair<String, String>>): String {
        if (styleSheet.isEmpty() || !text.contains('`')) return text
        val regex = Regex("`(\\d+)`([^`]*)")
        return regex.replace(text) { m ->
            val id = m.groupValues[1]
            val content = m.groupValues[2]
            val style = styleSheet[id]
            if (style != null) "${style.first}$content${style.second}" else m.value
        }
    }
}
