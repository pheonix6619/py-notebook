package com.pynb.app.ui.notebook.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pynb.app.R
import com.pynb.app.domain.model.NotebookCell

@Composable
fun MarkdownCellCard(
    cell: NotebookCell,
    isEditing: Boolean,
    onTapEdit: () -> Unit,
    onDoneEdit: () -> Unit,
    onSourceChange: (String) -> Unit,
    onToggleToCode: () -> Unit,
    onDelete: () -> Unit,
) {
    val border = if (isEditing) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    Card(
        border = border,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "MD",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onToggleToCode) {
                    Icon(Icons.Outlined.Code, contentDescription = null)
                }
                IconButton(onClick = if (isEditing) onDoneEdit else onTapEdit) {
                    Icon(
                        imageVector = if (isEditing) Icons.Outlined.Check else Icons.Outlined.Edit,
                        contentDescription = stringResource(if (isEditing) R.string.notebook_done else R.string.notebook_tap_to_edit),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.files_delete))
                }
            }

            if (isEditing) {
                OutlinedTextField(
                    value = cell.source,
                    onValueChange = onSourceChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.notebook_tap_to_edit)) },
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDoneEdit) {
                        Text(stringResource(R.string.notebook_done))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onTapEdit),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (cell.source.isBlank()) {
                        Text(
                            text = stringResource(R.string.notebook_tap_to_edit),
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        MarkdownBody(cell.source)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownBody(raw: String) {
    val lines = raw.lines()
    var inMathBlock = false
    val mathBuffer = StringBuilder()

    lines.forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("$$")) {
            if (!inMathBlock) {
                inMathBlock = true
                mathBuffer.clear()
                val inlineRemainder = trimmed.removePrefix("$$").removeSuffix("$$").trim()
                if (trimmed.endsWith("$$") && trimmed.length > 4) {
                    MathBlockSurface(inlineRemainder)
                    inMathBlock = false
                } else if (inlineRemainder.isNotEmpty()) {
                    mathBuffer.append(inlineRemainder)
                }
            } else {
                val endPart = trimmed.removeSuffix("$$").trim()
                if (endPart.isNotEmpty()) mathBuffer.append(" ").append(endPart)
                MathBlockSurface(mathBuffer.toString().trim())
                inMathBlock = false
            }
            return@forEach
        }
        if (inMathBlock) {
            mathBuffer.append(trimmed).append(" ")
            return@forEach
        }
        when {
            trimmed.startsWith("### ") -> Text(
                trimmed.removePrefix("### "),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            trimmed.startsWith("## ") -> Text(
                trimmed.removePrefix("## "),
                style = MaterialTheme.typography.titleLarge,
            )
            trimmed.startsWith("# ") -> Text(
                trimmed.removePrefix("# "),
                style = MaterialTheme.typography.headlineMedium,
            )
            trimmed.startsWith("> ") -> Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    trimmed.removePrefix("> "),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.padding(10.dp),
                )
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text(
                "• ${trimmed.drop(2)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            trimmed.isNotEmpty() -> Text(trimmed, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MathBlockSurface(formula: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = formula,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}
