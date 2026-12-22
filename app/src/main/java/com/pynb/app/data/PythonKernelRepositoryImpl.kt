package com.pynb.app.data

import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ExecutionOutcome
import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.repository.PythonKernelRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PythonKernelRepositoryImpl @Inject constructor(
    private val pythonBridge: ChaquopyPythonBridge,
) : PythonKernelRepository {

    private val _runtimeInfo = MutableStateFlow(KernelRuntimeInfo())
    override val runtimeInfo: StateFlow<KernelRuntimeInfo> = _runtimeInfo.asStateFlow()

    override suspend fun ensureInitialized(): KernelRuntimeInfo {
        val (_, initJson) = pythonBridge.ensureModule()
        val raw = initJson ?: pythonBridge.callRuntimeInfo()
        val parsed = KernelPayloadParser.parseRuntimeInfo(raw)
        _runtimeInfo.update { parsed }
        return parsed
    }

    override suspend fun executeCode(code: String): ExecutionOutcome {
        _runtimeInfo.update { it.copy(busy = true) }
        return try {
            val outcome = KernelPayloadParser.parseExecutionOutcome(pythonBridge.callExecute(code))
            _runtimeInfo.update {
                it.copy(
                    busy = false,
                    execCount = outcome.executionCount,
                    rssMb = outcome.rssMb,
                )
            }
            outcome
        } catch (err: Exception) {
            _runtimeInfo.update { it.copy(busy = false) }
            throw err
        }
    }

    override suspend fun installPackage(packageSpec: String): ExecutionOutcome =
        KernelPayloadParser.parseExecutionOutcome(pythonBridge.callInstallPackage(packageSpec))

    override suspend fun interruptExecution(): Boolean = pythonBridge.callInterrupt()

    override suspend fun restartKernel(): KernelRuntimeInfo {
        val parsed = KernelPayloadParser.parseRuntimeInfo(pythonBridge.callRestart())
        _runtimeInfo.update { parsed }
        return parsed
    }

    override suspend fun fetchCompletions(code: String, cursorOffset: Int): List<CompletionSuggestion> =
        KernelPayloadParser.parseCompletions(pythonBridge.callComplete(code, cursorOffset))

    override suspend fun checkDiagnostics(code: String): List<CodeDiagnostic> =
        KernelPayloadParser.parseDiagnostics(pythonBridge.callDiagnostics(code))

    override suspend fun refreshRuntimeInfo(): KernelRuntimeInfo {
        val parsed = KernelPayloadParser.parseRuntimeInfo(pythonBridge.callRuntimeInfo())
        _runtimeInfo.update { parsed }
        return parsed
    }
}
