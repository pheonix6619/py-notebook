package com.pynb.app.ui.notebook

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.usecase.CheckCodeDiagnosticsUseCase
import com.pynb.app.domain.usecase.CompleteCodeUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.ExecutePythonCodeUseCase
import com.pynb.app.domain.usecase.ImportWorkspaceFileUseCase
import com.pynb.app.domain.usecase.InterruptKernelUseCase
import com.pynb.app.domain.usecase.LoadNotebookUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.ResolveShareFileUseCase
import com.pynb.app.domain.usecase.RestartKernelUseCase
import com.pynb.app.domain.usecase.SaveNotebookUseCase
import com.pynb.app.ui.shared.applyCompletion
import com.pynb.app.ui.shared.datasetLoadSnippet
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class NotebookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val loadNotebook: LoadNotebookUseCase,
    private val saveNotebook: SaveNotebookUseCase,
    private val importWorkspaceFile: ImportWorkspaceFileUseCase,
    private val resolveShareFile: ResolveShareFileUseCase,
    private val ensureKernelReady: EnsureKernelReadyUseCase,
    private val executePythonCode: ExecutePythonCodeUseCase,
    private val interruptKernel: InterruptKernelUseCase,
    private val restartKernel: RestartKernelUseCase,
    private val completeCode: CompleteCodeUseCase,
    private val checkDiagnostics: CheckCodeDiagnosticsUseCase,
    observeKernelRuntime: ObserveKernelRuntimeUseCase,
    observeSettings: ObserveSettingsUseCase,
) : ViewModel() {

    private val requestedFileName: String = savedStateHandle.get<String>("fileName").orEmpty()

    private val _state = MutableStateFlow(NotebookUiState(fileName = requestedFileName))
    val state: StateFlow<NotebookUiState> = _state.asStateFlow()

    private val _effects = Channel<NotebookUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var activeRunJob: Job? = null
    private var timerJob: Job? = null
    private var assistJob: Job? = null

    override fun onCleared() {
        activeRunJob?.cancel()
        timerJob?.cancel()
        assistJob?.cancel()
        super.onCleared()
    }

    init {
        viewModelScope.launch {
            observeKernelRuntime().collect { info -> _state.update { it.copy(runtimeInfo = info) } }
        }
        viewModelScope.launch {
            observeSettings().collect { cfg ->
                _state.update { current ->
                    current.copy(
                        settings = cfg,
                        completions = if (!cfg.jediAutocomplete) emptyList() else current.completions,
                        diagnosticsByCell = if (!cfg.astDiagnostics) emptyMap() else current.diagnosticsByCell,
                    )
                }
            }
        }
        loadDocument()
    }

    fun onEvent(event: NotebookUiEvent) {
        when (event) {
            NotebookUiEvent.RetryLoad -> loadDocument()
            NotebookUiEvent.BackRequested -> handleBackRequested()
            NotebookUiEvent.DismissUnsavedDialog -> _state.update { it.copy(showUnsavedExitDialog = false) }
            NotebookUiEvent.SaveAndExit -> persistAndExit()
            NotebookUiEvent.DiscardAndExit -> viewModelScope.launch {
                if (activeRunJob?.isActive == true) {
                    runCatching { interruptKernel() }
                    activeRunJob?.cancel()
                }
                _state.update { it.copy(showUnsavedExitDialog = false) }
                _effects.send(NotebookUiEffect.NavigateBack)
            }
            is NotebookUiEvent.FocusCell -> {
                if (event.cellId != _state.value.editingCellId) {
                    assistJob?.cancel()
                }
                _state.update { current ->
                    val switchingEditCell = event.enterEdit && event.cellId != current.editingCellId
                    val focusedCursorOffset = if (switchingEditCell) {
                        current.cells.firstOrNull { it.id == event.cellId }?.source?.length ?: 0
                    } else {
                        current.activeCursorOffset
                    }
                    current.copy(
                        activeCellId = event.cellId,
                        editingCellId = if (event.enterEdit) event.cellId else current.editingCellId,
                        activeCursorOffset = focusedCursorOffset,
                        completions = if (event.cellId != current.editingCellId) emptyList() else current.completions,
                    )
                }
            }
            NotebookUiEvent.ExitEditMode -> {
                assistJob?.cancel()
                _state.update { it.copy(editingCellId = null, completions = emptyList()) }
            }
            is NotebookUiEvent.UpdateCellSource -> updateSource(event.cellId, event.source, event.cursorOffset)
            is NotebookUiEvent.InsertSymbol -> insertTextAtCursor(event.insertText, event.cursorBackOffset)
            is NotebookUiEvent.ApplyCompletion -> applyCompletionSuggestion(event.suggestion)
            NotebookUiEvent.AcceptTopCompletion -> {
                val top = _state.value.completions.firstOrNull() ?: return
                applyCompletionSuggestion(top)
            }
            NotebookUiEvent.DismissCompletions -> _state.update { it.copy(completions = emptyList()) }
            is NotebookUiEvent.RunCell -> launchRun(listOf(event.cellId))
            NotebookUiEvent.RunAllCells -> launchRun(
                _state.value.cells.filter { it.type == CellType.CODE }.map { it.id },
            )
            NotebookUiEvent.InterruptExecution -> viewModelScope.launch { interruptKernel() }
            NotebookUiEvent.RestartKernel -> performRestart()
            is NotebookUiEvent.AddCell -> addCell(event.type, event.afterCellId)
            is NotebookUiEvent.MoveCell -> moveCell(event.cellId, event.delta)
            is NotebookUiEvent.ToggleCellType -> toggleCellType(event.cellId)
            is NotebookUiEvent.DeleteCell -> deleteCell(event.cellId)
            NotebookUiEvent.SaveNotebook -> viewModelScope.launch { persistCurrent(showToast = true) }
            NotebookUiEvent.ClearAllOutputs -> _state.update { current ->
                current.copy(
                    cells = current.cells.map { it.copy(outputs = emptyList(), executionCount = null, elapsedMs = null) },
                    hasUnsavedChanges = true,
                )
            }
            NotebookUiEvent.ExportNotebook -> exportCurrent()
            is NotebookUiEvent.ImportDataset -> importDatasetAndInsertCell(event.displayName, event.bytes)
            is NotebookUiEvent.ZoomImage -> _state.update { it.copy(zoomedImage = event.image) }
            is NotebookUiEvent.ShareSavedImage -> shareRelative(event.relativePath, "image/png")
        }
    }

    private fun loadDocument() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            launch {
                runCatching { ensureKernelReady() }
            }
            try {
                val doc = loadNotebook(requestedFileName)
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        fileName = doc.fileName,
                        cells = doc.cells,
                        activeCellId = doc.cells.firstOrNull()?.id,
                        lastSavedEpochMs = doc.lastSavedEpochMs,
                        hasUnsavedChanges = false,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(isLoading = false, errorMessage = err.message ?: "Unable to open notebook") }
            }
        }
    }

    private fun handleBackRequested() {
        if (_state.value.hasUnsavedChanges) {
            _state.update { it.copy(showUnsavedExitDialog = true) }
        } else {
            viewModelScope.launch {
                if (activeRunJob?.isActive == true) {
                    runCatching { interruptKernel() }
                    activeRunJob?.cancel()
                }
                _effects.send(NotebookUiEffect.NavigateBack)
            }
        }
    }

    private fun persistAndExit() {
        viewModelScope.launch {
            _state.update { it.copy(showUnsavedExitDialog = false) }
            val saved = persistCurrent(showToast = false)
            if (saved) {
                if (activeRunJob?.isActive == true) {
                    runCatching { interruptKernel() }
                    activeRunJob?.cancel()
                }
                _effects.send(NotebookUiEffect.NavigateBack)
            }
        }
    }

    private fun updateSource(cellId: String, source: String, cursorOffset: Int) {
        val currentState = _state.value
        val prevText = currentState.cells.firstOrNull { it.id == cellId }?.source
        val prevCursor = currentState.activeCursorOffset
        val textChanged = prevText != source
        _state.update { current ->
            current.copy(
                cells = if (textChanged) {
                    current.cells.map { cell -> if (cell.id == cellId) cell.copy(source = source) else cell }
                } else {
                    current.cells
                },
                activeCursorOffset = cursorOffset,
                completions = if (!textChanged && cursorOffset != prevCursor) emptyList() else current.completions,
                hasUnsavedChanges = current.hasUnsavedChanges || textChanged,
            )
        }
        if (!textChanged) {
            if (cursorOffset != prevCursor) {
                assistJob?.cancel()
            }
            return
        }
        scheduleAssist(cellId, source, cursorOffset)
    }

    private fun scheduleAssist(cellId: String, source: String, cursorOffset: Int) {
        assistJob?.cancel()
        val settings = _state.value.settings
        if (!settings.jediAutocomplete && !settings.astDiagnostics) return
        assistJob = viewModelScope.launch {
            delay(90L)
            try {
                val completions = if (settings.jediAutocomplete && source.isNotBlank()) {
                    completeCode(source, cursorOffset)
                } else {
                    emptyList()
                }
                val diagnostics = if (settings.astDiagnostics) {
                    checkDiagnostics(source)
                } else {
                    emptyList()
                }
                _state.update { current ->
                    val stillSameTarget = current.editingCellId == cellId && current.activeCursorOffset == cursorOffset
                    val cellStillExists = current.cells.any { it.id == cellId }
                    current.copy(
                        completions = if (stillSameTarget) completions else current.completions,
                        diagnosticsByCell = if (cellStillExists) {
                            current.diagnosticsByCell + (cellId to diagnostics)
                        } else {
                            current.diagnosticsByCell - cellId
                        },
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Assistant features must never interrupt typing.
            }
        }
    }

    private fun insertTextAtCursor(insertText: String, cursorBackOffset: Int) {
        val current = _state.value
        val targetId = current.editingCellId ?: current.activeCellId ?: return
        val cell = current.cells.firstOrNull { it.id == targetId } ?: return
        val pos = current.activeCursorOffset.coerceIn(0, cell.source.length)
        val updatedText = cell.source.substring(0, pos) + insertText + cell.source.substring(pos)
        val nextCursor = (pos + insertText.length - cursorBackOffset).coerceIn(0, updatedText.length)
        updateSource(targetId, updatedText, nextCursor)
    }

    private fun applyCompletionSuggestion(suggestion: CompletionSuggestion) {
        val current = _state.value
        val targetId = current.editingCellId ?: current.activeCellId ?: return
        val cell = current.cells.firstOrNull { it.id == targetId } ?: return
        val (updatedText, nextCursor) = applyCompletion(cell.source, current.activeCursorOffset, suggestion)
        assistJob?.cancel()
        _state.update { state ->
            state.copy(
                cells = state.cells.map { if (it.id == targetId) it.copy(source = updatedText) else it },
                activeCursorOffset = nextCursor,
                completions = emptyList(),
                hasUnsavedChanges = state.hasUnsavedChanges || updatedText != cell.source,
            )
        }
        val insertedText = suggestion.insertText.ifEmpty { suggestion.insertSuffix }
        val shouldChain = insertedText.endsWith('.') || insertedText.endsWith(' ') || insertedText.endsWith('/')
        if (shouldChain && current.settings.jediAutocomplete) {
            scheduleAssist(targetId, updatedText, nextCursor)
        }
    }

    private fun launchRun(targetCellIds: List<String>) {
        if (targetCellIds.isEmpty() || activeRunJob?.isActive == true) return
        assistJob?.cancel()
        _state.update { it.copy(completions = emptyList()) }
        activeRunJob = viewModelScope.launch {
            val startedMs = System.currentTimeMillis()
            startTelemetryTimer(startedMs)
            try {
                val timeoutSeconds = _state.value.settings.cellTimeoutSeconds
                val timeoutMs = timeoutSeconds * 1000L
                for ((idx, cellId) in targetCellIds.withIndex()) {
                    val cell = _state.value.cells.firstOrNull { it.id == cellId } ?: continue
                    _state.update { current ->
                        current.copy(
                            runningCellId = cellId,
                            telemetry = RunTelemetry(
                                currentStep = idx + 1,
                                totalSteps = targetCellIds.size,
                                elapsedSeconds = (System.currentTimeMillis() - startedMs) / 1000L,
                                rssMb = current.runtimeInfo.rssMb,
                            ),
                        )
                    }
                    val outcome = withTimeoutOrNull(timeoutMs) { executePythonCode(cell.source) }
                    if (outcome == null) {
                        runCatching { interruptKernel() }
                        val timeoutErr = CellOutput.ErrorOutput(
                            errorName = "TimeoutError",
                            errorValue = "Cell timed out after ${timeoutSeconds}s",
                            tracebackLines = emptyList(),
                        )
                        applyCellOutputs(cellId, cell.executionCount, cell.elapsedMs, listOf(timeoutErr))
                        break
                    }
                    applyCellOutputs(cellId, outcome.executionCount, outcome.elapsedMs, outcome.outputs)
                    if (!outcome.succeeded && targetCellIds.size > 1) break
                }
                if (_state.value.settings.autoSaveNotebooks) {
                    persistCurrent(showToast = false)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(NotebookUiEffect.ShowMessage(err.message ?: "Execution error"))
            } finally {
                timerJob?.cancel()
                _state.update { it.copy(runningCellId = null, telemetry = null) }
            }
        }
    }

    private fun startTelemetryTimer(startedMs: Long) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _state.update { current ->
                    val activeTelemetry = current.telemetry ?: return@update current
                    current.copy(
                        telemetry = activeTelemetry.copy(
                            elapsedSeconds = (System.currentTimeMillis() - startedMs) / 1000L,
                            rssMb = current.runtimeInfo.rssMb,
                        ),
                    )
                }
            }
        }
    }

    private fun applyCellOutputs(
        cellId: String,
        execCount: Int?,
        elapsedMs: Double?,
        outputs: List<CellOutput>,
    ) {
        _state.update { current ->
            current.copy(
                cells = current.cells.map { cell ->
                    if (cell.id == cellId) {
                        cell.copy(executionCount = execCount, elapsedMs = elapsedMs, outputs = outputs)
                    } else {
                        cell
                    }
                },
                hasUnsavedChanges = true,
            )
        }
    }

    private fun performRestart() {
        viewModelScope.launch {
            try {
                restartKernel()
                _effects.send(NotebookUiEffect.ShowMessage("Kernel restarted"))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(NotebookUiEffect.ShowMessage(err.message ?: "Restart failed"))
            }
        }
    }

    private fun addCell(type: CellType, afterCellId: String?) {
        val created = NotebookCell(id = UUID.randomUUID().toString().take(8), type = type, source = "")
        _state.update { current ->
            val list = current.cells.toMutableList()
            val index = afterCellId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
            if (index in list.indices) list.add(index + 1, created) else list.add(created)
            current.copy(
                cells = list,
                activeCellId = created.id,
                editingCellId = created.id,
                activeCursorOffset = 0,
                hasUnsavedChanges = true,
            )
        }
    }

    private fun moveCell(cellId: String, delta: Int) {
        _state.update { current ->
            val list = current.cells.toMutableList()
            val index = list.indexOfFirst { it.id == cellId }
            val next = index + delta
            if (index !in list.indices || next !in list.indices) return@update current
            val moved = list.removeAt(index)
            list.add(next, moved)
            current.copy(cells = list, hasUnsavedChanges = true)
        }
    }

    private fun toggleCellType(cellId: String) {
        _state.update { current ->
            current.copy(
                cells = current.cells.map { cell ->
                    if (cell.id == cellId) {
                        val nextType = if (cell.type == CellType.CODE) CellType.MARKDOWN else CellType.CODE
                        cell.copy(type = nextType, outputs = if (nextType == CellType.MARKDOWN) emptyList() else cell.outputs)
                    } else {
                        cell
                    }
                },
                hasUnsavedChanges = true,
            )
        }
    }

    private fun deleteCell(cellId: String) {
        if (_state.value.editingCellId == cellId) {
            assistJob?.cancel()
        }
        _state.update { current ->
            val updated = current.cells.filterNot { it.id == cellId }
            current.copy(
                cells = updated,
                editingCellId = if (current.editingCellId == cellId) null else current.editingCellId,
                diagnosticsByCell = current.diagnosticsByCell - cellId,
                completions = if (current.editingCellId == cellId) emptyList() else current.completions,
                hasUnsavedChanges = true,
            )
        }
    }

    private suspend fun persistCurrent(showToast: Boolean): Boolean {
        val current = _state.value
        val doc = NotebookDocument(
            fileName = current.fileName,
            pythonVersion = current.runtimeInfo.pythonVersion,
            cells = current.cells,
        )
        return try {
            val savedAt = saveNotebook(doc)
            _state.update { it.copy(hasUnsavedChanges = false, lastSavedEpochMs = savedAt) }
            if (showToast) {
                _effects.send(NotebookUiEffect.ShowMessage("Saved ${current.fileName}"))
            }
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Exception) {
            _effects.send(NotebookUiEffect.ShowMessage(err.message ?: "Failed to save ${current.fileName}"))
            false
        }
    }

    private fun exportCurrent() {
        viewModelScope.launch {
            if (persistCurrent(showToast = false)) {
                shareRelative(_state.value.fileName, "application/x-ipynb+json")
            }
        }
    }

    private fun importDatasetAndInsertCell(displayName: String, bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val safeName = if (displayName.endsWith(".ipynb", ignoreCase = true)) {
                    "${displayName.removeSuffix(".ipynb")}.txt"
                } else {
                    displayName
                }
                val imported = importWorkspaceFile(safeName, bytes)
                val snippet = datasetLoadSnippet(imported.relativePath)
                val newCell = NotebookCell(
                    id = UUID.randomUUID().toString().take(8),
                    type = CellType.CODE,
                    source = snippet,
                )
                _state.update { current ->
                    current.copy(
                        cells = current.cells + newCell,
                        activeCellId = newCell.id,
                        editingCellId = newCell.id,
                        activeCursorOffset = snippet.length,
                        hasUnsavedChanges = true,
                    )
                }
                _effects.send(NotebookUiEffect.ShowMessage("Added ${imported.relativePath} and inserted load cell"))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(NotebookUiEffect.ShowMessage(err.message ?: "Dataset import failed"))
            }
        }
    }

    private fun shareRelative(relativePath: String, mimeType: String) {
        viewModelScope.launch {
            try {
                val file = resolveShareFile(relativePath)
                _effects.send(NotebookUiEffect.ShareLocalFile(file.absolutePath, mimeType))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(NotebookUiEffect.ShowMessage(err.message ?: "Unable to share file"))
            }
        }
    }
}
