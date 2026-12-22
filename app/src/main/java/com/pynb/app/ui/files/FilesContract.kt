package com.pynb.app.ui.files

import com.pynb.app.domain.model.KernelRuntimeInfo
import com.pynb.app.domain.model.WorkspaceItem

enum class WorkspaceFilter {
    ALL,
    NOTEBOOKS,
    DATA,
    OUTPUTS,
}

data class FilesUiState(
    val isLoading: Boolean = true,
    val isBootingKernel: Boolean = true,
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val selectedFilter: WorkspaceFilter = WorkspaceFilter.ALL,
    val allItems: List<WorkspaceItem> = emptyList(),
    val visibleItems: List<WorkspaceItem> = emptyList(),
    val runtimeInfo: KernelRuntimeInfo = KernelRuntimeInfo(),
    val showCreateDialog: Boolean = false,
    val renameTarget: WorkspaceItem? = null,
    val datasetTarget: WorkspaceItem? = null,
)

sealed interface FilesUiEvent {
    data object Refresh : FilesUiEvent
    data class SearchChanged(val query: String) : FilesUiEvent
    data class FilterSelected(val filter: WorkspaceFilter) : FilesUiEvent
    data class OpenItem(val item: WorkspaceItem) : FilesUiEvent
    data object OpenCreateDialog : FilesUiEvent
    data object DismissCreateDialog : FilesUiEvent
    data class CreateNotebook(val name: String) : FilesUiEvent
    data class OpenRenameDialog(val item: WorkspaceItem) : FilesUiEvent
    data object DismissRenameDialog : FilesUiEvent
    data object DismissDatasetDialog : FilesUiEvent
    data class RenameNotebook(val currentName: String, val newName: String) : FilesUiEvent
    data class DeleteItem(val item: WorkspaceItem) : FilesUiEvent
    data class ShareItem(val item: WorkspaceItem) : FilesUiEvent
    data class ImportBytes(val displayName: String, val bytes: ByteArray) : FilesUiEvent {
        override fun equals(other: Any?): Boolean =
            other is ImportBytes && displayName == other.displayName && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = displayName.hashCode() * 31 + bytes.contentHashCode()
    }
}

sealed interface FilesUiEffect {
    data class NavigateToNotebook(val fileName: String) : FilesUiEffect
    data class ShareLocalFile(val absolutePath: String, val mimeType: String) : FilesUiEffect
    data class ShowMessage(val message: String) : FilesUiEffect
}
