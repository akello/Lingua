package ru.lingua.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LessonVocabularyTest {
    @Test
    fun bundledVocabularyKeepsSourceLessonsSeparate() {
        val lessons = File("src/main/assets/lessons/vocabulary.tsv").useLines { parseLessonVocabulary(it) }
        val byNumber = lessons.associateBy { it.number }
        assertEquals(
            listOf("9.2", "10.1", "10.2", "11.1", "11.2", "12.1", "12.2", "13.1", "13.2"),
            lessons.map { it.number },
        )
        assertEquals(listOf(17, 13, 16, 20, 18, 13, 19, 28, 11), lessons.map { it.words.size })
        assertTrue(byNumber.getValue("9.2").words.any { it.en == "box" })
        assertFalse(byNumber.getValue("10.1").words.any { it.en == "box" })
        assertTrue(byNumber.getValue("10.1").words.any { it.en == "What a shame!" })
        assertTrue(byNumber.getValue("12.2").words.any { it.en == "living-room" })
        assertTrue(byNumber.getValue("13.2").words.any { it.en == "wonderful" })
        assertFalse(byNumber.getValue("13.2").words.any { it.en == "Would you like a biscuit?" })
    }

    @Test
    fun preservesPhrasePunctuationAndTranslation() {
        val lessons = parseLessonVocabulary(sequenceOf("# source", "11.1\tThat's enough, sir!\tДостаточно, сэр!"))
        assertEquals(WordPair(0, "Достаточно, сэр!", "That's enough, sir!"), lessons.single().words.single())
    }
}
