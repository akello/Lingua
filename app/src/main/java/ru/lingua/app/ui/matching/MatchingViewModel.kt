package ru.lingua.app.ui.matching

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.lingua.app.data.WordListInfo
import ru.lingua.app.data.WordPair
import ru.lingua.app.data.LoadedWords
import ru.lingua.app.data.WordSource
import ru.lingua.app.game.isWrittenAnswerCorrect
import ru.lingua.app.game.Progress
import ru.lingua.app.game.ProgressRepository
import ru.lingua.app.game.SettingsRepository
import ru.lingua.app.game.Speaker

/** Сколько пар слов в одном раунде. */
const val PAIRS_PER_ROUND = 8

/** Карточка со словом. pairId одинаковый у русского слова и его перевода. */
data class WordCard(val pairId: Int, val text: String)

/** Всплывающая надпись «+10» / «−3». id нужен, чтобы анимация запускалась заново на каждое событие. */
data class ScoreEvent(val id: Long, val text: String, val positive: Boolean)

/** Всё, что нужно экрану, чтобы нарисовать себя. */
data class MatchingUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val source: WordSource? = null,               // откуда взялись слова
    val skippedLines: Int = 0,                     // строки файла, которые не удалось разобрать
    val round: Int = 0,
    val writtenAnswer: String = "",
    val writingFeedback: Boolean? = null,
    val leftCards: List<WordCard> = emptyList(),   // русские слова
    val rightCards: List<WordCard> = emptyList(),  // английские слова
    val selectedLeft: Int? = null,                 // pairId выбранной карточки слева
    val selectedRight: Int? = null,                // pairId выбранной карточки справа
    val skipped: Set<Int> = emptySet(),
    val matched: Set<Int> = emptySet(),            // уже угаданные пары
    val wrongLeft: Int? = null,                    // неверная попытка (подсвечиваем красным)
    val wrongRight: Int? = null,
    val mistakes: Int = 0,                         // ошибок в этом раунде
    val streak: Int = 0,                           // правильных ответов подряд
    val roundBonus: Int = 0,                       // бонус за раунд без ошибок
    val starMultiplier: Float = 1f,                // множитель звёзд: повторы списка за день дают меньше
    val scoreEvent: ScoreEvent? = null,
) {
    val isRoundComplete: Boolean
        get() = leftCards.isNotEmpty() && matched.size + skipped.size == leftCards.size
}

/**
 * Логика упражнения «Соедини слова».
 * ViewModel переживает поворот экрана, поэтому прогресс не теряется.
 */
class MatchingViewModel(
    private val loadWords: suspend () -> LoadedWords,
    private val progressRepository: ProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val speaker: Speaker,
    val list: WordListInfo,                        // какой список слов тренируем
    val mode: ExerciseMode,                        // как тренируем
    private val wholePhrase: Boolean = false,
) : ViewModel() {

    private val _state = MutableStateFlow(MatchingUiState())
    val state: StateFlow<MatchingUiState> = _state.asStateFlow()

    /** Звёзды и звание — для счётчика и фона. */
    val progress: StateFlow<Progress> = progressRepository.progress

    /** Включена ли озвучка и готов ли синтезатор речи. */
    val soundEnabled: StateFlow<Boolean> = settingsRepository.soundEnabled
    val speechReady: StateFlow<Boolean?> = speaker.isReady

    fun toggleSound() = settingsRepository.setSoundEnabled(!soundEnabled.value)

    private var allWords: List<WordPair> = emptyList()
    private var queue: ArrayDeque<WordPair> = ArrayDeque()
    private var eventCounter = 0L
    private var loadJob: Job? = null
    private var wrongAnswerJob: Job? = null

    init {
        load()
    }

    fun load() {
        loadJob?.cancel()
        wrongAnswerJob?.cancel()
        _state.value = MatchingUiState(isLoading = true)
        queue = ArrayDeque()
        loadJob = viewModelScope.launch {
            try {
                val loaded = loadWords()
                allWords = loaded.words
                if (allWords.isEmpty()) {
                    _state.value = MatchingUiState(isLoading = false, error = "В списке слишком мало слов")
                } else {
                    _state.update { it.copy(source = loaded.source, skippedLines = loaded.skippedLines) }
                    nextRound()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = MatchingUiState(isLoading = false, error = "Не удалось загрузить слова: ${e.message}")
            }
        }
    }

    /** Берём следующие 8 слов. Когда слова закончились — перемешиваем список заново. */
    fun nextRound() {
        if (queue.size < PAIRS_PER_ROUND) {
            val remaining = queue.toList()
            queue = ArrayDeque(remaining + allWords.shuffled().filter { it !in remaining })
        }
        // Следим, чтобы в одном раунде не было двух одинаковых слов — иначе их не различить
        val words = mutableListOf<WordPair>()
        val postponed = mutableListOf<WordPair>()
        while (words.size < PAIRS_PER_ROUND && queue.isNotEmpty()) {
            val w = queue.removeFirst()
            val duplicate = words.any { it.ru.equals(w.ru, ignoreCase = true) || it.en.equals(w.en, ignoreCase = true) }
            if (duplicate) postponed += w else words += w
        }
        postponed.asReversed().forEach { queue.addFirst(it) }

        // Повторный раунд по этому же списку за сегодня даёт меньше звёзд
        val multiplier = progressRepository.startRound("${list.id}#${mode.name}")

        _state.update {
            MatchingUiState(
                isLoading = false,
                round = it.round + 1,
                starMultiplier = multiplier,
                source = it.source,
                skippedLines = it.skippedLines,
                streak = it.streak,                // серия продолжается в следующем раунде
                // оба столбика перемешиваем независимо
                leftCards = words.map { w -> WordCard(w.id, w.ru) }.shuffled(),
                rightCards = words.map { w -> WordCard(w.id, w.en) }.shuffled(),
            )
        }
    }

    fun changeWrittenAnswer(text: String) {
        if (_state.value.writingFeedback == true) return
        _state.update { it.copy(writtenAnswer = text, writingFeedback = null) }
    }

    fun checkWrittenAnswer() {
        val s = _state.value
        if (mode != ExerciseMode.Writing || s.writingFeedback != null || s.writtenAnswer.isBlank()) return
        val card = s.leftCards.firstOrNull { it.pairId !in s.matched && it.pairId !in s.skipped } ?: return
        val expected = s.rightCards.first { it.pairId == card.pairId }.text
        if (isWrittenAnswerCorrect(s.writtenAnswer, expected)) {
            onCorrect(s, card.pairId, playedPrompt = false)
            _state.update { it.copy(writingFeedback = true, selectedLeft = card.pairId) }
        } else {
            val lost = progressRepository.addWrong()
            _state.value = s.copy(
                writingFeedback = false,
                mistakes = s.mistakes + 1,
                streak = 0,
                scoreEvent = if (lost > 0) ScoreEvent(++eventCounter, "−$lost", false) else s.scoreEvent,
            )
        }
    }

    fun skipWrittenWord() {
        val s = _state.value
        if (mode != ExerciseMode.Writing || s.writingFeedback == true || s.isRoundComplete) return
        val card = s.leftCards.firstOrNull { it.pairId !in s.matched && it.pairId !in s.skipped } ?: return
        allWords.firstOrNull { it.id == card.pairId }?.let { queue.addFirst(it) }
        val updated = s.copy(
            skipped = s.skipped + card.pairId,
            writtenAnswer = "",
            writingFeedback = null,
            selectedLeft = null,
            streak = 0,
        )
        if (updated.isRoundComplete) {
            progressRepository.completeRound(perfect = false, multiplier = s.starMultiplier)
        }
        _state.value = updated
    }

    fun nextWrittenWord() {
        if (_state.value.writingFeedback != true) return
        _state.update { it.copy(writtenAnswer = "", writingFeedback = null, selectedLeft = null) }
    }

    fun onLeftClick(pairId: Int) = onCardClick(pairId, isLeft = true)

    fun onRightClick(pairId: Int) = onCardClick(pairId, isLeft = false)

    private fun onCardClick(pairId: Int, isLeft: Boolean) {
        val s = _state.value
        // Пока мигает ошибка, нажатия игнорируем
        if (s.wrongLeft != null) return
        // По угаданной паре можно нажать ещё раз, чтобы услышать слово снова
        if (pairId in s.matched) {
            say(s, pairId, force = mode == ExerciseMode.Listening)
            return
        }
        // В режиме «Слушай и выбирай» нажатие на скрытую карточку произносит слово
        val playedPrompt = !isLeft && mode == ExerciseMode.Listening
        if (playedPrompt) {
            say(s, pairId, force = true)
        }

        val newState = if (isLeft) {
            s.copy(selectedLeft = if (s.selectedLeft == pairId) null else pairId)
        } else {
            s.copy(selectedRight = if (s.selectedRight == pairId) null else pairId)
        }

        val left = newState.selectedLeft
        val right = newState.selectedRight
        if (left == null || right == null) {
            _state.value = newState
            return
        }

        if (left == right) {
            onCorrect(newState, left, playedPrompt)
        } else {
            onWrong(newState, left, right)
        }
    }

    private fun onCorrect(s: MatchingUiState, pairId: Int, playedPrompt: Boolean) {
        if (!playedPrompt) say(s, pairId)
        val streak = s.streak + 1
        val delta = progressRepository.addCorrect(streak, s.starMultiplier)
        val text = if (streak >= 3) "+$delta 🔥$streak" else "+$delta"

        var newState = s.copy(
            matched = s.matched + pairId,
            selectedLeft = null,
            selectedRight = null,
            streak = streak,
            scoreEvent = ScoreEvent(++eventCounter, text, positive = true),
        )
        if (newState.isRoundComplete) {
            val bonus = progressRepository.completeRound(perfect = newState.mistakes == 0 && newState.skipped.isEmpty(), multiplier = s.starMultiplier)
            newState = newState.copy(roundBonus = bonus)
        }
        _state.value = newState
    }

    /** Произносит английское слово этой пары, если озвучка включена. */
    private fun say(s: MatchingUiState, pairId: Int, force: Boolean = false) {
        if (!force && !soundEnabled.value) return
        val word = s.rightCards.find { it.pairId == pairId }?.text ?: return
        speaker.speak(word, wholePhrase = wholePhrase)
    }

    private fun onWrong(s: MatchingUiState, left: Int, right: Int) {
        val lost = progressRepository.addWrong()
        // Подсвечиваем обе карточки красным и через мгновение сбрасываем
        _state.value = s.copy(
            wrongLeft = left,
            wrongRight = right,
            mistakes = s.mistakes + 1,
            streak = 0,
            scoreEvent = if (lost > 0) ScoreEvent(++eventCounter, "−$lost", positive = false) else s.scoreEvent,
        )
        wrongAnswerJob = viewModelScope.launch {
            delay(700)
            _state.update {
                it.copy(wrongLeft = null, wrongRight = null, selectedLeft = null, selectedRight = null)
            }
        }
    }
}
