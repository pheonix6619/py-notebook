package com.pynb.app.ui.console

import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ConsoleEntry
import com.pynb.app.domain.model.KernelRuntimeInfo

data class ConsoleUiState(
    val inputText: String = "",
    val cursorOffset: Int = 0,
    val multiLineMode: Boolean = true,
    val isExecuting: Boolean = false,
    val entries: List<ConsoleEntry> = emptyList(),
    val completions: List<CompletionSuggestion> = emptyList(),
    val runtimeInfo: KernelRuntimeInfo = KernelRuntimeInfo(),
    val zoomedImage: CellOutput.ImageOutput? = null,
)

sealed interface ConsoleUiEvent {
    data class InputChanged(val text: String, val cursorOffset: Int) : ConsoleUiEvent
    data object ToggleMultiLine : ConsoleUiEvent
    data object SubmitInput : ConsoleUiEvent
    data object InterruptExecution : ConsoleUiEvent
    data object RestartKernel : ConsoleUiEvent
    data object ClearHistory : ConsoleUiEvent
    data class ApplyCompletion(val suggestion: CompletionSuggestion) : ConsoleUiEvent
    data object AcceptTopCompletion : ConsoleUiEvent
    data object DismissCompletions : ConsoleUiEvent
    data class ZoomImage(val image: CellOutput.ImageOutput?) : ConsoleUiEvent
}

sealed interface ConsoleUiEffect {
    data class ShowMessage(val message: String) : ConsoleUiEffect
}
