package com.pynb.app.domain.repository

import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ExecutionOutcome
import com.pynb.app.domain.model.KernelRuntimeInfo
import kotlinx.coroutines.flow.StateFlow

interface PythonKernelRepository {
    val runtimeInfo: StateFlow<KernelRuntimeInfo>

    suspend fun ensureInitialized(): KernelRuntimeInfo
    suspend fun executeCode(code: String): ExecutionOutcome
    suspend fun installPackage(packageSpec: String): ExecutionOutcome
    suspend fun interruptExecution(): Boolean
    suspend fun restartKernel(): KernelRuntimeInfo
    suspend fun fetchCompletions(code: String, cursorOffset: Int): List<CompletionSuggestion>
    suspend fun checkDiagnostics(code: String): List<CodeDiagnostic>
    suspend fun refreshRuntimeInfo(): KernelRuntimeInfo
}
