package com.pynb.app.ui.notebook.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pynb.app.R
import com.pynb.app.domain.model.CompletionSuggestion

private data class SymbolKey(
    val label: String,
    val insertText: String,
    val cursorBackOffset: Int = 0,
)

private val PYTHON_SYMBOLS = listOf(
    SymbolKey("Tab", "    "),
    SymbolKey("()", "()", cursorBackOffset = 1),
    SymbolKey("[]", "[]", cursorBackOffset = 1),
    SymbolKey("{}", "{}", cursorBackOffset = 1),
    SymbolKey("\"\"", "\"\"", cursorBackOffset = 1),
    SymbolKey(":", ":"),
    SymbolKey("=", " = "),
    SymbolKey(".", "."),
    SymbolKey("_", "_"),
    SymbolKey("df.", "df."),
    SymbolKey("np.", "np."),
    SymbolKey("plt.", "plt."),
    SymbolKey("print()", "print()", cursorBackOffset = 1),
    SymbolKey("#", "# "),
)

@Composable
fun PythonSymbolBar(
    isRunning: Boolean,
    completions: List<CompletionSuggestion>,
    showSymbolKeys: Boolean,
    onRunOrStop: () -> Unit,
    onInsertSymbol: (String, Int) -> Unit,
    onApplyCompletion: (CompletionSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            if (completions.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(completions, key = { it.name }) { item ->
                        SuggestionChip(
                            onClick = { onApplyCompletion(item) },
                            label = { Text(item.name, fontFamily = FontFamily.Monospace) },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (showSymbolKeys) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item {
                        Button(
                            onClick = onRunOrStop,
                            colors = if (isRunning) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(if (isRunning) R.string.notebook_stop else R.string.notebook_run_cell),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    items(PYTHON_SYMBOLS, key = { it.label }) { sym ->
                        FilledTonalButton(
                            onClick = { onInsertSymbol(sym.insertText, sym.cursorBackOffset) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(sym.label, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}
