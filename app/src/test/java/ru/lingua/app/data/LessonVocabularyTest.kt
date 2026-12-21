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
            lessons.take(9).map { it.number },
        )
        assertEquals(listOf(17, 13, 16, 20, 18, 13, 19, 28, 11), lessons.take(9).map { it.words.size })
        assertTrue(byNumber.getValue("9.2").words.any { it.en == "box" })
        assertFalse(byNumber.getValue("10.1").words.any { it.en == "box" })
        assertTrue(byNumber.getValue("10.1").words.any { it.en == "What a shame!" })
        assertTrue(byNumber.getValue("12.2").words.any { it.en == "living-room" })
        assertTrue(byNumber.getValue("13.2").words.any { it.en == "wonderful" })
        assertFalse(byNumber.getValue("13.2").words.any { it.en == "Would you like a biscuit?" })
    }

    @Test
    fun semesterTwoKeepsStarredWordsAndDistinctLessonIds() {
        val lessons = File("src/main/assets/lessons/vocabulary.tsv").useLines { parseLessonVocabulary(it) }
        val added = lessons.drop(9)
        val ids = (1..7).flatMap { week -> (1..2).map { "2.$week.$it" } }
        assertEquals(ids, added.map { it.number })
        assertEquals(listOf(15, 15, 9, 21, 26, 14, 12, 22, 22, 24, 26, 37, 39, 33), added.map { it.words.size })
        assertEquals(470, lessons.sumOf { it.words.size })
        val byNumber = added.associateBy { it.number }
        assertFalse(byNumber.getValue("2.1.1").words.any { it.en == "Never mind!" })
        assertFalse(byNumber.getValue("2.3.1").words.any { it.en == "petroleum jelly" })
        assertTrue(byNumber.getValue("2.7.2").words.any { it.en == "Pop" })
        assertTrue(byNumber.getValue("2.7.2").words.any { it.en == "can" && it.ru == "мочь, уметь" })
        assertTrue(byNumber.getValue("2.7.1").words.any { it.en == "can" && it.ru == "банка консервов" })
        assertEquals(byNumber.getValue("2.4.2").words, byNumber.getValue("2.5.1").words)
        assertEquals("Урок 9.2", lessonListInfo("9.2").title)
        assertEquals("Урок 1.1 · 2 семестр", lessonListInfo("2.1.1").title)
        assertEquals("lesson-9.2", lessonListInfo("9.2").id)
    }

    @Test
    fun preservesPhrasePunctuationAndTranslation() {
        val lessons = parseLessonVocabulary(sequenceOf("# source", "11.1\tThat's enough, sir!\tДостаточно, сэр!"))
        assertEquals(WordPair(0, "Достаточно, сэр!", "That's enough, sir!"), lessons.single().words.single())
    }
}
