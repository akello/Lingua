package ru.lingua.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WordListParserTest {
    @Test
    fun parsesTranslationsAndPreservesMultiwordPhrases() {
        val parsed = parseWordList(
            """
            # тип: перевод
            a cake — пирожное, торт
            мороженое; ice cream
            """.trimIndent(),
        )

        assertEquals(WordListType.Translation, parsed.type)
        assertEquals(0, parsed.skippedLines)
        assertEquals(
            listOf(WordPair(0, "пирожное, торт", "a cake"), WordPair(1, "мороженое", "ice cream")),
            parsed.words,
        )
    }

    @Test
    fun skipsRowsWithoutEnglishOnBothSidesOfARelation() {
        val parsed = parseWordList(
            """
            # тип: антонимы
            go up — go down
            left right
            2 — 3
            4 cold
            hot — 5
            """.trimIndent(),
        )

        assertEquals(WordListType.Antonyms, parsed.type)
        assertEquals(3, parsed.skippedLines)
        assertEquals(listOf(WordPair(0, "go up", "go down"), WordPair(1, "left", "right")), parsed.words)
    }

    @Test
    fun stripsLeadingUtf8ByteOrderMark() {
        val text = "# тип: синонимы"
        assertEquals(text, decodeText(("\uFEFF" + text).toByteArray()))
    }

    @Test
    fun bundledDictionariesSupportBothBasketCategories() {
        val files = File("src/main/assets/lists").listFiles { file -> file.extension == "txt" }.orEmpty()
        val parsed = files.map { file -> file.name to parseWordList(decodeText(file.readBytes())) }

        assertTrue("В assets нужны словари переводов", parsed.any { it.second.type == WordListType.Translation })
        for ((name, words) in parsed) {
            assertEquals("Нераспознанные строки в $name", 0, words.skippedLines)
            assertTrue("Слишком мало пар в $name", words.words.size >= 2)
        }
        for (type in listOf(WordListType.Antonyms, WordListType.Synonyms)) {
            val words = parsed.filter { it.second.type == type }.flatMap { it.second.words }
            assertTrue("Для полного раунда нужны хотя бы четыре пары типа $type", words.size >= 4)
        }
    }
}
