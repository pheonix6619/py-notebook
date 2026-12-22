package com.pynb.app.ui.files

import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ExecutionOutcome
import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.WorkspaceCategory
import com.pynb.app.domain.model.WorkspaceItem
import com.pynb.app.domain.repository.PythonKernelRepository
import com.pynb.app.domain.repository.WorkspaceRepository
import com.pynb.app.domain.usecase.CreateNotebookUseCase
import com.pynb.app.domain.usecase.DeleteWorkspaceItemUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.ImportWorkspaceFileUseCase
import com.pynb.app.domain.usecase.ListWorkspaceItemsUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.RenameNotebookUseCase
import com.pynb.app.domain.usecase.ResolveShareFileUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun filterAndSearchNarrowVisibleWorkspaceItems() = runTest {
        val sampleItems = listOf(
            WorkspaceItem("welcome.ipynb", "welcome.ipynb", WorkspaceCategory.NOTEBOOKS, 100, 3L, isPinned = true),
            WorkspaceItem("data/sales.csv", "sales.csv", WorkspaceCategory.DATA, 200, 2L),
            WorkspaceItem("outputs/plot_001.png", "plot_001.png", WorkspaceCategory.OUTPUTS, 300, 1L),
        )
        val workspaceRepo = FakeWorkspaceRepository(sampleItems)
        val kernelRepo = FakeKernelRepository()
        val viewModel = FilesViewModel(
            listWorkspaceItems = ListWorkspaceItemsUseCase(workspaceRepo),
            createNotebook = CreateNotebookUseCase(workspaceRepo),
            renameNotebook = RenameNotebookUseCase(workspaceRepo),
            deleteWorkspaceItem = DeleteWorkspaceItemUseCase(workspaceRepo),
            importWorkspaceFile = ImportWorkspaceFileUseCase(workspaceRepo),
            resolveShareFile = ResolveShareFileUseCase(workspaceRepo),
            ensureKernelReady = EnsureKernelReadyUseCase(kernelRepo),
            observeKernelRuntime = ObserveKernelRuntimeUseCase(kernelRepo),
        )

        advanceUntilIdle()
        assertEquals(3, viewModel.state.value.visibleItems.size)

        viewModel.onEvent(FilesUiEvent.FilterSelected(WorkspaceFilter.DATA))
        assertEquals(1, viewModel.state.value.visibleItems.size)
        assertEquals("data/sales.csv", viewModel.state.value.visibleItems.first().relativePath)

        viewModel.onEvent(FilesUiEvent.FilterSelected(WorkspaceFilter.ALL))
        viewModel.onEvent(FilesUiEvent.SearchChanged("plot"))
        assertEquals(1, viewModel.state.value.visibleItems.size)
        assertEquals("outputs/plot_001.png", viewModel.state.value.visibleItems.first().relativePath)
    }
}

private class FakeWorkspaceRepository(
    private val items: List<WorkspaceItem>,
) : WorkspaceRepository {
    override suspend fun listItems(): List<WorkspaceItem> = items
    override suspend fun loadNotebook(fileName: String) = NotebookDocument(fileName, "3.13", emptyList())
    override suspend fun saveNotebook(document: NotebookDocument): Long = 1L
    override suspend fun createNotebook(requestedName: String) = NotebookDocument(requestedName, "3.13", emptyList())
    override suspend fun renameNotebook(currentName: String, requestedName: String) = requestedName
    override suspend fun deleteItem(relativePath: String) = Unit
    override suspend fun importFile(displayName: String, bytes: ByteArray) = items.first()
    override suspend fun resolveShareableFile(relativePath: String) = File(relativePath)
}

private class FakeKernelRepository : PythonKernelRepository {
    private val info = MutableStateFlow(KernelRuntimeInfo(alive = true, pythonVersion = "3.13"))
    override val runtimeInfo: StateFlow<KernelRuntimeInfo> = info
    override suspend fun ensureInitialized() = info.value
    override suspend fun executeCode(code: String) = ExecutionOutcome(true, 1, 1.0, 40.0, emptyList())
    override suspend fun installPackage(packageSpec: String) = ExecutionOutcome(true, 1, 1.0, 40.0, emptyList())
    override suspend fun interruptExecution() = true
    override suspend fun restartKernel() = info.value
    override suspend fun fetchCompletions(code: String, cursorOffset: Int): List<CompletionSuggestion> = emptyList()
    override suspend fun checkDiagnostics(code: String): List<CodeDiagnostic> = emptyList()
    override suspend fun refreshRuntimeInfo() = info.value
}
