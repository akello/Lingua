package ru.lingua.app.game

import java.util.Locale

/** Регистр, повторные пробелы и пунктуация не влияют на проверку. */
fun isWrittenAnswerCorrect(answer: String, expected: String): Boolean {
    val normalized = normalizeWrittenAnswer(answer)
    if (normalized.isEmpty()) return false
    val variants = listOf(expected) + expected.split(Regex("[,;/]"))
    return variants.any { normalizeWrittenAnswer(it) == normalized }
}

private fun normalizeWrittenAnswer(text: String): String =
    text.lowercase(Locale.ROOT)
        .replace(Regex("[’‘]"), "'")
        .replace(Regex("[^\\p{L}\\p{N}'\\s-]"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
