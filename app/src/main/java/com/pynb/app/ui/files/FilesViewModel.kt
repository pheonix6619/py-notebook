package com.pynb.app.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pynb.app.domain.model.WorkspaceCategory
import com.pynb.app.domain.model.WorkspaceItem
import com.pynb.app.domain.usecase.CreateNotebookUseCase
import com.pynb.app.domain.usecase.DeleteWorkspaceItemUseCase
import com.pynb.app.domain.usecase.EnsureKernelReadyUseCase
import com.pynb.app.domain.usecase.ImportWorkspaceFileUseCase
import com.pynb.app.domain.usecase.ListWorkspaceItemsUseCase
import com.pynb.app.domain.usecase.ObserveKernelRuntimeUseCase
import com.pynb.app.domain.usecase.RenameNotebookUseCase
import com.pynb.app.domain.usecase.ResolveShareFileUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FilesViewModel @Inject constructor(
    private val listWorkspaceItems: ListWorkspaceItemsUseCase,
    private val createNotebook: CreateNotebookUseCase,
    private val renameNotebook: RenameNotebookUseCase,
    private val deleteWorkspaceItem: DeleteWorkspaceItemUseCase,
    private val importWorkspaceFile: ImportWorkspaceFileUseCase,
    private val resolveShareFile: ResolveShareFileUseCase,
    private val ensureKernelReady: EnsureKernelReadyUseCase,
    observeKernelRuntime: ObserveKernelRuntimeUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(FilesUiState())
    val state: StateFlow<FilesUiState> = _state.asStateFlow()

    private val _effects = Channel<FilesUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            observeKernelRuntime().collect { runtime ->
                _state.update { it.copy(runtimeInfo = runtime) }
            }
        }
        bootstrapWorkspace()
    }

    fun onEvent(event: FilesUiEvent) {
        when (event) {
            FilesUiEvent.Refresh -> loadItems()
            is FilesUiEvent.SearchChanged -> _state.update { current ->
                current.copy(
                    searchQuery = event.query,
                    visibleItems = filterItems(current.allItems, event.query, current.selectedFilter),
                )
            }
            is FilesUiEvent.FilterSelected -> _state.update { current ->
                current.copy(
                    selectedFilter = event.filter,
                    visibleItems = filterItems(current.allItems, current.searchQuery, event.filter),
                )
            }
            is FilesUiEvent.OpenItem -> openItem(event.item)
            FilesUiEvent.OpenCreateDialog -> _state.update { it.copy(showCreateDialog = true) }
            FilesUiEvent.DismissCreateDialog -> _state.update { it.copy(showCreateDialog = false) }
            is FilesUiEvent.CreateNotebook -> performCreate(event.name)
            is FilesUiEvent.OpenRenameDialog -> _state.update { it.copy(renameTarget = event.item) }
            FilesUiEvent.DismissRenameDialog -> _state.update { it.copy(renameTarget = null) }
            FilesUiEvent.DismissDatasetDialog -> _state.update { it.copy(datasetTarget = null) }
            is FilesUiEvent.RenameNotebook -> performRename(event.currentName, event.newName)
            is FilesUiEvent.DeleteItem -> performDelete(event.item)
            is FilesUiEvent.ShareItem -> performShare(event.item)
            is FilesUiEvent.ImportBytes -> performImport(event.displayName, event.bytes)
        }
    }

    private fun bootstrapWorkspace() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, isBootingKernel = true, errorMessage = null) }
            try {
                val initialItems = listWorkspaceItems()
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        allItems = initialItems,
                        visibleItems = filterItems(initialItems, current.searchQuery, current.selectedFilter),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to load workspace",
                    )
                }
            }

            try {
                ensureKernelReady()
                val refreshed = listWorkspaceItems()
                _state.update { current ->
                    current.copy(
                        isBootingKernel = false,
                        allItems = refreshed,
                        visibleItems = filterItems(refreshed, current.searchQuery, current.selectedFilter),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(isBootingKernel = false) }
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Python kernel failed to start"))
            }
        }
    }

    private fun loadItems() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val items = listWorkspaceItems()
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        allItems = items,
                        visibleItems = filterItems(items, current.searchQuery, current.selectedFilter),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _state.update { it.copy(isLoading = false, errorMessage = err.message ?: "Could not load files") }
            }
        }
    }

    private fun openItem(item: WorkspaceItem) {
        viewModelScope.launch {
            when (item.category) {
                WorkspaceCategory.NOTEBOOKS -> _effects.send(FilesUiEffect.NavigateToNotebook(item.displayName))
                WorkspaceCategory.DATA -> _state.update { it.copy(datasetTarget = item) }
                WorkspaceCategory.OUTPUTS -> performShare(item)
            }
        }
    }

    private fun performCreate(name: String) {
        viewModelScope.launch {
            _state.update { it.copy(showCreateDialog = false) }
            try {
                val created = createNotebook(name)
                loadItems()
                _effects.send(FilesUiEffect.NavigateToNotebook(created.fileName))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Failed to create notebook"))
            }
        }
    }

    private fun performRename(currentName: String, newName: String) {
        viewModelScope.launch {
            _state.update { it.copy(renameTarget = null) }
            try {
                renameNotebook(currentName, newName)
                loadItems()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Rename failed"))
            }
        }
    }

    private fun performDelete(item: WorkspaceItem) {
        viewModelScope.launch {
            try {
                deleteWorkspaceItem(item.relativePath)
                loadItems()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Delete failed"))
            }
        }
    }

    private fun performShare(item: WorkspaceItem) {
        viewModelScope.launch {
            try {
                val file = resolveShareFile(item.relativePath)
                val mime = when {
                    item.displayName.endsWith(".png", ignoreCase = true) -> "image/png"
                    item.displayName.endsWith(".csv", ignoreCase = true) -> "text/csv"
                    item.displayName.endsWith(".ipynb", ignoreCase = true) -> "application/x-ipynb+json"
                    else -> "*/*"
                }
                _effects.send(FilesUiEffect.ShareLocalFile(file.absolutePath, mime))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Unable to share file"))
            }
        }
    }

    private fun performImport(displayName: String, bytes: ByteArray) {
        viewModelScope.launch {
            try {
                val imported = importWorkspaceFile(displayName, bytes)
                loadItems()
                if (imported.category == WorkspaceCategory.NOTEBOOKS) {
                    _effects.send(FilesUiEffect.ShowMessage("Imported ${imported.displayName}"))
                    _effects.send(FilesUiEffect.NavigateToNotebook(imported.displayName))
                } else {
                    _effects.send(FilesUiEffect.ShowMessage("Added dataset to ${imported.relativePath}"))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                _effects.send(FilesUiEffect.ShowMessage(err.message ?: "Import failed"))
            }
        }
    }

    private fun filterItems(
        items: List<WorkspaceItem>,
        query: String,
        filter: WorkspaceFilter,
    ): List<WorkspaceItem> {
        val trimmed = query.trim().lowercase()
        return items.filter { item ->
            val matchesFilter = when (filter) {
                WorkspaceFilter.ALL -> true
                WorkspaceFilter.NOTEBOOKS -> item.category == WorkspaceCategory.NOTEBOOKS
                WorkspaceFilter.DATA -> item.category == WorkspaceCategory.DATA
                WorkspaceFilter.OUTPUTS -> item.category == WorkspaceCategory.OUTPUTS
            }
            val matchesQuery = trimmed.isEmpty() || item.relativePath.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }
    }
}
