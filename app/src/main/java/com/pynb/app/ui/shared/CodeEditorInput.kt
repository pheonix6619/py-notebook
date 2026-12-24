package com.pynb.app.ui.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.ui.notebook.components.highlightPython
import com.pynb.app.ui.theme.PyNbCodeColors

const val DOUBLE_ENTER_WINDOW_MS = 450L

data class EnterTapState(
    val lastEnterAtMs: Long = 0L,
    val lastEnterOffset: Int = -1,
    val lastEnterLength: Int = 0,
    val lastEnterIndent: String = "",
)

data class EditorEditOutcome(
    val text: String,
    val cursorOffset: Int,
    val nextEnterState: EnterTapState,
    val shouldRun: Boolean = false,
)

private fun extractNewlineIndent(inserted: String): String? {
    val afterNewline = when {
        inserted.startsWith("\r\n") -> inserted.substring(2)
        inserted.startsWith("\n") -> inserted.substring(1)
        else -> return null
    }
    return if (afterNewline.all { it == ' ' || it == '\t' }) afterNewline else null
}

fun evaluateDoubleEnter(
    previousText: String,
    newText: String,
    newCursor: Int,
    enterState: EnterTapState,
    nowMs: Long,
    windowMs: Long = DOUBLE_ENTER_WINDOW_MS,
): EditorEditOutcome {
    if (previousText == newText) {
        val safeCursor = newCursor.coerceIn(0, newText.length)
        val withinWindow = enterState.lastEnterAtMs > 0L && (nowMs - enterState.lastEnterAtMs) in 0L..windowMs
        val sameSpot = enterState.lastEnterOffset >= 0 &&
            (safeCursor == enterState.lastEnterOffset + enterState.lastEnterLength || safeCursor == enterState.lastEnterOffset)
        return EditorEditOutcome(
            text = newText,
            cursorOffset = safeCursor,
            nextEnterState = if (withinWindow && sameSpot) enterState else EnterTapState(),
            shouldRun = false,
        )
    }

    val minLen = minOf(previousText.length, newText.length)
    var prefix = 0
    while (prefix < minLen && previousText[prefix] == newText[prefix]) {
        prefix++
    }
    var suffix = 0
    val maxSuffix = minLen - prefix
    while (suffix < maxSuffix &&
        previousText[previousText.length - 1 - suffix] == newText[newText.length - 1 - suffix]
    ) {
        suffix++
    }

    val removedLen = previousText.length - prefix - suffix
    val insertedLen = newText.length - prefix - suffix
    val inserted = if (insertedLen > 0) newText.substring(prefix, prefix + insertedLen) else ""
    val indent = if (removedLen == 0) extractNewlineIndent(inserted) else null

    if (indent == null) {
        return EditorEditOutcome(newText, newCursor.coerceIn(0, newText.length), EnterTapState(), shouldRun = false)
    }

    val safeCursor = newCursor.coerceIn(0, newText.length)
    val insertPos = (safeCursor - insertedLen).coerceIn(0, newText.length - insertedLen)
    val withinWindow = enterState.lastEnterAtMs > 0L && (nowMs - enterState.lastEnterAtMs) in 0L..windowMs
    val adjacentToPrevious = enterState.lastEnterOffset >= 0 &&
        (insertPos == enterState.lastEnterOffset + enterState.lastEnterLength || insertPos == enterState.lastEnterOffset)
    val sameIndent = indent == enterState.lastEnterIndent

    if (withinWindow && adjacentToPrevious && sameIndent) {
        val removeStart = enterState.lastEnterOffset
        val removeEnd = removeStart + enterState.lastEnterLength + insertedLen
        val firstSliceStart = if (insertPos == enterState.lastEnterOffset) removeStart + insertedLen else removeStart
        val firstSlice = if (firstSliceStart >= 0 && firstSliceStart + enterState.lastEnterLength <= newText.length) {
            newText.substring(firstSliceStart, firstSliceStart + enterState.lastEnterLength)
        } else {
            null
        }
        val secondSlice = if (insertPos >= 0 && insertPos + insertedLen <= newText.length) {
            newText.substring(insertPos, insertPos + insertedLen)
        } else {
            null
        }
        if (removeStart >= 0 && removeEnd <= newText.length &&
            firstSlice != null &&
            secondSlice != null &&
            extractNewlineIndent(firstSlice) == enterState.lastEnterIndent &&
            extractNewlineIndent(secondSlice) == indent
        ) {
            val reverted = newText.removeRange(removeStart, removeEnd)
            val runAllowed = reverted.isNotBlank()
            return EditorEditOutcome(
                text = reverted,
                cursorOffset = removeStart.coerceIn(0, reverted.length),
                nextEnterState = EnterTapState(),
                shouldRun = runAllowed,
            )
        }
    }

    return EditorEditOutcome(
        text = newText,
        cursorOffset = safeCursor,
        nextEnterState = EnterTapState(
            lastEnterAtMs = nowMs,
            lastEnterOffset = insertPos,
            lastEnterLength = insertedLen,
            lastEnterIndent = indent,
        ),
        shouldRun = false,
    )
}

fun applyCompletion(
    source: String,
    cursorOffset: Int,
    suggestion: CompletionSuggestion,
): Pair<String, Int> {
    val start = suggestion.replaceStartOffset
    val end = suggestion.replaceEndOffset
    if (start != null && end != null) {
        val safeStart = start.coerceIn(0, source.length)
        val safeEnd = end.coerceIn(safeStart, source.length)
        val replacement = suggestion.insertText.ifEmpty { suggestion.name }
        val updated = source.substring(0, safeStart) + replacement + source.substring(safeEnd)
        val nextCursor = (safeStart + replacement.length - suggestion.cursorBackOffset).coerceIn(0, updated.length)
        return updated to nextCursor
    }
    val safeCursor = cursorOffset.coerceIn(0, source.length)
    val suffix = suggestion.insertSuffix
    val updated = source.substring(0, safeCursor) + suffix + source.substring(safeCursor)
    val nextCursor = (safeCursor + suffix.length - suggestion.cursorBackOffset).coerceIn(0, updated.length)
    return updated to nextCursor
}

fun inlineGhostText(
    source: String,
    cursorOffset: Int,
    suggestions: List<CompletionSuggestion>,
): String {
    val top = suggestions.firstOrNull() ?: return ""
    if (top.insertSuffix.isEmpty() || top.isSnippet) return ""
    if (cursorOffset !in 0..source.length) return ""
    val nextChar = source.getOrNull(cursorOffset)
    val safePosition = nextChar == null || nextChar == '\n' || nextChar == ' ' || nextChar == '\t' || nextChar in ")]},:;"
    return if (safePosition) top.insertSuffix else ""
}

class GhostTextVisualTransformation(
    private val cursorOffset: Int,
    private val ghostText: String,
    private val ghostColor: Color,
    private val codeColors: PyNbCodeColors? = null,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val base = if (codeColors != null) {
            highlightPython(text.text, codeColors)
        } else {
            text
        }
        if (ghostText.isEmpty() || text.isEmpty()) {
            return TransformedText(base, OffsetMapping.Identity)
        }
        val safeCursor = cursorOffset.coerceIn(0, base.length)
        val transformed = buildAnnotatedString {
            append(base.subSequence(0, safeCursor))
            withStyle(SpanStyle(color = ghostColor)) {
                append(ghostText)
            }
            if (safeCursor < base.length) {
                append(base.subSequence(safeCursor, base.length))
            }
        }
        val ghostLen = ghostText.length
        val origLen = base.length
        val transLen = transformed.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val mapped = if (offset <= safeCursor) offset else offset + ghostLen
                return mapped.coerceIn(0, transLen)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val mapped = when {
                    offset <= safeCursor -> offset
                    offset <= safeCursor + ghostLen -> safeCursor
                    else -> offset - ghostLen
                }
                return mapped.coerceIn(0, origLen)
            }
        }
        return TransformedText(transformed, mapping)
    }
}
