package com.example.studymind_frontend.feature.practice.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.studymind_frontend.core.common.AppResult
import com.example.studymind_frontend.core.common.UiErrorMapper
import com.example.studymind_frontend.feature.flashcard.domain.model.FlashcardDeckSummary
import com.example.studymind_frontend.feature.flashcard.domain.repository.FlashcardRepository
import com.example.studymind_frontend.feature.quiz.domain.model.QuizSummary
import com.example.studymind_frontend.feature.quiz.domain.repository.QuizRepository
import com.example.studymind_frontend.feature.study.domain.model.StudyDashboard
import com.example.studymind_frontend.feature.study.domain.repository.StudyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.TimeZone
import javax.inject.Inject

enum class PracticeTab(val label: String) {
    OVERVIEW("Tổng quan"),
    FLASHCARDS("Flashcards"),
    QUIZZES("Bài Quiz")
}

data class PracticeHubUiState(
    val selectedTab: PracticeTab = PracticeTab.OVERVIEW,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val dashboard: StudyDashboard? = null,
    val totalDueCards: Long = 0L,
    val wrongQuestionsCount: Int = 0,
    val decks: List<FlashcardDeckSummary> = emptyList(),
    val quizzes: List<QuizSummary> = emptyList(),
    val isCreatingWrongQuiz: Boolean = false,
    val isCreatingDeck: Boolean = false
)

sealed interface PracticeHubEvent {
    data class OpenQuizPlayer(val quizId: String) : PracticeHubEvent
    data class OpenDeckDetail(val deckId: String) : PracticeHubEvent
    data class ShowMessage(val message: String) : PracticeHubEvent
}

@HiltViewModel
class PracticeHubViewModel @Inject constructor(
    private val flashcardRepository: FlashcardRepository,
    private val quizRepository: QuizRepository,
    private val studyRepository: StudyRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PracticeHubUiState())
    val uiState: StateFlow<PracticeHubUiState> = _uiState.asStateFlow()

    private val _events = Channel<PracticeHubEvent>(Channel.BUFFERED)
    val events: Flow<PracticeHubEvent> = _events.receiveAsFlow()

    init {
        loadAll(isRefresh = false)
    }

    fun onSelectTab(tab: PracticeTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun loadAll(isRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.dashboard == null && it.decks.isEmpty() && it.quizzes.isEmpty(),
                    isRefreshing = isRefresh,
                    errorMessage = null
                )
            }
            coroutineScope {
                val zoneId = TimeZone.getDefault().id
                val dashboardDeferred = async { studyRepository.getDashboard(zoneId = zoneId) }
                val dueDeferred = async { flashcardRepository.getDueCards(limit = 1) }
                val decksDeferred = async { flashcardRepository.listDecks() }
                val quizzesDeferred = async { quizRepository.listQuizzes() }
                val wrongDeferred = async { quizRepository.listWrongQuestions(limit = 50) }

                val dashboardRes = dashboardDeferred.await()
                val dueRes = dueDeferred.await()
                val decksRes = decksDeferred.await()
                val quizzesRes = quizzesDeferred.await()
                val wrongRes = wrongDeferred.await()

                val allFailed = dashboardRes is AppResult.Error &&
                    decksRes is AppResult.Error &&
                    quizzesRes is AppResult.Error
                val firstError = listOf(dashboardRes, decksRes, quizzesRes)
                    .filterIsInstance<AppResult.Error>()
                    .firstOrNull()

                val loadedDashboard = (dashboardRes as? AppResult.Success)?.data

                _uiState.update { cur ->
                    cur.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = if (allFailed && firstError != null) {
                            UiErrorMapper.map(firstError.error).message
                        } else null,
                        dashboard = loadedDashboard ?: cur.dashboard,
                        totalDueCards = (dueRes as? AppResult.Success)?.data?.totalDueCount
                            ?: loadedDashboard?.dueFlashcardsCount
                            ?: cur.totalDueCards,
                        decks = (decksRes as? AppResult.Success)?.data ?: cur.decks,
                        quizzes = (quizzesRes as? AppResult.Success)?.data ?: cur.quizzes,
                        wrongQuestionsCount = (wrongRes as? AppResult.Success)?.data?.size
                            ?: loadedDashboard?.wrongQuestionsCount
                            ?: cur.wrongQuestionsCount
                    )
                }
            }
        }
    }

    fun onStartWrongQuestionPractice() {
        if (_uiState.value.isCreatingWrongQuiz) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingWrongQuiz = true) }
            when (val res = quizRepository.createWrongPracticeQuiz()) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isCreatingWrongQuiz = false) }
                    _events.send(PracticeHubEvent.OpenQuizPlayer(res.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isCreatingWrongQuiz = false) }
                    _events.send(PracticeHubEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onCreateManualDeck(title: String, description: String?) {
        if (title.isBlank() || _uiState.value.isCreatingDeck) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingDeck = true) }
            when (val res = flashcardRepository.createDeck(title, description)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isCreatingDeck = false) }
                    loadAll(isRefresh = true)
                    _events.send(PracticeHubEvent.OpenDeckDetail(res.data.id))
                }
                is AppResult.Error -> {
                    _uiState.update { it.copy(isCreatingDeck = false) }
                    _events.send(PracticeHubEvent.ShowMessage(UiErrorMapper.map(res.error).message))
                }
            }
        }
    }

    fun onDeleteDeck(deckId: String) {
        viewModelScope.launch {
            when (val res = flashcardRepository.deleteDeck(deckId)) {
                is AppResult.Success -> {
                    _events.send(PracticeHubEvent.ShowMessage("Đã xóa bộ thẻ."))
                    loadAll(isRefresh = true)
                }
                is AppResult.Error -> _events.send(PracticeHubEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }

    fun onDeleteQuiz(quizId: String) {
        viewModelScope.launch {
            when (val res = quizRepository.deleteQuiz(quizId)) {
                is AppResult.Success -> {
                    _events.send(PracticeHubEvent.ShowMessage("Đã xóa bài Quiz."))
                    loadAll(isRefresh = true)
                }
                is AppResult.Error -> _events.send(PracticeHubEvent.ShowMessage(UiErrorMapper.map(res.error).message))
            }
        }
    }
}
