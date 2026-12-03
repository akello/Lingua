package ru.lingua.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LessonVocabulary(val number: String, val words: List<WordPair>)

fun lessonListInfo(number: String) = WordListInfo(
    id = "lesson-$number",
    title = "Урок $number",
    url = null,
)

class LessonVocabularyRepository(context: Context) {
    private val assets = context.applicationContext.assets
    private val lessons by lazy {
        assets.open("lessons/vocabulary.tsv").bufferedReader().use { reader ->
            parseLessonVocabulary(reader.lineSequence())
        }
    }

    suspend fun loadLessons(): List<LessonVocabulary> = withContext(Dispatchers.IO) { lessons }

    suspend fun loadWords(number: String): LoadedWords {
        val lesson = loadLessons().firstOrNull { it.number == number }
            ?: error("Словарь урока $number не найден")
        return LoadedWords(lesson.words, WordSource.Builtin)
    }
}

/** Каждая строка содержит номер урока, английское слово и перевод. */
internal fun parseLessonVocabulary(lines: Sequence<String>): List<LessonVocabulary> {
    val wordsByLesson = linkedMapOf<String, MutableList<WordPair>>()
    for ((index, line) in lines.withIndex()) {
        if (line.isBlank() || line.startsWith("#")) continue
        val fields = line.split('\t').map(String::trim)
        val number = fields.first()
        require(fields.size == 3 && LESSON_NUMBER.matches(number) && fields.drop(1).none(String::isEmpty)) {
            "Неверная строка словаря уроков: ${index + 1}"
        }
        val words = wordsByLesson.getOrPut(number) { mutableListOf() }
        words += WordPair(id = words.size, ru = fields[2], en = fields[1])
    }
    return wordsByLesson.map { (number, words) -> LessonVocabulary(number, words) }
}

private val LESSON_NUMBER = Regex("""[1-9]\d*\.[1-9]\d*""")
