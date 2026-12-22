package com.pynb.app.domain.usecase

import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ExecutionOutcome
import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.repository.PythonKernelRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

class ObserveKernelRuntimeUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    operator fun invoke(): StateFlow<KernelRuntimeInfo> = repository.runtimeInfo
}

class EnsureKernelReadyUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(): KernelRuntimeInfo = repository.ensureInitialized()
}

class ExecutePythonCodeUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(code: String): ExecutionOutcome = repository.executeCode(code)
}

class InstallPythonPackageUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(packageSpec: String): ExecutionOutcome = repository.installPackage(packageSpec)
}

class InterruptKernelUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(): Boolean = repository.interruptExecution()
}

class RestartKernelUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(): KernelRuntimeInfo = repository.restartKernel()
}

class CompleteCodeUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(code: String, cursorOffset: Int): List<CompletionSuggestion> =
        repository.fetchCompletions(code, cursorOffset)
}

class CheckCodeDiagnosticsUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(code: String): List<CodeDiagnostic> =
        repository.checkDiagnostics(code)
}

class RefreshKernelRuntimeUseCase @Inject constructor(
    private val repository: PythonKernelRepository,
) {
    suspend operator fun invoke(): KernelRuntimeInfo = repository.refreshRuntimeInfo()
}
