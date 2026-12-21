package com.pynb.app.domain.usecase

import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.WorkspaceItem
import com.pynb.app.domain.repository.WorkspaceRepository
import java.io.File
import javax.inject.Inject

class ListWorkspaceItemsUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(): List<WorkspaceItem> = repository.listItems()
}

class LoadNotebookUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(fileName: String): NotebookDocument = repository.loadNotebook(fileName)
}

class SaveNotebookUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(document: NotebookDocument): Long = repository.saveNotebook(document)
}

class CreateNotebookUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(requestedName: String): NotebookDocument =
        repository.createNotebook(requestedName)
}

class RenameNotebookUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(currentName: String, requestedName: String): String =
        repository.renameNotebook(currentName, requestedName)
}

class DeleteWorkspaceItemUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(relativePath: String) = repository.deleteItem(relativePath)
}

class ImportWorkspaceFileUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(displayName: String, bytes: ByteArray): WorkspaceItem =
        repository.importFile(displayName, bytes)
}

class ResolveShareFileUseCase @Inject constructor(
    private val repository: WorkspaceRepository,
) {
    suspend operator fun invoke(relativePath: String): File =
        repository.resolveShareableFile(relativePath)
}
