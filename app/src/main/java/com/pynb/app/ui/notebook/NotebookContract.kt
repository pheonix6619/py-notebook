package com.pynb.app.ui.notebook

import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.model.NotebookCell

data class RunTelemetry(
    val currentStep: Int,
    val totalSteps: Int,
    val elapsedSeconds: Long,
    val rssMb: Double,
)

data class NotebookUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val fileName: String = "",
    val cells: List<NotebookCell> = emptyList(),
    val activeCellId: String? = null,
    val editingCellId: String? = null,
    val activeCursorOffset: Int = 0,
    val hasUnsavedChanges: Boolean = false,
    val lastSavedEpochMs: Long = 0L,
    val runningCellId: String? = null,
    val telemetry: RunTelemetry? = null,
    val completions: List<CompletionSuggestion> = emptyList(),
    val diagnosticsByCell: Map<String, List<CodeDiagnostic>> = emptyMap(),
    val runtimeInfo: KernelRuntimeInfo = KernelRuntimeInfo(),
    val settings: AppSettings = AppSettings(),
    val zoomedImage: CellOutput.ImageOutput? = null,
    val showUnsavedExitDialog: Boolean = false,
)

sealed interface NotebookUiEvent {
    data object RetryLoad : NotebookUiEvent
    data object BackRequested : NotebookUiEvent
    data object DismissUnsavedDialog : NotebookUiEvent
    data object SaveAndExit : NotebookUiEvent
    data object DiscardAndExit : NotebookUiEvent
    data class FocusCell(val cellId: String, val enterEdit: Boolean) : NotebookUiEvent
    data object ExitEditMode : NotebookUiEvent
    data class UpdateCellSource(val cellId: String, val source: String, val cursorOffset: Int) : NotebookUiEvent
    data class InsertSymbol(val insertText: String, val cursorBackOffset: Int = 0) : NotebookUiEvent
    data class ApplyCompletion(val suggestion: CompletionSuggestion) : NotebookUiEvent
    data object AcceptTopCompletion : NotebookUiEvent
    data object DismissCompletions : NotebookUiEvent
    data class RunCell(val cellId: String) : NotebookUiEvent
    data object RunAllCells : NotebookUiEvent
    data object InterruptExecution : NotebookUiEvent
    data object RestartKernel : NotebookUiEvent
    data class AddCell(val type: CellType, val afterCellId: String? = null) : NotebookUiEvent
    data class MoveCell(val cellId: String, val delta: Int) : NotebookUiEvent
    data class ToggleCellType(val cellId: String) : NotebookUiEvent
    data class DeleteCell(val cellId: String) : NotebookUiEvent
    data object SaveNotebook : NotebookUiEvent
    data object ClearAllOutputs : NotebookUiEvent
    data object ExportNotebook : NotebookUiEvent
    data class ImportDataset(val displayName: String, val bytes: ByteArray) : NotebookUiEvent {
        override fun equals(other: Any?): Boolean =
            other is ImportDataset && displayName == other.displayName && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = displayName.hashCode() * 31 + bytes.contentHashCode()
    }
    data class ZoomImage(val image: CellOutput.ImageOutput?) : NotebookUiEvent
    data class ShareSavedImage(val relativePath: String) : NotebookUiEvent
}

sealed interface NotebookUiEffect {
    data object NavigateBack : NotebookUiEffect
    data class ShareLocalFile(val absolutePath: String, val mimeType: String) : NotebookUiEffect
    data class ShowMessage(val message: String) : NotebookUiEffect
}
