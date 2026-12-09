package com.wordlens.dict.util

import com.wordlens.dict.data.WordFileType
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Node

/**
 * Parses and writes .txt, .docx, and legacy .doc word source files.
 */
object WordTextParser {

    private val LEADING_INDEX_REGEX = Regex("""^\s*(?:\d+\s*[.、)\]]\s*|[-*•]\s+)""")
    private val WORD_TOKEN_REGEX = Regex("""[A-Za-z]+(?:['’-][A-Za-z]+)*""")
    private val HAS_CJK_REGEX = Regex("""[\u4E00-\u9FFF]""")

    fun readWords(file: File, type: WordFileType): List<String> {
        val rawText = when (type) {
            WordFileType.TXT -> decodeTextBytes(file.readBytes())
            WordFileType.DOCX -> readDocxText(file)
            WordFileType.DOC -> readLegacyDocText(file.readBytes())
        }
        return extractWords(rawText)
    }

    fun writeWords(file: File, type: WordFileType, words: List<String>) {
        when (type) {
            WordFileType.DOCX -> writeDocx(file, words)
            WordFileType.TXT, WordFileType.DOC -> {
                val content = words.joinToString("\n")
                file.writeText(content, Charsets.UTF_8)
            }
        }
    }

    fun extractWords(rawText: String): List<String> {
        if (rawText.isBlank()) return emptyList()
        val result = ArrayList<String>()
        val lines = rawText.replace("\r\n", "\n").replace('\r', '\n').split('\n')

        for (rawLine in lines) {
            val line = rawLine.replace(LEADING_INDEX_REGEX, "").trim()
            if (line.isEmpty()) continue

            // If line contains CJK meanings or phonetic slashes, keep only the leading English headword(s)
            if (HAS_CJK_REGEX.containsMatchIn(line) || line.contains('/') || line.contains('\t')) {
                val headPart = line.substringBefore('\t').substringBefore('/').trim()
                val firstToken = WORD_TOKEN_REGEX.find(headPart)?.value
                if (!firstToken.isNullOrEmpty()) {
                    result.add(firstToken)
                }
            } else {
                for (match in WORD_TOKEN_REGEX.findAll(line)) {
                    result.add(match.value)
                }
            }
        }
        return result
    }

    fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // BOM detection
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        // Try strict UTF-8 first, then GB18030
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        runCatching {
            return utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }
        val gb = runCatching { Charset.forName("GB18030") }.getOrDefault(Charsets.UTF_8)
        return String(bytes, gb)
    }

    fun readDocxText(file: File): String {
        val sb = StringBuilder()
        ZipInputStream(file.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val xmlBytes = zis.readBytes()
                    parseDocumentXml(xmlBytes, sb)
                    break
                }
                entry = zis.nextEntry
            }
        }
        return sb.toString()
    }

    private fun parseDocumentXml(xmlBytes: ByteArray, out: StringBuilder) {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val paragraphs = doc.getElementsByTagNameNS("*", "p")
        for (i in 0 until paragraphs.length) {
            val pNode = paragraphs.item(i)
            val paraText = StringBuilder()
            collectParagraphText(pNode, paraText)
            val line = paraText.toString().trim()
            if (line.isNotEmpty()) {
                out.append(line).append('\n')
            }
        }
    }

    private fun collectParagraphText(node: Node, out: StringBuilder) {
        if (node.nodeType == Node.ELEMENT_NODE) {
            when (node.localName) {
                "t" -> {
                    out.append(node.textContent.orEmpty())
                    return
                }
                "br", "cr" -> {
                    out.append('\n')
                    return
                }
                "tab" -> {
                    out.append('\t')
                    return
                }
            }
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectParagraphText(children.item(i), out)
        }
    }

    /**
     * Best-effort ASCII/UTF-16LE text extraction for legacy binary .doc files.
     */
    fun readLegacyDocText(bytes: ByteArray): String {
        val sb = StringBuilder()
        val current = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            if (b in 0x20..0x7E || b == 0x0A || b == 0x0D || b == 0x09) {
                current.append(b.toChar())
            } else {
                if (current.length >= 3) {
                    val s = current.toString()
                    if (WORD_TOKEN_REGEX.containsMatchIn(s)) {
                        sb.append(s).append('\n')
                    }
                }
                current.clear()
            }
            i++
        }
        if (current.length >= 3) {
            sb.append(current)
        }
        return sb.toString()
    }

    /**
     * Writes a valid minimal .docx archive containing one paragraph per word.
     */
    fun writeDocx(file: File, words: List<String>) {
        val contentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>
        """.trimIndent()

        val rels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            </Relationships>
        """.trimIndent()

        val docBody = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
            for (word in words) {
                val esc = escapeXml(word)
                append("""<w:p><w:r><w:t xml:space="preserve">$esc</w:t></w:r></w:p>""")
            }
            append("""<w:sectPr/></w:body></w:document>""")
        }

        ZipOutputStream(FileOutputStream(file).buffered()).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(contentTypes.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(rels.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docBody.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
