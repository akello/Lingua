package ru.lingua.app.data

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Результат разбора txt-файла. */
data class ParsedWords(
    val words: List<WordPair>,
    val skippedLines: Int,      // строки, где не нашлось и русского, и английского
    val type: WordListType,     // что за пары в файле: перевод, антонимы или синонимы
)

/**
 * Разбирает txt-файл со словами. Одна строка — одна пара. Подходят любые варианты:
 *
 *     кошка, cat
 *     собака dog
 *     cat - кошка          (порядок не важен)
 *     мороженое; ice cream (фразы из нескольких слов)
 *     ключ = key, clue     (несколько переводов)
 *     # строки с решёткой и пустые строки пропускаются
 *
 * Если русских слов в файле нет совсем (например, список антонимов «stop — go»),
 * парой становятся два английских слова, разделённые запятой или тире.
 *
 * Где русский, а где английский, определяем по буквам (кириллица или латиница),
 * поэтому разделитель может быть любым: запятая, точка с запятой, табуляция,
 * тире, знак «=», «|» или просто пробел.
 */
fun parseWordList(text: String): ParsedWords {
    val words = mutableListOf<WordPair>()
    var skipped = 0
    var type = WordListType.Translation

    for (rawLine in text.lines()) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#")) {
            typeFromComment(line)?.let { type = it }
            continue
        }

        val ruParts = mutableListOf<String>()
        val enParts = mutableListOf<String>()

        for (part in line.split(PART_SEPARATORS)) {
            val tokens = part.split(WHITESPACE).filter { it.isNotBlank() }
            val ru = tokens.filter { it.hasCyrillic() }
            val en = tokens.filter { it.hasLatin() && !it.hasCyrillic() }
            if (ru.isNotEmpty()) ruParts += ru.joinToString(" ")
            if (en.isNotEmpty()) enParts += en.joinToString(" ")
        }

        val ruText = ruParts.joinToString(", ").cleanEdges()
        val enText = enParts.joinToString(", ").cleanEdges()

        if (ruText.isNotEmpty() && enText.isNotEmpty()) {
            words += WordPair(id = words.size, ru = ruText, en = enText)
            continue
        }

        // Список, где русского нет совсем: пара из двух английских слов, например антонимы «stop — go».
        // Слева окажется первое слово строки, справа — второе.
        val englishPair = if (ruText.isEmpty()) splitPairWithoutRussian(line) else null
        if (englishPair != null) {
            words += WordPair(id = words.size, ru = englishPair.first, en = englishPair.second)
        } else {
            skipped++
        }
    }
    return ParsedWords(words, skipped, type)
}

/**
 * Ищет в строке-комментарии пометку вида «# тип: антонимы».
 * Понимает и русские, и английские названия.
 */
private fun typeFromComment(line: String): WordListType? {
    val text = line.removePrefix("#").lowercase()
    if (!text.contains("тип") && !text.contains("type")) return null
    return when {
        text.contains("антоним") || text.contains("antonym") -> WordListType.Antonyms
        text.contains("синоним") || text.contains("synonym") -> WordListType.Synonyms
        text.contains("перевод") || text.contains("translation") -> WordListType.Translation
        else -> null
    }
}

/**
 * Разбирает строку, в которой нет русских слов: «stop — go», «big, small».
 * Нужен явный разделитель или ровно два слова, иначе словосочетание не отличить от пары.
 */
private fun splitPairWithoutRussian(line: String): Pair<String, String>? {
    val parts = line.split(PART_SEPARATORS).map { it.cleanEdges() }.filter { it.isNotEmpty() }
    if (parts.size >= 2) {
        if (parts.any { !it.hasLatin() }) return null
        return parts.first() to parts.drop(1).joinToString(", ")
    }

    val tokens = line.split(WHITESPACE).map { it.cleanEdges() }
    if (tokens.size != 2 || tokens.any { !it.hasLatin() }) return null
    return tokens[0] to tokens[1]
}

/**
 * Превращает байты файла в текст. Обычно файлы в UTF-8,
 * но txt из старого Блокнота Windows бывают в кодировке windows-1251 — поддерживаем оба.
 */
fun decodeText(bytes: ByteArray): String {
    val utf8 = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val text = try {
        utf8.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1251"))
    }
    return text.removePrefix("\uFEFF") // невидимая метка BOM в начале файла
}

// Разделители между частями строки: , ; | = табуляция, а также тире (длинное — всегда, дефис — только с пробелами вокруг)
private val PART_SEPARATORS = Regex("""\s*[,;|=\t]\s*|\s+-\s+|\s*[–—]\s*""")
private val WHITESPACE = Regex("""\s+""")

private fun String.hasCyrillic() = any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.CYRILLIC }
private fun String.hasLatin() = any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
private fun String.cleanEdges() = trim(' ', '.', '"', '«', '»', '“', '”')
