package com.pynb.app.ui.console

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.AppSettings
import com.pynb.app.domain.model.ConsoleEntry
import com.pynb.app.domain.usecase.CompleteCodeUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.ExecutePythonCodeUseCase
import com.pynb.app.domain.usecase.InterruptKernelUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.ObserveSettingsUseCase
import com.pynb.app.domain.usecase.RestartKernelUseCase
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
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class ConsoleViewModel @Inject constructor(
    private val ensureKernelReady: EnsureKernelReadyUseCase,
    private val executePythonCode: ExecutePythonCodeUseCase,
    private val interruptKernel: InterruptKernelUseCase,
    private val restartKernel: RestartKernelUseCase,
    private val completeCode: CompleteCodeUseCase,
    observeKernelRuntime: ObserveKernelRuntimeUseCase,
    private val observeSettings: ObserveSettingsUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(ConsoleUiState())
    val state: StateFlow<ConsoleUiState> = _state.asStateFlow()

    private val _effects = Channel<ConsoleUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var completionJob: Job? = null
    private var lastCursorOffset: Int = 0

    init {
        viewModelScope.launch {
            observeKernelRuntime().collect { info ->
                _state.update { it.copy(runtimeInfo = info) }
            }
        }
        viewModelScope.launch {
            try {
                ensureKernelReady()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(ConsoleUiEffect.ShowMessage(err.message ?: "Python failed to start"))
            }
        }
    }

    fun onEvent(event: ConsoleUiEvent) {
        when (event) {
            is ConsoleUiEvent.InputChanged -> handleInputChanged(event.text, event.cursorOffset)
            ConsoleUiEvent.ToggleMultiLine -> _state.update { it.copy(multiLineMode = !it.multiLineMode) }
            ConsoleUiEvent.SubmitInput -> submitCode()
            ConsoleUiEvent.InterruptExecution -> viewModelScope.launch {
                runCatching { interruptKernel() }
            }
            ConsoleUiEvent.RestartKernel -> performRestart()
            ConsoleUiEvent.ClearHistory -> _state.update { it.copy(entries = emptyList()) }
            is ConsoleUiEvent.ApplyCompletion -> _state.update { current ->
                val pos = lastCursorOffset.coerceIn(0, current.inputText.length)
                val suffix = event.suggestion.insertSuffix
                val updated = current.inputText.substring(0, pos) + suffix + current.inputText.substring(pos)
                lastCursorOffset = pos + suffix.length
                current.copy(
                    inputText = updated,
                    completions = emptyList(),
                )
            }
            is ConsoleUiEvent.ZoomImage -> _state.update { it.copy(zoomedImage = event.image) }
        }
    }

    private fun handleInputChanged(text: String, cursorOffset: Int) {
        lastCursorOffset = cursorOffset
        _state.update { it.copy(inputText = text) }
        completionJob?.cancel()
        val currentSettings: AppSettings = observeSettings().value
        if (!currentSettings.jediAutocomplete || text.isBlank()) {
            _state.update { it.copy(completions = emptyList()) }
            return
        }
        completionJob = viewModelScope.launch {
            delay(180L)
            try {
                val items = completeCode(text, cursorOffset)
                _state.update { it.copy(completions = items) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _state.update { it.copy(completions = emptyList()) }
            }
        }
    }

    private fun submitCode() {
        val code = _state.value.inputText
        if (code.isBlank() || _state.value.isExecuting) return

        viewModelScope.launch {
            _state.update { it.copy(isExecuting = true, inputText = "", completions = emptyList()) }
            try {
                val outcome = executePythonCode(code)
                val entry = ConsoleEntry(id = UUID.randomUUID().toString(), code = code, outcome = outcome)
                _state.update { current ->
                    current.copy(isExecuting = false, entries = current.entries + entry)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { current ->
                    current.copy(
                        isExecuting = false,
                        inputText = if (current.inputText.isEmpty()) code else current.inputText,
                    )
                }
                _effects.send(ConsoleUiEffect.ShowMessage(err.message ?: "Execution failed"))
            }
        }
    }

    private fun performRestart() {
        viewModelScope.launch {
            try {
                restartKernel()
                _effects.send(ConsoleUiEffect.ShowMessage("Python kernel restarted"))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(ConsoleUiEffect.ShowMessage(err.message ?: "Restart failed"))
            }
        }
    }
}
