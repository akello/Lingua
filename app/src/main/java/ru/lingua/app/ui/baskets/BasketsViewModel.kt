package ru.lingua.app.ui.baskets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import ru.lingua.app.data.LoadedLists
import ru.lingua.app.data.WordListType
import ru.lingua.app.data.WordRepository
import ru.lingua.app.data.WordSource
import ru.lingua.app.game.FallSpeed
import ru.lingua.app.game.Progress
import ru.lingua.app.game.ProgressRepository
import ru.lingua.app.game.SettingsRepository
import ru.lingua.app.game.Speaker
import ru.lingua.app.ui.matching.ScoreEvent
import java.io.IOException

/** Сколько пар падает за один раунд. */
private const val ITEMS_PER_ROUND = 10

/** Корзины внизу экрана. */
enum class Basket(val title: String, val emoji: String) {
    Antonyms("Антонимы", "↔️"),
    Synonyms("Синонимы", "🟰"),
    NotPair("Не пара", "❌"),
}

/** Падающая карточка: два слова и правильная корзина. */
data class FallingPair(
    val id: Int,
    val first: String,
    val second: String,
    val answer: Basket,
)

/** Что показать после ответа: верно, ошибка или пара упала мимо. */
data class Feedback(
    val correct: Boolean,
    val answer: Basket,
    val missed: Boolean = false,
)

data class BasketsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val source: WordSource? = null,
    val round: Int = 0,
    val index: Int = 0,                 // какая по счёту пара в раунде
    val totalItems: Int = 0,
    val item: FallingPair? = null,
    val feedback: Feedback? = null,
    val mistakes: Int = 0,
    val streak: Int = 0,
    val roundBonus: Int = 0,
    val starMultiplier: Float = 1f,
    val fallMillis: Int = 6000,
    val isRoundComplete: Boolean = false,
    val scoreEvent: ScoreEvent? = null,
)

/**
 * Игра «Корзины»: сверху падает пара слов, внизу три корзины.
 * Пары берём из всех списков, помеченных в файле как антонимы или синонимы,
 * а «не пару» составляем сами из слов разных пар.
 */
class BasketsViewModel(
    private val repository: WordRepository,
    private val progressRepository: ProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val speaker: Speaker,
) : ViewModel() {

    private val _state = MutableStateFlow(BasketsUiState())
    val state: StateFlow<BasketsUiState> = _state.asStateFlow()

    val progress: StateFlow<Progress> = progressRepository.progress

    private var antonyms: List<Pair<String, String>> = emptyList()
    private var synonyms: List<Pair<String, String>> = emptyList()
    private var knownPairs: Set<Pair<String, String>> = emptySet()   // чтобы «не пара» случайно не оказалась настоящей
    private var queue: MutableList<FallingPair> = mutableListOf()
    private var itemCounter = 0
    private var eventCounter = 0L
    private var loading = false

    init {
        load()
    }

    fun load() {
        if (loading) return
        loading = true
        _state.value = BasketsUiState(isLoading = true)
        viewModelScope.launch {
            try {
                val lists = repository.loadLists()
                val relations = loadRelations(lists)
                val antonymPairs = relations.filter { it.type == WordListType.Antonyms }
                    .flatMap { it.words }.map { it.ru to it.en }.distinctBy { key(it.first, it.second) }
                val synonymPairs = relations.filter { it.type == WordListType.Synonyms }
                    .flatMap { it.words }.map { it.ru to it.en }.distinctBy { key(it.first, it.second) }
                val antonymKeys = antonymPairs.map { key(it.first, it.second) }.toSet()
                val synonymKeys = synonymPairs.map { key(it.first, it.second) }.toSet()

                knownPairs = antonymKeys + synonymKeys
                antonyms = antonymPairs.filter { key(it.first, it.second) !in synonymKeys }
                synonyms = synonymPairs.filter { key(it.first, it.second) !in antonymKeys }

                if (antonyms.size < 2 || synonyms.size < 2) {
                    _state.value = BasketsUiState(
                        isLoading = false,
                        error = "Для игры нужны хотя бы две однозначные пары антонимов и две пары синонимов.",
                    )
                } else {
                    val source = relations.maxOf { it.source }
                    _state.update { it.copy(source = source) }
                    nextRound()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = BasketsUiState(isLoading = false, error = "Не удалось загрузить слова: ${e.message}")
            } finally {
                loading = false
            }
        }
    }

    private suspend fun loadRelations(catalog: LoadedLists) = coroutineScope {
        val requests = Semaphore(4)
        catalog.lists.map { list ->
            async {
                requests.withPermit {
                    try {
                        repository.loadWords(list, useNetwork = catalog.source == WordSource.Online)
                    } catch (_: IOException) {
                        null
                    }
                }
            }
        }.awaitAll().filterNotNull().filter { it.type != WordListType.Translation }
    }

    fun nextRound() {
        val multiplier = progressRepository.startRound(ROUND_KEY)
        queue = buildRound()
        val base = settingsRepository.fallSpeed.value

        _state.update {
            it.copy(
                isLoading = false,
                error = null,
                round = it.round + 1,
                index = 0,
                totalItems = queue.size,
                mistakes = 0,
                roundBonus = 0,
                isRoundComplete = false,
                feedback = null,
                starMultiplier = multiplier,
                scoreEvent = null,
                fallMillis = fallMillis(base, 0),
                item = null,
            )
        }
        showNext()
    }

    /** Карточка долетела до пола — засчитываем промах. */
    fun onMissed(itemId: Int) {
        val s = _state.value
        val item = s.item ?: return
        if (item.id != itemId || s.feedback != null) return
        answer(item, chosen = null)
    }

    /** Ребёнок нажал на корзину. */
    fun onBasketClick(basket: Basket) {
        val s = _state.value
        val item = s.item ?: return
        if (s.feedback != null) return
        answer(item, basket)
    }

    private fun answer(item: FallingPair, chosen: Basket?) {
        val correct = chosen == item.answer
        val s = _state.value

        if (correct) {
            val streak = s.streak + 1
            val delta = progressRepository.addCorrect(streak, s.starMultiplier)
            _state.value = s.copy(
                feedback = Feedback(correct = true, answer = item.answer),
                streak = streak,
                scoreEvent = ScoreEvent(++eventCounter, if (streak >= 3) "+$delta 🔥$streak" else "+$delta", true),
            )
            if (settingsRepository.soundEnabled.value) {
                speaker.speakAll(item.first, item.second)
            }
        } else {
            val lost = progressRepository.addWrong()
            _state.value = s.copy(
                feedback = Feedback(correct = false, answer = item.answer, missed = chosen == null),
                streak = 0,
                mistakes = s.mistakes + 1,
                scoreEvent = if (lost > 0) ScoreEvent(++eventCounter, "−$lost", false) else s.scoreEvent,
            )
        }

        viewModelScope.launch {
            delay(if (correct) 900 else 1600)
            showNext()
        }
    }

    private fun showNext() {
        val s = _state.value
        if (queue.isEmpty()) {
            val bonus = progressRepository.completeRound(perfect = s.mistakes == 0, multiplier = s.starMultiplier)
            _state.value = s.copy(item = null, feedback = null, isRoundComplete = true, roundBonus = bonus)
            return
        }
        val next = queue.removeAt(0)
        val index = s.index + 1
        _state.value = s.copy(
            item = next,
            feedback = null,
            index = index,
            fallMillis = fallMillis(settingsRepository.fallSpeed.value, index - 1),
        )
    }

    /** Каждая следующая пара летит чуть быстрее, но не быстрее половины начальной скорости. */
    private fun fallMillis(speed: FallSpeed, index: Int): Int {
        val seconds = speed.seconds * (1f - 0.05f * index)
        return (maxOf(seconds, speed.seconds / 2f) * 1000).toInt()
    }

    /** Собираем раунд: поровну антонимов и синонимов плюс пара-другая «не пара». */
    private fun buildRound(): MutableList<FallingPair> {
        val notPairsCount = 2
        val half = (ITEMS_PER_ROUND - notPairsCount) / 2

        val items = mutableListOf<FallingPair>()
        antonyms.shuffled().take(half).forEach { items += falling(it, Basket.Antonyms) }
        synonyms.shuffled().take(half).forEach { items += falling(it, Basket.Synonyms) }
        val distractors = mutableSetOf<Pair<String, String>>()
        repeat(notPairsCount) {
            makeNotPair(distractors)?.let {
                items += it
                distractors += key(it.first, it.second)
            }
        }

        return items.shuffled().toMutableList()
    }

    private fun falling(pair: Pair<String, String>, basket: Basket): FallingPair {
        // половину пар показываем в обратном порядке, чтобы не запоминалось место слова
        val (a, b) = if (itemCounter % 2 == 0) pair else pair.second to pair.first
        return FallingPair(id = ++itemCounter, first = a, second = b, answer = basket)
    }

    /** Берём слова из двух разных пар — получается бессмыслица вроде «stop — quick». */
    private fun makeNotPair(existing: Set<Pair<String, String>>): FallingPair? {
        val all = antonyms + synonyms
        repeat(20) {
            val first = all.random().toList().random()
            val second = all.random().toList().random()
            val pair = key(first, second)
            if (pair.first != pair.second && pair !in knownPairs && pair !in existing) {
                return FallingPair(id = ++itemCounter, first = first, second = second, answer = Basket.NotPair)
            }
        }
        return null
    }

    private fun key(a: String, b: String): Pair<String, String> {
        val first = a.lowercase()
        val second = b.lowercase()
        return if (first <= second) first to second else second to first
    }

    private companion object {
        const val ROUND_KEY = "baskets"
    }
}
