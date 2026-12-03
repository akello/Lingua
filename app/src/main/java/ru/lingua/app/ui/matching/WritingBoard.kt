package ru.lingua.app.ui.matching

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.lingua.app.ui.game.StarsCounter

@Composable
fun WritingBoard(
    state: MatchingUiState,
    stars: Int,
    onAnswerChange: (String) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onNextRound: () -> Unit,
) {
    val card = state.leftCards.firstOrNull {
        if (state.writingFeedback == true) it.pairId == state.selectedLeft else it.pairId !in state.matched && it.pairId !in state.skipped
    }
    Column(
        modifier = Modifier.fillMaxSize().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StarsCounter(stars = stars, event = state.scoreEvent)
        Text("Раунд ${state.round} · ${state.matched.size + state.skipped.size} из ${state.leftCards.size}")
        if (card != null) {
            Text(card.text, style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = state.writtenAnswer,
                onValueChange = onAnswerChange,
                label = { Text("Перевод на английский") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                readOnly = state.writingFeedback == true,
                isError = state.writingFeedback == false,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onCheck() }),
            )
            when (state.writingFeedback) {
                true -> Text("Верно!", color = MaterialTheme.colorScheme.primary)
                false -> Text("Попробуй ещё раз.", color = MaterialTheme.colorScheme.error)
                null -> Unit
            }
            if (state.writingFeedback != true) {
                Button(
                    onClick = onCheck,
                    enabled = state.writtenAnswer.isNotBlank() && state.writingFeedback == null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Проверить") }
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Пропустить слово") }
            } else if (!state.isRoundComplete) {
                Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) { Text("Следующее слово") }
            }
        }
        if (state.isRoundComplete) {
            Text("Раунд пройден! Ошибок: ${state.mistakes}", style = MaterialTheme.typography.titleLarge)
            Text("Верно: ${state.matched.size} · пропущено: ${state.skipped.size}")
            if (state.roundBonus > 0) Text("Бонус: +${state.roundBonus} ⭐")
            Button(onClick = onNextRound, modifier = Modifier.fillMaxWidth()) { Text("Следующий раунд") }
        }
    }
}
