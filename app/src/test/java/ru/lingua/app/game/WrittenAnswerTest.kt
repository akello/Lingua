package ru.lingua.app.game

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WrittenAnswerTest {
    @Test
    fun acceptsCaseWhitespacePunctuationAndTranslationVariants() {
        assertTrue(isWrittenAnswerCorrect("  ICE   cream! ", "ice cream"))
        assertTrue(isWrittenAnswerCorrect("That’s great", "That's great!"))
        assertTrue(isWrittenAnswerCorrect("clue", "key, clue"))
        assertFalse(isWrittenAnswerCorrect("кошка", "cat"))
        assertFalse(isWrittenAnswerCorrect("cats", "cat"))
        assertFalse(isWrittenAnswerCorrect("!!!", "cat"))
    }

    @Test
    fun commasInsideSentencesDoNotAcceptFragments() {
        assertTrue(isWrittenAnswerCorrect("Please tell me Ned", "Please, tell me, Ned."))
        assertFalse(isWrittenAnswerCorrect("Please", "Please, tell me, Ned."))
        assertFalse(isWrittenAnswerCorrect("sir", "That's enough, sir!"))
        assertTrue(isWrittenAnswerCorrect("Mummy", "Mum, Mummy"))
        assertTrue(isWrittenAnswerCorrect("knock on the door", "knock at the door, knock on the door"))
    }

}
