package ru.lingua.app.ui.lessons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.lingua.app.data.LessonVocabulary
import ru.lingua.app.data.LessonVocabularyRepository

data class LessonsUiState(
    val isLoading: Boolean = true,
    val lessons: List<LessonVocabulary> = emptyList(),
    val error: String? = null,
)

class LessonsViewModel(private val repository: LessonVocabularyRepository) : ViewModel() {
    private val _state = MutableStateFlow(LessonsUiState())
    val state = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = LessonsUiState()
        viewModelScope.launch {
            try {
                val lessons = repository.loadLessons()
                _state.value = if (lessons.isEmpty()) {
                    LessonsUiState(isLoading = false, error = "Словари уроков не найдены")
                } else {
                    LessonsUiState(isLoading = false, lessons = lessons)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = LessonsUiState(isLoading = false, error = "Не удалось открыть словари уроков")
            }
        }
    }
}
