package com.pynb.app.ui.notebook.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pynb.app.R
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CodeFontScale
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.ui.shared.CellOutputsView
import com.pynb.app.ui.theme.LocalPyNbCodeColors

@Composable
fun CodeCellCard(
    cell: NotebookCell,
    isActive: Boolean,
    isEditing: Boolean,
    isRunning: Boolean,
    activeCursorOffset: Int,
    fontScale: CodeFontScale,
    wrapLines: Boolean,
    diagnostics: List<CodeDiagnostic>,
    onTapCell: () -> Unit,
    onRunOrStop: () -> Unit,
    onSourceChange: (String, Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleType: () -> Unit,
    onDelete: () -> Unit,
    onImageClick: (CellOutput.ImageOutput) -> Unit,
) {
    val codeColors = LocalPyNbCodeColors.current
    val fontSizeSp = when (fontScale) {
        CodeFontScale.SMALL -> 12.sp
        CodeFontScale.MEDIUM -> 13.5.sp
        CodeFontScale.LARGE -> 15.sp
    }
    val border = when {
        isRunning -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        isEditing -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        isActive -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        else -> null
    }

    Card(
        border = border,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CellHeaderRow(
                cell = cell,
                isRunning = isRunning,
                onRunOrStop = onRunOrStop,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onToggleType = onToggleType,
                onDelete = onDelete,
            )

            Surface(
                color = codeColors.codeSurface,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = MaterialTheme.shapes.small,
                    )
                    .clickable(enabled = !isEditing, onClick = onTapCell),
            ) {
                val lineCount = maxOf(1, cell.source.lines().size)
                val lineNumbersText = remember(lineCount) {
                    (1..lineCount).joinToString("\n")
                }
                val scrollMod = if (wrapLines) Modifier else Modifier.horizontalScroll(rememberScrollState())
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = lineNumbersText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSizeSp,
                        lineHeight = fontSizeSp * 1.45f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .background(codeColors.gutterBackground)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                    Box(modifier = Modifier.weight(1f).then(scrollMod).padding(10.dp)) {
                        if (isEditing) {
                            var tfv by remember(cell.id) {
                                mutableStateOf(TextFieldValue(cell.source, TextRange(cell.source.length)))
                            }
                            LaunchedEffect(cell.source, activeCursorOffset) {
                                if (tfv.text != cell.source) {
                                    val targetPos = activeCursorOffset.coerceIn(0, cell.source.length)
                                    tfv = TextFieldValue(cell.source, TextRange(targetPos))
                                }
                            }
                            BasicTextField(
                                value = tfv,
                                onValueChange = { updated ->
                                    tfv = updated
                                    onSourceChange(updated.text, updated.selection.start)
                                },
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    capitalization = KeyboardCapitalization.None,
                                    keyboardType = KeyboardType.Ascii,
                                ),
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp,
                                    lineHeight = fontSizeSp * 1.45f,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            val highlighted = remember(cell.source, codeColors) {
                                highlightPython(cell.source, codeColors)
                            }
                            Text(
                                text = highlighted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp,
                                lineHeight = fontSizeSp * 1.45f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (diagnostics.isNotEmpty()) {
                val first = diagnostics.first()
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                    Text(
                        text = "Line ${first.line}: ${first.message}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            CellOutputsView(
                outputs = cell.outputs,
                executionCount = cell.executionCount,
                onImageClick = onImageClick,
            )
        }
    }
}

@Composable
private fun CellHeaderRow(
    cell: NotebookCell,
    isRunning: Boolean,
    onRunOrStop: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleType: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val countLabel = if (isRunning) "[*]" else cell.executionCount?.let { "[$it]" } ?: "[ ]"
    val elapsedText = cell.elapsedMs?.let { "${it.toInt()} ms" }.orEmpty()

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (elapsedText.isNotEmpty()) "In $countLabel · $elapsedText" else "In $countLabel",
            style = MaterialTheme.typography.labelMedium,
            color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRunOrStop) {
            Icon(
                imageVector = if (isRunning) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                contentDescription = stringResource(if (isRunning) R.string.notebook_stop else R.string.notebook_run_cell),
                tint = if (isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.notebook_more))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Move up") },
                    leadingIcon = { Icon(Icons.Outlined.ArrowUpward, null) },
                    onClick = { menuExpanded = false; onMoveUp() },
                )
                DropdownMenuItem(
                    text = { Text("Move down") },
                    leadingIcon = { Icon(Icons.Outlined.ArrowDownward, null) },
                    onClick = { menuExpanded = false; onMoveDown() },
                )
                DropdownMenuItem(
                    text = { Text("Convert to Markdown") },
                    onClick = { menuExpanded = false; onToggleType() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.files_delete)) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = { menuExpanded = false; onDelete() },
                )
            }
        }
    }
}
