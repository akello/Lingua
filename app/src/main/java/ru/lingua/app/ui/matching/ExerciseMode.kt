package ru.lingua.app.ui.matching

/** Как тренируемся с одним и тем же списком слов. */
enum class ExerciseMode(val title: String, val shortTitle: String, val emoji: String) {
    /** Оба столбика видны: соединяем русское слово с английским. */
    Matching("Соедини слова", "Соедини", "🔤"),

    /** Английские слова скрыты: слушаем произношение и выбираем перевод. */
    Writing("Напиши перевод", "Напиши", "✍️"),

    Listening("Слушай и выбирай", "Слушай", "🔊"),
}
