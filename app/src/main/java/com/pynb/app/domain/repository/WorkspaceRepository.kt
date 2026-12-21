package com.pynb.app.domain.repository

import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.WorkspaceItem
import java.io.File

interface WorkspaceRepository {
    suspend fun listItems(): List<WorkspaceItem>
    suspend fun loadNotebook(fileName: String): NotebookDocument
    suspend fun saveNotebook(document: NotebookDocument): Long
    suspend fun createNotebook(requestedName: String): NotebookDocument
    suspend fun renameNotebook(currentName: String, requestedName: String): String
    suspend fun deleteItem(relativePath: String)
    suspend fun importFile(displayName: String, bytes: ByteArray): WorkspaceItem
    suspend fun resolveShareableFile(relativePath: String): File
}
