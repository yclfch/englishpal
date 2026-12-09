package com.wordlens.dict.mdict

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.Adler32
import java.util.zip.Deflater

class MdictParserTest {

    private fun zlibCompress(raw: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(raw)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun wrapBlock(raw: ByteArray): ByteArray {
        val compressed = zlibCompress(raw)
        val adler = Adler32().apply { update(raw) }.value.toInt()
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { dos ->
            dos.writeInt(0x02000000) // zlib
            dos.writeInt(adler)
            dos.write(compressed)
        }
        return baos.toByteArray()
    }

    private fun buildSyntheticMdxV2(entries: List<Pair<String, String>>): File {
        val headerStr = """<Dictionary GeneratedByEngineVersion="2.0" Encrypted="0" Encoding="UTF-8" Title="TestDict" Description="UnitTest"/>"""
        val headerBytes = (headerStr + "\u0000").toByteArray(Charsets.UTF_16LE)
        val headerAdler = Adler32().apply { update(headerBytes) }.value.toInt()

        // Build record stream + key block
        val recordStream = ByteArrayOutputStream()
        val keyBlockStream = ByteArrayOutputStream()
        val keyDos = DataOutputStream(keyBlockStream)

        for ((word, def) in entries) {
            val offset = recordStream.size().toLong()
            recordStream.write((def + "\u0000").toByteArray(Charsets.UTF_8))
            keyDos.writeLong(offset)
            keyDos.write(word.toByteArray(Charsets.UTF_8))
            keyDos.writeByte(0)
        }
        keyDos.flush()

        val rawKeyBlock = keyBlockStream.toByteArray()
        val compKeyBlock = wrapBlock(rawKeyBlock)

        val firstWord = entries.first().first.toByteArray(Charsets.UTF_8)
        val lastWord = entries.last().first.toByteArray(Charsets.UTF_8)
        val kbiRaw = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { dos ->
                dos.writeLong(entries.size.toLong())
                dos.writeShort(firstWord.size)
                dos.write(firstWord)
                dos.writeByte(0)
                dos.writeShort(lastWord.size)
                dos.write(lastWord)
                dos.writeByte(0)
                dos.writeLong(compKeyBlock.size.toLong())
                dos.writeLong(rawKeyBlock.size.toLong())
            }
        }.toByteArray()
        val compKbi = wrapBlock(kbiRaw)

        val rawRecordData = recordStream.toByteArray()
        val compRecordBlock = wrapBlock(rawRecordData)

        val keyHeader = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { dos ->
                dos.writeLong(1L) // numKeyBlocks
                dos.writeLong(entries.size.toLong()) // numEntries
                dos.writeLong(kbiRaw.size.toLong()) // keyBlockInfoDecompSize
                dos.writeLong(compKbi.size.toLong()) // keyBlockInfoSize
                dos.writeLong(compKeyBlock.size.toLong()) // keyBlockSize
            }
        }.toByteArray()
        val keyHeaderAdler = Adler32().apply { update(keyHeader) }.value.toInt()

        val outFile = File.createTempFile("synthetic_", ".mdx")
        DataOutputStream(outFile.outputStream().buffered()).use { dos ->
            dos.writeInt(headerBytes.size)
            dos.write(headerBytes)
            dos.writeInt(headerAdler)

            dos.write(keyHeader)
            dos.writeInt(keyHeaderAdler)
            dos.write(compKbi)
            dos.write(compKeyBlock)

            // Record section
            dos.writeLong(1L) // numRecordBlocks
            dos.writeLong(entries.size.toLong()) // numEntries
            dos.writeLong(16L) // recordBlockInfoSize (2 longs)
            dos.writeLong(compRecordBlock.size.toLong()) // recordBlockSize
            dos.writeLong(compRecordBlock.size.toLong())
            dos.writeLong(rawRecordData.size.toLong())
            dos.write(compRecordBlock)
        }
        return outFile
    }

    @Test
    fun testParseAndReadSyntheticMdx() {
        val sampleEntries = listOf(
            "a" to "<b>art.</b> 一个",
            "n" to "<b>abbr.</b> 名词"
        )
        val mdxFile = buildSyntheticMdxV2(sampleEntries)
        try {
            val parsed = MdictParser.parse(mdxFile, isMdd = false)
            assertEquals("TestDict", parsed.header.title)
            assertEquals(2, parsed.entries.size)

            val first = parsed.entries[0]
            assertEquals("a", first.keyText)
            val raw0 = MdictParser.readRecordBytes(mdxFile, parsed.recordBlocks, first.recordOffset, first.recordLength)
            assertEquals("<b>art.</b> 一个", MdictParser.decodeRecordText(raw0, parsed.header))

            val second = parsed.entries[1]
            assertEquals("n", second.keyText)
            val raw1 = MdictParser.readRecordBytes(mdxFile, parsed.recordBlocks, second.recordOffset, second.recordLength)
            assertEquals("<b>abbr.</b> 名词", MdictParser.decodeRecordText(raw1, parsed.header))
        } finally {
            mdxFile.delete()
        }
    }
}
