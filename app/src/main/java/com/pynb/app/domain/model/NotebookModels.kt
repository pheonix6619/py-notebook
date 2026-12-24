package com.pynb.app.domain.model

enum class CellType {
    CODE,
    MARKDOWN,
}

data class TableOutput(
    val headers: List<String>,
    val rows: List<List<String>>,
    val totalRows: Int,
    val totalCols: Int,
)

sealed interface CellOutput {
    data class Stream(
        val isStderr: Boolean,
        val text: String,
    ) : CellOutput

    data class ExecuteResult(
        val executionCount: Int?,
        val plainText: String,
        val table: TableOutput? = null,
    ) : CellOutput

    data class ImageOutput(
        val base64Png: String,
        val savedRelativePath: String? = null,
    ) : CellOutput

    data class ErrorOutput(
        val errorName: String,
        val errorValue: String,
        val tracebackLines: List<String>,
    ) : CellOutput
}

data class NotebookCell(
    val id: String,
    val type: CellType,
    val source: String,
    val executionCount: Int? = null,
    val elapsedMs: Double? = null,
    val outputs: List<CellOutput> = emptyList(),
)

data class NotebookDocument(
    val fileName: String,
    val pythonVersion: String,
    val cells: List<NotebookCell>,
    val lastSavedEpochMs: Long = System.currentTimeMillis(),
)

enum class WorkspaceCategory {
    NOTEBOOKS,
    DATA,
    OUTPUTS,
}

data class WorkspaceItem(
    val relativePath: String,
    val displayName: String,
    val category: WorkspaceCategory,
    val sizeBytes: Long,
    val modifiedEpochMs: Long,
    val isPinned: Boolean = false,
)

data class KernelRuntimeInfo(
    val alive: Boolean = false,
    val busy: Boolean = false,
    val execCount: Int = 0,
    val pythonVersion: String = "3.13",
    val rssMb: Double = 0.0,
    val packages: Map<String, String> = emptyMap(),
)

data class ExecutionOutcome(
    val succeeded: Boolean,
    val executionCount: Int,
    val elapsedMs: Double,
    val rssMb: Double,
    val outputs: List<CellOutput>,
)

data class CompletionSuggestion(
    val name: String,
    val kind: String,
    val insertSuffix: String,
    val insertText: String = "",
    val detail: String = "",
    val doc: String = "",
    val matchIndices: List<Int> = emptyList(),
    val replaceStartOffset: Int? = null,
    val replaceEndOffset: Int? = null,
    val cursorBackOffset: Int = 0,
    val isSnippet: Boolean = false,
)

data class CodeDiagnostic(
    val line: Int,
    val column: Int,
    val message: String,
)

data class ConsoleEntry(
    val id: String,
    val code: String,
    val outcome: ExecutionOutcome,
)
