package ru.lingua.app.game

import java.util.Locale

/** Регистр, повторные пробелы и пунктуация не влияют на проверку. */
fun isWrittenAnswerCorrect(answer: String, expected: String): Boolean {
    val normalized = normalizeWrittenAnswer(answer)
    if (normalized.isEmpty()) return false
    // Запятая в предложении («Please, tell me, Ned.») не разделяет варианты ответа.
    val separators = if (expected.any { it in ".!?" }) Regex("[;/]") else Regex("[,;/]")
    val variants = listOf(expected) + expected.split(separators)
    return variants.any { normalizeWrittenAnswer(it) == normalized }
}

private fun normalizeWrittenAnswer(text: String): String =
    text.lowercase(Locale.ROOT)
        .replace(Regex("[’‘]"), "'")
        .replace(Regex("[^\\p{L}\\p{N}'\\s-]"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
