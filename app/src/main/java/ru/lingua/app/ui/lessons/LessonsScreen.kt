package ru.lingua.app.ui.lessons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.lingua.app.data.lessonTabTitle
import ru.lingua.app.ui.matching.ExerciseMode
import ru.lingua.app.game.Rank
import ru.lingua.app.game.Speaker
import ru.lingua.app.ui.common.ErrorView
import ru.lingua.app.ui.common.InfoBanner
import ru.lingua.app.ui.game.RankBackground

@Composable
fun LessonsScreen(
    viewModel: LessonsViewModel,
    speaker: Speaker,
    rank: Rank,
    selectedNumber: String?,
    onSelect: (String) -> Unit,
    onPlay: (String, ExerciseMode) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val speechReady by speaker.isReady.collectAsStateWithLifecycle()
    val selectedIndex = state.lessons.indexOfFirst { it.number == selectedNumber }.coerceAtLeast(0)
    val lesson = state.lessons.getOrNull(selectedIndex)

    RankBackground(rank) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                if (lesson != null) {
                    ScrollableTabRow(
                        selectedTabIndex = selectedIndex,
                        edgePadding = 12.dp,
                        modifier = Modifier.statusBarsPadding(),
                    ) {
                        state.lessons.forEach { item ->
                            Tab(
                                selected = item.number == lesson.number,
                                onClick = { onSelect(item.number) },
                                text = { Text(lessonTabTitle(item.number)) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                when {
                    state.isLoading -> CircularProgressIndicator()
                    state.error != null -> ErrorView(state.error!!, onRetry = viewModel::load)
                    lesson != null -> key(lesson.number) {
                        Column(Modifier.fillMaxSize()) {
                            Button(
                                onClick = { onPlay(lesson.number, ExerciseMode.Matching) },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text("Игра")
                            }
                            Button(
                                onClick = { onPlay(lesson.number, ExerciseMode.Writing) },
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
                            ) {
                                Text("Напиши перевод")
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (speechReady == false) {
                                    item { InfoBanner("Английский голос недоступен. Проверьте настройки синтеза речи Android.") }
                                }
                                items(lesson.words, key = { it.id }) { word ->
                                    Card {
                                        Row(
                                            Modifier.fillMaxWidth().clickable(
                                                enabled = speechReady == true,
                                                onClickLabel = "Произнести",
                                                onClick = { speaker.speak(word.en, wholePhrase = true) },
                                            ).padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(word.en, style = MaterialTheme.typography.titleMedium)
                                                Text(word.ru, style = MaterialTheme.typography.bodyMedium)
                                            }
                                            if (speechReady == true) Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
