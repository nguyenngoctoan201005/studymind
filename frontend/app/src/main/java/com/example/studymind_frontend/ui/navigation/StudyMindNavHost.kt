package com.example.studymind_frontend.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.example.studymind_frontend.core.security.SessionEvent
import com.example.studymind_frontend.core.security.SessionTerminationReason
import com.example.studymind_frontend.feature.account.presentation.AccountScreen
import com.example.studymind_frontend.feature.account.presentation.ChangePasswordScreen
import com.example.studymind_frontend.feature.auth.presentation.login.LoginScreen
import com.example.studymind_frontend.feature.auth.presentation.register.RegisterScreen
import com.example.studymind_frontend.feature.auth.presentation.splash.SplashScreen
import com.example.studymind_frontend.feature.chat.presentation.conversations.ConversationsScreen
import com.example.studymind_frontend.feature.chat.presentation.room.ChatRoomScreen
import com.example.studymind_frontend.feature.document.presentation.detail.DocumentDetailScreen
import com.example.studymind_frontend.feature.document.presentation.library.LibraryScreen
import com.example.studymind_frontend.feature.flashcard.presentation.FlashcardDeckDetailScreen
import com.example.studymind_frontend.feature.flashcard.presentation.FlashcardReviewScreen
import com.example.studymind_frontend.feature.note.presentation.NotesScreen
import com.example.studymind_frontend.feature.practice.presentation.PracticeHubScreen
import com.example.studymind_frontend.feature.quiz.presentation.QuizPlayerScreen
import com.example.studymind_frontend.feature.quiz.presentation.QuizResultScreen
import com.example.studymind_frontend.feature.subject.presentation.SubjectsScreen
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

private const val RESULT_SELECTED_SUBJECT_ID = "selected_subject_id"
private const val RESULT_SUBJECTS_CHANGED = "subjects_changed"
private const val RESULT_CONVERSATIONS_CHANGED = "conversations_changed"

/**
 * Root Navigation Host connecting all 10 StudyMind screens:
 * - S01 (Splash)
 * - AuthGraph: S02 (Login) <-> S03 (Register)
 * - MainGraph: S04 (Library), S05 (Subjects), S06 (DocumentDetail), S07 (Conversations),
 *   S08 (ChatRoom), S09 (Account), S10 (ChangePassword)
 */
@Composable
fun StudyMindNavHost(
    sessionEvents: SharedFlow<SessionEvent>,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val selectedBottomTab = MainBottomNavItem.entries.firstOrNull { item ->
        currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
    }

    LaunchedEffect(sessionEvents) {
        sessionEvents.collect { event ->
            when (event) {
                is SessionEvent.Terminated -> {
                    // Destroy any saved bottom-tab ViewModel states before resetting to S02 Login.
                    clearSavedMainTabBackStacks(navController)
                    navController.navigate(StudyMindRoute.Login()) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                    val message = when (event.reason) {
                        SessionTerminationReason.TOKEN_EXPIRED ->
                            "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                        SessionTerminationReason.ACCOUNT_INACTIVE ->
                            "Tài khoản hiện đang bị vô hiệu hóa."
                        SessionTerminationReason.PASSWORD_CHANGED ->
                            "Đổi mật khẩu thành công. Vui lòng đăng nhập lại."
                        SessionTerminationReason.USER_LOGOUT ->
                            "Bạn đã đăng xuất khỏi thiết bị này."
                        SessionTerminationReason.USER_LOGOUT_SERVER_UNREACHABLE ->
                            "Đã đăng xuất trên thiết bị này, nhưng chưa thể thu hồi phiên trên máy chủ do lỗi kết nối."
                    }
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = if (selectedBottomTab == null) {
                    Modifier.navigationBarsPadding()
                } else {
                    Modifier
                }
            )
        },
        bottomBar = {
            if (selectedBottomTab != null) {
                MainShellBottomBar(
                    selectedTab = selectedBottomTab,
                    onSelectTab = { target ->
                        if (target != selectedBottomTab) {
                            navController.navigate(target.route) {
                                popUpTo(StudyMindRoute.Library) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = StudyMindRoute.Splash,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            // S01: Splash / Session Gate
            composable<StudyMindRoute.Splash> {
                SplashScreen(
                    onNavigateToMain = {
                        navController.navigate(StudyMindRoute.MainGraph) {
                            popUpTo(StudyMindRoute.Splash) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onNavigateToLogin = {
                        navController.navigate(StudyMindRoute.AuthGraph) {
                            popUpTo(StudyMindRoute.Splash) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            // Auth Graph (S02 <-> S03, no Bottom Navigation Bar)
            navigation<StudyMindRoute.AuthGraph>(
                startDestination = StudyMindRoute.Login()
            ) {
                composable<StudyMindRoute.Login> {
                    LoginScreen(
                        onLoginSuccess = {
                            clearSavedMainTabBackStacks(navController)
                            navController.navigate(StudyMindRoute.MainGraph) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onNavigateToRegister = {
                            navController.navigate(StudyMindRoute.Register) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                composable<StudyMindRoute.Register> {
                    RegisterScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onRegisterSuccess = { prefillEmail ->
                            navController.navigate(
                                StudyMindRoute.Login(
                                    prefillEmail = prefillEmail,
                                    registeredSuccess = true
                                )
                            ) {
                                popUpTo<StudyMindRoute.Login> { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }
            }

            // Main Shell Graph (Bottom Navigation 3 Tabs)
            navigation<StudyMindRoute.MainGraph>(
                startDestination = StudyMindRoute.Library
            ) {
                // S04: Library (Default Tab 1)
                composable<StudyMindRoute.Library> { entry ->
                    val selectedSubjectId by entry.savedStateHandle
                        .getStateFlow<String?>(RESULT_SELECTED_SUBJECT_ID, null)
                        .collectAsStateWithLifecycle()
                    val subjectsChanged by entry.savedStateHandle
                        .getStateFlow(RESULT_SUBJECTS_CHANGED, false)
                        .collectAsStateWithLifecycle()

                    LibraryScreen(
                        selectedSubjectIdResult = selectedSubjectId,
                        subjectsChangedFlag = subjectsChanged,
                        onConsumeNavigationResults = {
                            entry.savedStateHandle.remove<String>(RESULT_SELECTED_SUBJECT_ID)
                            entry.savedStateHandle[RESULT_SUBJECTS_CHANGED] = false
                        },
                        onOpenSubjects = {
                            navController.navigate(StudyMindRoute.Subjects) {
                                launchSingleTop = true
                            }
                        },
                        onOpenNotes = {
                            navController.navigate(StudyMindRoute.Notes) {
                                launchSingleTop = true
                            }
                        },
                        onOpenDocumentDetail = { documentId ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onOpenChatRoom = { conversationId ->
                            navController.navigate(StudyMindRoute.ChatRoom(conversationId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenQuizPlayer = { quizId ->
                            navController.navigate(StudyMindRoute.QuizPlayer(quizId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenFlashcardDeck = { deckId ->
                            navController.navigate(StudyMindRoute.FlashcardDeckDetail(deckId)) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message, actionLabel, onAction ->
                            coroutineScope.launch {
                                val res = snackbarHostState.showSnackbar(
                                    message = message,
                                    actionLabel = actionLabel,
                                    withDismissAction = actionLabel != null
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onAction?.invoke()
                                }
                            }
                        }
                    )
                }

                // Active Learning Tab 2: Practice Hub (Flashcards SM-2 & AI Quiz)
                composable<StudyMindRoute.PracticeHub> {
                    PracticeHubScreen(
                        onOpenDueReview = {
                            navController.navigate(StudyMindRoute.FlashcardReview()) {
                                launchSingleTop = true
                            }
                        },
                        onOpenDeckDetail = { deckId ->
                            navController.navigate(StudyMindRoute.FlashcardDeckDetail(deckId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenQuizPlayer = { quizId ->
                            navController.navigate(StudyMindRoute.QuizPlayer(quizId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenNotes = {
                            navController.navigate(StudyMindRoute.Notes) {
                                launchSingleTop = true
                            }
                        },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onOpenSubjects = {
                            navController.navigate(StudyMindRoute.Subjects) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // Quiz Player
                composable<StudyMindRoute.QuizPlayer> {
                    QuizPlayerScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToResult = { attemptId ->
                            navController.navigate(StudyMindRoute.QuizResult(attemptId)) {
                                popUpTo<StudyMindRoute.QuizPlayer> { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // Quiz Result (with jump back to exact PDF source page)
                composable<StudyMindRoute.QuizResult> {
                    QuizResultScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onRetakeQuiz = { quizId ->
                            navController.navigate(StudyMindRoute.QuizPlayer(quizId)) {
                                popUpTo<StudyMindRoute.QuizResult> { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                // Flashcard Deck Detail
                composable<StudyMindRoute.FlashcardDeckDetail> {
                    FlashcardDeckDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onStartReview = { deckId ->
                            navController.navigate(StudyMindRoute.FlashcardReview(deckId = deckId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // Flashcard SM-2 Review
                composable<StudyMindRoute.FlashcardReview> {
                    FlashcardReviewScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // Global Study Notebook
                composable<StudyMindRoute.Notes> {
                    NotesScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenDocumentPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S05: Subject Management
                composable<StudyMindRoute.Subjects> {
                    SubjectsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onSelectSubjectForFilter = { subjectId ->
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(RESULT_SELECTED_SUBJECT_ID, subjectId)
                            navController.popBackStack()
                        },
                        onSubjectsChanged = {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(RESULT_SUBJECTS_CHANGED, true)
                        },
                        onOpenQuizPlayer = { quizId ->
                            navController.navigate(StudyMindRoute.QuizPlayer(quizId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenFlashcardDeck = { deckId ->
                            navController.navigate(StudyMindRoute.FlashcardDeckDetail(deckId)) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S06: Document Detail (PDF Viewer / AI Summary / Related Chats)
                composable<StudyMindRoute.DocumentDetail> {
                    DocumentDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onLibraryChanged = {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(RESULT_SUBJECTS_CHANGED, true)
                        },
                        onOpenChatRoom = { conversationId ->
                            navController.navigate(StudyMindRoute.ChatRoom(conversationId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenQuizPlayer = { quizId ->
                            navController.navigate(StudyMindRoute.QuizPlayer(quizId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenFlashcardDeck = { deckId ->
                            navController.navigate(StudyMindRoute.FlashcardDeckDetail(deckId)) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S07: Conversations (Tab 2)
                composable<StudyMindRoute.Conversations> { entry ->
                    val conversationsChanged by entry.savedStateHandle
                        .getStateFlow(RESULT_CONVERSATIONS_CHANGED, false)
                        .collectAsStateWithLifecycle()

                    ConversationsScreen(
                        conversationsChangedFlag = conversationsChanged,
                        onConsumeChangedFlag = {
                            entry.savedStateHandle[RESULT_CONVERSATIONS_CHANGED] = false
                        },
                        onOpenChatRoom = { conversationId ->
                            navController.navigate(StudyMindRoute.ChatRoom(conversationId)) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S08: RAG Chat Room (Back from S06 citation jump returns here at exact scroll state)
                composable<StudyMindRoute.ChatRoom> {
                    ChatRoomScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onConversationsChanged = {
                            navController.previousBackStackEntry
                                ?.savedStateHandle
                                ?.set(RESULT_CONVERSATIONS_CHANGED, true)
                        },
                        onOpenDocumentAtPage = { documentId, pageNumber ->
                            navController.navigate(
                                StudyMindRoute.DocumentDetail(
                                    documentId = documentId,
                                    initialTab = DocumentDetailTab.PDF,
                                    initialPage = pageNumber
                                )
                            ) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S09: Account (Tab 3)
                composable<StudyMindRoute.Account> {
                    AccountScreen(
                        onNavigateToChangePassword = {
                            navController.navigate(StudyMindRoute.ChangePassword) {
                                launchSingleTop = true
                            }
                        },
                        onShowSnackbar = { message ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    )
                }

                // S10: Change Password (no Bottom Navigation Bar)
                composable<StudyMindRoute.ChangePassword> {
                    ChangePasswordScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

private fun clearSavedMainTabBackStacks(navController: NavHostController) {
    runCatching { navController.clearBackStack<StudyMindRoute.Library>() }
    runCatching { navController.clearBackStack<StudyMindRoute.PracticeHub>() }
    runCatching { navController.clearBackStack<StudyMindRoute.Conversations>() }
    runCatching { navController.clearBackStack<StudyMindRoute.Account>() }
}
