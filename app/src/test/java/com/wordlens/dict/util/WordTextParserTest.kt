package com.wordlens.dict.util

import com.wordlens.dict.data.WordFileType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class WordTextParserTest {

    @Test
    fun testExtractWordsFromTxtFormats() {
        val sample = """
            1. a
            2. n
            apple /ˈæp.əl/ n. 苹果
            banana, cherry
            - well-known
        """.trimIndent()

        val words = WordTextParser.extractWords(sample)
        assertEquals(listOf("a", "n", "apple", "banana", "cherry", "well-known"), words)
    }

    @Test
    fun testDocxRoundTripAndDeletion() {
        val tempDocx = File.createTempFile("wordlist_", ".docx")
        try {
            val initial = listOf("a", "n", "apple", "banana")
            WordTextParser.writeWords(tempDocx, WordFileType.DOCX, initial)
            val parsed = WordTextParser.readWords(tempDocx, WordFileType.DOCX)
            assertEquals(initial, parsed)

            val updated = parsed.toMutableList().apply { removeAt(1) }
            WordTextParser.writeWords(tempDocx, WordFileType.DOCX, updated)
            val reRead = WordTextParser.readWords(tempDocx, WordFileType.DOCX)
            assertEquals(listOf("a", "apple", "banana"), reRead)
        } finally {
            tempDocx.delete()
        }
    }
}
