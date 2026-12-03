package ru.lingua.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.lingua.app.data.lessonListInfo
import ru.lingua.app.ui.baskets.BasketsScreen
import ru.lingua.app.ui.baskets.BasketsViewModel
import ru.lingua.app.ui.game.LevelUpDialog
import ru.lingua.app.ui.lessons.LessonsScreen
import ru.lingua.app.ui.lessons.LessonsViewModel
import ru.lingua.app.ui.lists.ListsScreen
import ru.lingua.app.ui.lists.ListsViewModel
import ru.lingua.app.ui.matching.MatchingScreen
import ru.lingua.app.ui.matching.ExerciseMode
import ru.lingua.app.ui.matching.MatchingViewModel
import ru.lingua.app.ui.theme.LinguaTheme

/** Точка входа: Android запускает этот класс, когда пользователь открывает приложение. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinguaTheme {
                LinguaNavigation()
            }
        }
    }
}

/** Раунды можно продолжить с главного экрана, а сброс очищает и сохранённые раунды. */
private class ExerciseViewModels : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    override fun onCleared() {
        viewModelStore.clear()
    }
}

/** Вкладки главного экрана и открытое упражнение. */
@Composable
private fun LinguaNavigation() {
    val app = LocalContext.current.applicationContext as LinguaApplication
    val repository = app.repository
    val progressRepository = app.progressRepository

    val settingsRepository = app.settingsRepository
    val progress by progressRepository.progress.collectAsStateWithLifecycle()
    val fallSpeed by settingsRepository.fallSpeed.collectAsStateWithLifecycle()
    val levelUp by progressRepository.levelUp.collectAsStateWithLifecycle()

    val exercises = viewModel { ExerciseViewModels() }
    val listsViewModel = viewModel { ListsViewModel(repository) }
    val listsState by listsViewModel.state.collectAsStateWithLifecycle()

    // id открытого списка (имя файла). rememberSaveable — чтобы пережить поворот экрана.
    var openedListId by rememberSaveable { mutableStateOf<String?>(null) }
    var basketsOpen by rememberSaveable { mutableStateOf(false) }
    var openedModeName by rememberSaveable { mutableStateOf(ExerciseMode.Matching.name) }
    var lessonsTab by rememberSaveable { mutableStateOf(false) }
    var selectedLesson by rememberSaveable { mutableStateOf<String?>(null) }
    var openedLesson by rememberSaveable { mutableStateOf<String?>(null) }
    val lessonNumber = openedLesson
    val openedList = lessonNumber?.let(::lessonListInfo) ?: listsState.lists.find { it.id == openedListId }
    val openedMode = ExerciseMode.valueOf(openedModeName)
    val tabState = rememberSaveableStateHolder()

    fun closeMatching() {
        openedListId = null
        openedLesson = null
    }

    if (basketsOpen) {
        val basketsViewModel = viewModel(viewModelStoreOwner = exercises) {
            BasketsViewModel(repository, progressRepository, settingsRepository, app.speaker)
        }
        BackHandler { basketsOpen = false }
        BasketsScreen(viewModel = basketsViewModel, isDialogOpen = levelUp != null, onBack = { basketsOpen = false })
    } else if (openedList == null) {
        HomeTabs(lessonsTab = lessonsTab, onSelect = { lessonsTab = it }) {
            if (lessonsTab) {
                tabState.SaveableStateProvider("lessons") {
                    val lessonsViewModel = viewModel { LessonsViewModel(app.lessonRepository) }
                    LessonsScreen(
                        viewModel = lessonsViewModel,
                        speaker = app.speaker,
                        rank = progress.rank,
                        selectedNumber = selectedLesson,
                        onSelect = { selectedLesson = it },
                        onPlay = { number, mode ->
                            selectedLesson = number
                            openedLesson = number
                            openedModeName = mode.name
                        },
                    )
                }
            } else {
                tabState.SaveableStateProvider("game") {
                    ListsScreen(
                        viewModel = listsViewModel,
                        progress = progress,
                        fallSpeed = fallSpeed,
                        onFallSpeedChange = settingsRepository::setFallSpeed,
                        onResetProgress = {
                            exercises.viewModelStore.clear()
                            progressRepository.reset()
                        },
                        onOpenBaskets = { basketsOpen = true },
                        onListClick = { list, mode ->
                            openedModeName = mode.name
                            openedListId = list.id
                        },
                    )
                }
            }
        }
    } else {
        // У каждого списка своя ViewModel (key), поэтому прогресс в разных списках не смешивается
        val matchingViewModel = viewModel(viewModelStoreOwner = exercises, key = "exercise:${openedMode.name}:${openedList.id}") {
            MatchingViewModel(
                loadWords = {
                    if (lessonNumber != null) app.lessonRepository.loadWords(lessonNumber)
                    else repository.loadWords(openedList)
                },
                progressRepository = progressRepository,
                settingsRepository = settingsRepository,
                speaker = app.speaker,
                list = openedList,
                mode = openedMode,
                wholePhrase = lessonNumber != null,
            )
        }
        BackHandler(onBack = ::closeMatching)
        MatchingScreen(
            viewModel = matchingViewModel,
            onBack = ::closeMatching,
        )
    }

    // Праздничный экран поверх всего, когда получено новое звание
    levelUp?.let { rank ->
        LevelUpDialog(rank = rank, onDismiss = progressRepository::consumeLevelUp)
    }
}

@Composable
private fun HomeTabs(lessonsTab: Boolean, onSelect: (Boolean) -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        // Вложенные экраны сами учитывают верхний системный отступ.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = !lessonsTab,
                    onClick = { onSelect(false) },
                    icon = { Icon(Icons.Filled.Star, contentDescription = null) },
                    label = { Text("Игра") },
                )
                NavigationBarItem(
                    selected = lessonsTab,
                    onClick = { onSelect(true) },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("Слова уроков") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}
