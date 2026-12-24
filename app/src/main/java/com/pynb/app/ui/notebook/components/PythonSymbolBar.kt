package com.pynb.app.ui.notebook.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pynb.app.R

private data class SymbolKey(
    val label: String,
    val insertText: String,
    val cursorBackOffset: Int = 0,
)

private val PYTHON_SYMBOLS = listOf(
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
    hasCompletions: Boolean,
    onRunOrStop: () -> Unit,
    onAcceptTopCompletion: () -> Unit,
    onInsertSymbol: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "run_btn") {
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
            item(key = "tab_key") {
                FilledTonalButton(
                    onClick = {
                        if (hasCompletions) onAcceptTopCompletion()
                        else onInsertSymbol("    ", 0)
                    },
                    colors = if (hasCompletions) {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (hasCompletions) stringResource(R.string.completion_tab_accept) else "Tab",
                        fontFamily = FontFamily.Monospace,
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
