package com.pynb.app.ui.notebook.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.pynb.app.ui.theme.PyNbCodeColors

private val PYTHON_KEYWORDS = setOf(
    "False", "None", "True", "and", "as", "assert", "async", "await", "break",
    "class", "continue", "def", "del", "elif", "else", "except", "finally",
    "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
    "not", "or", "pass", "raise", "return", "try", "while", "with", "yield",
)

private val PYTHON_BUILTINS = setOf(
    "print", "len", "range", "enumerate", "zip", "map", "filter", "list",
    "dict", "set", "tuple", "str", "int", "float", "bool", "sum", "min",
    "max", "abs", "round", "sorted", "type", "isinstance", "open",
)

private val TOKEN_REGEX = Regex(
    """#[^\n]*|"{3}[\s\S]*?"{3}|'{3}[\s\S]*?'{3}|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\b\d+(?:\.\d+)?\b|\b[A-Za-z_][A-Za-z0-9_]*\b""",
)

fun highlightPython(source: String, colors: PyNbCodeColors): AnnotatedString = buildAnnotatedString {
    append(source)
    for (match in TOKEN_REGEX.findAll(source)) {
        val token = match.value
        val start = match.range.first
        val end = match.range.last + 1
        val style = when {
            token.startsWith("#") -> SpanStyle(color = colors.comment)
            token.startsWith("\"") || token.startsWith("'") -> SpanStyle(color = colors.stringLiteral)
            token.first().isDigit() -> SpanStyle(color = colors.numberLiteral)
            token in PYTHON_KEYWORDS -> SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium)
            token in PYTHON_BUILTINS -> SpanStyle(color = colors.builtin)
            else -> null
        }
        if (style != null) {
            addStyle(style, start, end)
        }
    }
}
