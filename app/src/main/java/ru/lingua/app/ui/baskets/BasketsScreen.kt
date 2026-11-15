package ru.lingua.app.ui.baskets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.lingua.app.ui.common.ErrorView
import ru.lingua.app.ui.common.InfoBanner
import ru.lingua.app.ui.common.sourceMessage
import ru.lingua.app.ui.game.RankBackground
import ru.lingua.app.ui.game.StarsCounter
import ru.lingua.app.ui.theme.CorrectDark
import ru.lingua.app.ui.theme.CorrectLight
import kotlin.math.roundToInt

/** Игра «Корзины»: ловим падающие пары слов. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BasketsScreen(viewModel: BasketsViewModel, isDialogOpen: Boolean, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.CREATED,
    )
    val isPaused = isDialogOpen || lifecycleState != Lifecycle.State.RESUMED

    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.feedback) {
        if (state.feedback?.correct == false) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    RankBackground(progress.rank) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Корзины")
                            Text(
                                text = "Куда положить пару?",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    },
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.isLoading -> CircularProgressIndicator()
                    state.error != null -> ErrorView(state.error!!, onRetry = viewModel::load)
                    else -> GameBoard(
                        state = state,
                        stars = progress.stars,
                        isPaused = isPaused,
                        onBasketClick = viewModel::onBasketClick,
                        onMissed = viewModel::onMissed,
                        onNextRound = viewModel::nextRound,
                    )
                }
            }
        }
    }
}

@Composable
private fun GameBoard(
    state: BasketsUiState,
    stars: Int,
    isPaused: Boolean,
    onBasketClick: (Basket) -> Unit,
    onMissed: (Int) -> Unit,
    onNextRound: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Раунд ${state.round} · пара ${state.index} из ${state.totalItems} · ошибок: ${state.mistakes}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (state.streak >= 2) {
                    Text(
                        text = "🔥 Серия: ${state.streak}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            StarsCounter(stars = stars, event = state.scoreEvent)
        }
        if (state.starMultiplier < 1f) {
            InfoBanner("Игра сегодня уже была: звёзды ×${state.starMultiplier}")
        }
        sourceMessage(state.source, what = "списки")?.let { InfoBanner(it) }

        // Небо, по которому падает карточка
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp),
        ) {
            val fallHeight = maxHeight - CARD_HEIGHT

            when {
                state.isRoundComplete -> RoundResult(state, onNextRound, Modifier.align(Alignment.Center))

                state.feedback != null -> FeedbackCard(
                    state = state,
                    modifier = Modifier.align(Alignment.Center),
                )

                state.item != null -> {
                    val item = state.item!!
                    val fall = remember(item.id) { Animatable(0f) }
                    LaunchedEffect(item.id, isPaused) {
                        if (!isPaused) {
                            val remaining = (state.fallMillis * (1f - fall.value)).roundToInt()
                            fall.animateTo(1f, tween(remaining, easing = LinearEasing))
                            onMissed(item.id)
                        }
                    }
                    PairCard(
                        first = item.first,
                        second = item.second,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(0, (fall.value * fallHeight.toPx()).roundToInt()) },
                    )
                }
            }
        }

        // Корзины
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Basket.entries.forEach { basket ->
                BasketButton(
                    basket = basket,
                    highlight = state.feedback?.answer == basket,
                    enabled = !isPaused && state.item != null && state.feedback == null,
                    onClick = { onBasketClick(basket) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private val CARD_HEIGHT = 110.dp

@Composable
private fun PairCard(first: String, second: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = modifier.height(CARD_HEIGHT),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(first, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("—", fontSize = 16.sp)
            Text(second, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun FeedbackCard(state: BasketsUiState, modifier: Modifier = Modifier) {
    val feedback = state.feedback!!
    val item = state.item
    val correctColor = if (isSystemInDarkTheme()) CorrectDark else CorrectLight
    val color by animateColorAsState(
        targetValue = if (feedback.correct) correctColor else MaterialTheme.colorScheme.errorContainer,
        label = "feedbackColor",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        if (item != null) {
            PairCard(first = item.first, second = item.second, color = color)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                feedback.correct -> "Верно! 🎉"
                feedback.missed -> "Упала мимо. Это ${feedback.answer.title.lowercase()} ${feedback.answer.emoji}"
                else -> "Не туда. Это ${feedback.answer.title.lowercase()} ${feedback.answer.emoji}"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RoundResult(state: BasketsUiState, onNextRound: () -> Unit, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Text(
            text = if (state.mistakes == 0) "Идеально! 🎉" else "Раунд пройден! 👍 Ошибок: ${state.mistakes}",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (state.roundBonus > 0) {
            Text("Бонус за раунд без ошибок: +${state.roundBonus} ⭐")
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onNextRound) {
            Text("Ещё раунд", fontSize = 18.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BasketButton(
    basket: Basket,
    highlight: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        targetValue = if (highlight) colors.primaryContainer else colors.surfaceVariant,
        label = "basketColor",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = background,
        border = BorderStroke(if (highlight) 3.dp else 1.dp, colors.outlineVariant),
        modifier = modifier.height(96.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(4.dp),
        ) {
            Text(basket.emoji, fontSize = 30.sp)
            Text(
                text = basket.title,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}
