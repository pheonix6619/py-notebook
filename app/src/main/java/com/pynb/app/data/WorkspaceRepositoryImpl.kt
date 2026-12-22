package com.pynb.app.data

import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.WorkspaceCategory
import com.pynb.app.domain.model.WorkspaceItem
import com.pynb.app.domain.repository.WorkspaceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkspaceRepositoryImpl @Inject constructor(
    private val pythonBridge: ChaquopyPythonBridge,
) : WorkspaceRepository {

    private val rootDir: File
        get() = pythonBridge.notebooksDir

    override suspend fun listItems(): List<WorkspaceItem> = withContext(Dispatchers.IO) {
        ensureWorkspaceDirectories()
        val items = mutableListOf<WorkspaceItem>()
        collectDir(rootDir, WorkspaceCategory.NOTEBOOKS, prefix = "", filterExt = ".ipynb", out = items)
        collectDir(File(rootDir, "data"), WorkspaceCategory.DATA, prefix = "data/", filterExt = null, out = items)
        collectDir(File(rootDir, "outputs"), WorkspaceCategory.OUTPUTS, prefix = "outputs/", filterExt = null, out = items)
        items.sortedWith(
            compareByDescending<WorkspaceItem> { it.isPinned }
                .thenByDescending { it.modifiedEpochMs },
        )
    }

    override suspend fun loadNotebook(fileName: String): NotebookDocument = withContext(Dispatchers.IO) {
        ensureWorkspaceDirectories()
        val target = resolveSafeFile(normalizeIpynbName(fileName))
        if (!target.exists()) {
            throw IllegalArgumentException("Notebook not found: $fileName")
        }
        IpynbCodec.decode(target.name, target.readText(Charsets.UTF_8), target.lastModified())
    }

    override suspend fun saveNotebook(document: NotebookDocument): Long = withContext(Dispatchers.IO) {
        val target = resolveSafeFile(normalizeIpynbName(document.fileName))
        target.parentFile?.mkdirs()
        val encoded = IpynbCodec.encode(document)
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        try {
            tempFile.writeText(encoded, Charsets.UTF_8)
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
            }
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
        target.lastModified()
    }

    override suspend fun createNotebook(requestedName: String): NotebookDocument = withContext(Dispatchers.IO) {
        ensureWorkspaceDirectories()
        val base = normalizeIpynbName(requestedName).removeSuffix(".ipynb")
        var candidate = resolveSafeFile("$base.ipynb")
        var suffix = 1
        while (candidate.exists()) {
            candidate = resolveSafeFile("${base}_$suffix.ipynb")
            suffix++
        }
        val doc = NotebookDocument(
            fileName = candidate.name,
            pythonVersion = "3.13",
            cells = listOf(
                NotebookCell(
                    id = UUID.randomUUID().toString().take(8),
                    type = CellType.CODE,
                    source = "",
                ),
            ),
        )
        saveNotebook(doc)
        doc
    }

    override suspend fun renameNotebook(currentName: String, requestedName: String): String = withContext(Dispatchers.IO) {
        val source = resolveSafeFile(normalizeIpynbName(currentName))
        val target = resolveSafeFile(normalizeIpynbName(requestedName))
        if (!source.exists()) {
            throw IllegalArgumentException("Source notebook missing")
        }
        if (target.exists() && target != source) {
            throw IllegalStateException("A notebook named ${target.name} already exists")
        }
        if (!source.renameTo(target)) {
            throw IllegalStateException("Could not rename notebook")
        }
        target.name
    }

    override suspend fun deleteItem(relativePath: String) = withContext(Dispatchers.IO) {
        val target = resolveSafeFile(relativePath)
        if (target.exists() && !target.delete()) {
            throw IllegalStateException("Could not delete ${target.name}")
        }
    }

    override suspend fun importFile(displayName: String, bytes: ByteArray): WorkspaceItem = withContext(Dispatchers.IO) {
        ensureWorkspaceDirectories()
        val safeName = displayName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "imported.ipynb" }
        val isNotebook = safeName.endsWith(".ipynb", ignoreCase = true)
        val relative = if (isNotebook) safeName else "data/$safeName"
        var target = resolveSafeFile(relative)
        if (target.exists()) {
            val stem = safeName.substringBeforeLast('.', safeName)
            val ext = safeName.substringAfterLast('.', "")
            var count = 1
            while (target.exists()) {
                val nextName = if (ext.isNotEmpty() && safeName.contains('.')) "${stem}_$count.$ext" else "${stem}_$count"
                target = resolveSafeFile(if (isNotebook) nextName else "data/$nextName")
                count++
            }
        }
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        val category = if (isNotebook) WorkspaceCategory.NOTEBOOKS else WorkspaceCategory.DATA
        WorkspaceItem(
            relativePath = if (isNotebook) target.name else "data/${target.name}",
            displayName = target.name,
            category = category,
            sizeBytes = target.length(),
            modifiedEpochMs = target.lastModified(),
        )
    }

    override suspend fun resolveShareableFile(relativePath: String): File = withContext(Dispatchers.IO) {
        val target = resolveSafeFile(relativePath)
        if (!target.exists()) {
            throw IllegalArgumentException("File not found: $relativePath")
        }
        target
    }

    private fun collectDir(
        dir: File,
        category: WorkspaceCategory,
        prefix: String,
        filterExt: String?,
        out: MutableList<WorkspaceItem>,
    ) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            if (filterExt != null && !file.name.endsWith(filterExt, ignoreCase = true)) continue
            out.add(
                WorkspaceItem(
                    relativePath = "$prefix${file.name}",
                    displayName = file.name,
                    category = category,
                    sizeBytes = file.length(),
                    modifiedEpochMs = file.lastModified(),
                    isPinned = prefix.isEmpty() && file.name == "welcome.ipynb",
                ),
            )
        }
    }

    private fun normalizeIpynbName(raw: String): String {
        val cleaned = raw.trim().replace('/', '_').replace('\\', '_').ifBlank { "Untitled" }
        return if (cleaned.endsWith(".ipynb", ignoreCase = true)) cleaned else "$cleaned.ipynb"
    }

    private fun ensureWorkspaceDirectories() {
        rootDir.mkdirs()
        File(rootDir, "data").mkdirs()
        File(rootDir, "outputs").mkdirs()
    }

    private fun resolveSafeFile(relativePath: String): File {
        val rootCanonical = rootDir.canonicalFile
        val dataCanonical = File(rootCanonical, "data").canonicalFile
        val outputsCanonical = File(rootCanonical, "outputs").canonicalFile
        val target = File(rootCanonical, relativePath).canonicalFile
        val parent = target.parentFile
        val inside = parent == rootCanonical || parent == dataCanonical || parent == outputsCanonical
        if (!inside || target == rootCanonical || target == dataCanonical || target == outputsCanonical) {
            throw SecurityException("Invalid workspace path: $relativePath")
        }
        return target
    }
}
