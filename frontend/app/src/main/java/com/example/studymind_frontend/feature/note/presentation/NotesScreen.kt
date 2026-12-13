package com.example.studymind_frontend.feature.note.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.studymind_frontend.feature.note.domain.model.NoteColorTag
import com.example.studymind_frontend.ui.components.LoadingStateView
import com.example.studymind_frontend.ui.components.StateFeedbackView
import com.example.studymind_frontend.ui.components.StudyMindTopBar
import com.example.studymind_frontend.ui.theme.StudyMindThemeDefaults

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    onNavigateBack: () -> Unit,
    onOpenDocumentPage: (documentId: String, pageNumber: Int?) -> Unit,
    onShowSnackbar: (String) -> Unit,
    viewModel: NotesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = StudyMindThemeDefaults.spacing

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is NotesEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudyMindTopBar(
                title = "Sổ tay ghi chú",
                subtitle = "${uiState.notes.size} ghi chú học tập",
                onNavigateBack = onNavigateBack,
                actions = {
                    IconButton(onClick = viewModel::onOpenCreateSheet) {
                        Icon(Icons.Rounded.Add, contentDescription = "Tạo ghi chú mới")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search box
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
                placeholder = { Text("Tìm tiêu đề hoặc nội dung ghi chú...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Xóa từ khóa")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenPadding, vertical = spacing.sm)
            )

            // Subject Filter Chips
            if (uiState.subjects.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = spacing.screenPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedSubjectId == null,
                        onClick = { viewModel.onSelectSubjectFilter(null) },
                        label = { Text("Tất cả môn") }
                    )
                    uiState.subjects.forEach { subject ->
                        FilterChip(
                            selected = uiState.selectedSubjectId == subject.id,
                            onClick = { viewModel.onSelectSubjectFilter(subject.id) },
                            label = { Text(subject.name) }
                        )
                    }
                }
            }

            // Color Tag Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NoteColorTag.entries.forEach { tag ->
                    val colors = noteTagColors(tag)
                    FilterChip(
                        selected = uiState.selectedColorTag == tag,
                        onClick = { viewModel.onSelectColorFilter(tag) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                            )
                        },
                        label = { Text(tag.label) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = { viewModel.loadNotes(isRefresh = true) },
                modifier = Modifier.weight(1f)
            ) {
                when {
                    uiState.isLoading -> LoadingStateView(message = "Đang tải sổ tay ghi chú...")

                    uiState.errorMessage != null && uiState.notes.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            StateFeedbackView(
                                icon = Icons.Rounded.ErrorOutline,
                                title = "Không tải được ghi chú",
                                description = uiState.errorMessage.orEmpty(),
                                actionLabel = "Thử lại",
                                onActionClick = { viewModel.loadNotes(false) },
                                isError = true
                            )
                        }
                    }

                    uiState.notes.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            StateFeedbackView(
                                icon = Icons.Rounded.EditNote,
                                title = "Chưa có ghi chú nào",
                                description = "Bạn có thể ghi chú trực tiếp khi đọc PDF, lưu câu trả lời AI từ Chat, hoặc tạo ghi chú mới ngay tại đây.",
                                actionLabel = "Tạo ghi chú mới",
                                onActionClick = viewModel::onOpenCreateSheet
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(spacing.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(spacing.md)
                        ) {
                            items(uiState.notes, key = { it.id }) { note ->
                                StudyNoteCard(
                                    note = note,
                                    onEditClick = { viewModel.onOpenEditSheet(note) },
                                    onTogglePinClick = { viewModel.onTogglePin(note) },
                                    onDeleteClick = { viewModel.onDeleteNote(note) },
                                    onSourceClick = onOpenDocumentPage
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showCreateSheet) {
        NoteEditorBottomSheet(
            sheetTitle = "Ghi chú mới",
            showPageNumberField = false,
            isSaving = uiState.isSavingNote,
            errorMessage = uiState.editorError,
            onDismiss = viewModel::onDismissEditor,
            onSave = viewModel::onSaveNote
        )
    }

    uiState.editingNote?.let { note ->
        NoteEditorBottomSheet(
            sheetTitle = "Chỉnh sửa ghi chú",
            initialTitle = note.title,
            initialContent = note.content,
            initialPageNumber = note.pageNumber,
            initialColorTag = note.colorTag,
            initialPinned = note.isPinned,
            showPageNumberField = note.documentId != null,
            isSaving = uiState.isSavingNote,
            errorMessage = uiState.editorError,
            onDismiss = viewModel::onDismissEditor,
            onSave = viewModel::onSaveNote
        )
    }
}
