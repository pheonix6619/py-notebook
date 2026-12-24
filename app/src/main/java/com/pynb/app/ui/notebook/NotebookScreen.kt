package com.pynb.app.ui.notebook

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import com.pynb.app.R
import com.pynb.app.domain.model.CellType
import com.pynb.app.ui.notebook.components.CodeCellCard
import com.pynb.app.ui.notebook.components.MarkdownCellCard
import com.pynb.app.ui.notebook.components.PythonSymbolBar
import com.pynb.app.ui.shared.CompletionPopup
import com.pynb.app.ui.shared.PlotZoomDialog
import com.pynb.app.ui.shared.inlineGhostText
import com.pynb.app.ui.shared.readUriBytesWithName
import com.pynb.app.ui.shared.shareWorkspaceFile
import kotlinx.coroutines.launch

@Composable
fun NotebookRoute(
    onNavigateBack: () -> Unit,
    viewModel: NotebookViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val datasetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                readUriBytesWithName(context, uri)
                    .onSuccess { (name, bytes) ->
                        viewModel.onEvent(NotebookUiEvent.ImportDataset(name, bytes))
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Unable to read selected dataset")
                    }
            }
        }
    }

    BackHandler(enabled = state.hasUnsavedChanges) {
        viewModel.onEvent(NotebookUiEvent.BackRequested)
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                NotebookUiEffect.NavigateBack -> onNavigateBack()
                is NotebookUiEffect.ShareLocalFile -> {
                    if (!shareWorkspaceFile(context, effect.absolutePath, effect.mimeType)) {
                        snackbarHostState.showSnackbar("No app available to share this file")
                    }
                }
                is NotebookUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    NotebookScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onAddDataset = { datasetLauncher.launch(arrayOf("*/*")) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotebookScreen(
    state: NotebookUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (NotebookUiEvent) -> Unit,
    onAddDataset: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isRunning = state.runningCellId != null
    val config = LocalConfiguration.current
    val isCompactLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenHeightDp < 500
    val editingCell = state.editingCellId?.let { id -> state.cells.firstOrNull { it.id == id } }
    val isEditingCodeCell = editingCell?.type == CellType.CODE

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                navigationIcon = {
                    IconButton(onClick = { onEvent(NotebookUiEvent.BackRequested) }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.notebook_back))
                    }
                },
                title = {
                    Column {
                        Text(state.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!isCompactLandscape) {
                            Text(
                                text = if (state.hasUnsavedChanges) {
                                    stringResource(R.string.notebook_unsaved)
                                } else {
                                    "${stringResource(R.string.notebook_saved)} · Python ${state.runtimeInfo.pythonVersion}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            if (isRunning) onEvent(NotebookUiEvent.InterruptExecution)
                            else onEvent(NotebookUiEvent.RunAllCells)
                        },
                        colors = if (isRunning) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                    ) {
                        Text(stringResource(if (isRunning) R.string.notebook_stop else R.string.notebook_run_all))
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.notebook_more))
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notebook_save)) },
                                onClick = { menuExpanded = false; onEvent(NotebookUiEvent.SaveNotebook) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notebook_add_dataset)) },
                                onClick = { menuExpanded = false; onAddDataset() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notebook_clear_outputs)) },
                                onClick = { menuExpanded = false; onEvent(NotebookUiEvent.ClearAllOutputs) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notebook_export_ipynb)) },
                                onClick = { menuExpanded = false; onEvent(NotebookUiEvent.ExportNotebook) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.kernel_restart)) },
                                onClick = { menuExpanded = false; onEvent(NotebookUiEvent.RestartKernel) },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            state.telemetry?.let { telemetry ->
                TelemetryStrip(telemetry = telemetry)
            }

            when {
                state.isLoading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.errorMessage != null -> Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.errorMessage, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { onEvent(NotebookUiEvent.RetryLoad) }) {
                        Text(stringResource(R.string.files_retry))
                    }
                }
                else -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        horizontal = if (isCompactLandscape) 12.dp else 16.dp,
                        vertical = if (isCompactLandscape) 8.dp else 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactLandscape) 8.dp else 12.dp),
                ) {
                    if (state.cells.isEmpty()) {
                        item(key = "empty_state") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(stringResource(R.string.notebook_empty_title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(R.string.notebook_empty_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    items(state.cells, key = { it.id }, contentType = { it.type }) { cell ->
                        if (cell.type == CellType.MARKDOWN) {
                            MarkdownCellCard(
                                cell = cell,
                                isEditing = state.editingCellId == cell.id,
                                onTapEdit = { onEvent(NotebookUiEvent.FocusCell(cell.id, enterEdit = true)) },
                                onDoneEdit = { onEvent(NotebookUiEvent.ExitEditMode) },
                                onSourceChange = { src -> onEvent(NotebookUiEvent.UpdateCellSource(cell.id, src, src.length)) },
                                onMoveUp = { onEvent(NotebookUiEvent.MoveCell(cell.id, -1)) },
                                onMoveDown = { onEvent(NotebookUiEvent.MoveCell(cell.id, 1)) },
                                onToggleToCode = { onEvent(NotebookUiEvent.ToggleCellType(cell.id)) },
                                onDelete = { onEvent(NotebookUiEvent.DeleteCell(cell.id)) },
                            )
                        } else {
                            CodeCellCard(
                                cell = cell,
                                isActive = state.activeCellId == cell.id,
                                isEditing = state.editingCellId == cell.id,
                                isRunning = state.runningCellId == cell.id,
                                activeCursorOffset = state.activeCursorOffset,
                                fontScale = state.settings.codeFontScale,
                                wrapLines = state.settings.wrapLongLines,
                                diagnostics = state.diagnosticsByCell[cell.id].orEmpty(),
                                completions = if (state.editingCellId == cell.id) state.completions else emptyList(),
                                onTapCell = { onEvent(NotebookUiEvent.FocusCell(cell.id, enterEdit = true)) },
                                onRunOrStop = {
                                    if (state.runningCellId == cell.id) onEvent(NotebookUiEvent.InterruptExecution)
                                    else onEvent(NotebookUiEvent.RunCell(cell.id))
                                },
                                onDoubleEnterRun = { onEvent(NotebookUiEvent.RunCell(cell.id)) },
                                onSourceChange = { src, cursor ->
                                    onEvent(NotebookUiEvent.UpdateCellSource(cell.id, src, cursor))
                                },
                                onAcceptTopCompletion = { onEvent(NotebookUiEvent.AcceptTopCompletion) },
                                onDismissCompletions = { onEvent(NotebookUiEvent.DismissCompletions) },
                                onMoveUp = { onEvent(NotebookUiEvent.MoveCell(cell.id, -1)) },
                                onMoveDown = { onEvent(NotebookUiEvent.MoveCell(cell.id, 1)) },
                                onToggleType = { onEvent(NotebookUiEvent.ToggleCellType(cell.id)) },
                                onDelete = { onEvent(NotebookUiEvent.DeleteCell(cell.id)) },
                                onImageClick = { img -> onEvent(NotebookUiEvent.ZoomImage(img)) },
                            )
                        }
                    }
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilledTonalButton(
                                onClick = { onEvent(NotebookUiEvent.AddCell(CellType.CODE)) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.notebook_add_code))
                            }
                            OutlinedButton(
                                onClick = { onEvent(NotebookUiEvent.AddCell(CellType.MARKDOWN)) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.notebook_add_markdown))
                            }
                        }
                    }
                }
            }

            if (isEditingCodeCell && editingCell != null) {
                val targetCellId = editingCell.id
                if (state.completions.isNotEmpty()) {
                    val hasGhost = inlineGhostText(editingCell.source, state.activeCursorOffset, state.completions).isNotEmpty()
                    CompletionPopup(
                        completions = state.completions,
                        hasGhostText = hasGhost,
                        isCompact = isCompactLandscape,
                        onApply = { suggestion -> onEvent(NotebookUiEvent.ApplyCompletion(suggestion)) },
                        onDismiss = { onEvent(NotebookUiEvent.DismissCompletions) },
                    )
                }
                if (state.settings.codingSymbolBar) {
                    PythonSymbolBar(
                        isRunning = isRunning,
                        hasCompletions = state.completions.isNotEmpty(),
                        onRunOrStop = {
                            if (isRunning) onEvent(NotebookUiEvent.InterruptExecution)
                            else onEvent(NotebookUiEvent.RunCell(targetCellId))
                        },
                        onAcceptTopCompletion = { onEvent(NotebookUiEvent.AcceptTopCompletion) },
                        onInsertSymbol = { text, back -> onEvent(NotebookUiEvent.InsertSymbol(text, back)) },
                    )
                }
            }
        }
    }

    if (state.showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { onEvent(NotebookUiEvent.DismissUnsavedDialog) },
            title = { Text(stringResource(R.string.notebook_save_prompt_title)) },
            text = { Text(stringResource(R.string.notebook_save_prompt_body)) },
            confirmButton = {
                Button(onClick = { onEvent(NotebookUiEvent.SaveAndExit) }) {
                    Text(stringResource(R.string.notebook_save))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onEvent(NotebookUiEvent.DiscardAndExit) }) {
                        Text(stringResource(R.string.notebook_discard))
                    }
                    TextButton(onClick = { onEvent(NotebookUiEvent.DismissUnsavedDialog) }) {
                        Text(stringResource(R.string.notebook_cancel))
                    }
                }
            },
        )
    }

    state.zoomedImage?.let { image ->
        PlotZoomDialog(
            imageOutput = image,
            onDismiss = { onEvent(NotebookUiEvent.ZoomImage(null)) },
            onShare = { rel -> onEvent(NotebookUiEvent.ShareSavedImage(rel)) },
        )
    }
}

@Composable
private fun TelemetryStrip(telemetry: RunTelemetry) {
    val mins = telemetry.elapsedSeconds / 60
    val secs = telemetry.elapsedSeconds % 60
    val timeLabel = String.format(Locale.US, "%02d:%02d", mins, secs)
    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Running [${telemetry.currentStep}/${telemetry.totalSteps}]",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "${telemetry.rssMb} MB · $timeLabel",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { telemetry.currentStep.toFloat() / telemetry.totalSteps.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
