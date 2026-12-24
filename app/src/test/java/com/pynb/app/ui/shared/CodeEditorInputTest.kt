package com.pynb.app.ui.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.pynb.app.domain.model.CompletionSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeEditorInputTest {

    @Test
    fun singleEnterInsertsNewlineWithoutRunning() {
        val outcome = evaluateDoubleEnter(
            previousText = "print(1)",
            newText = "print(1)\n",
            newCursor = 9,
            enterState = EnterTapState(),
            nowMs = 1_000L,
        )
        assertFalse(outcome.shouldRun)
        assertEquals("print(1)\n", outcome.text)
        assertEquals(9, outcome.cursorOffset)
        assertEquals(1_000L, outcome.nextEnterState.lastEnterAtMs)
        assertEquals(8, outcome.nextEnterState.lastEnterOffset)
    }

    @Test
    fun doubleEnterAtEndWithinWindowRemovesBothNewlinesAndRuns() {
        val first = evaluateDoubleEnter(
            previousText = "print(1)",
            newText = "print(1)\n",
            newCursor = 9,
            enterState = EnterTapState(),
            nowMs = 1_000L,
        )
        val second = evaluateDoubleEnter(
            previousText = first.text,
            newText = "print(1)\n\n",
            newCursor = 10,
            enterState = first.nextEnterState,
            nowMs = 1_300L,
        )
        assertTrue(second.shouldRun)
        assertEquals("print(1)", second.text)
        assertEquals(8, second.cursorOffset)
        assertEquals(0L, second.nextEnterState.lastEnterAtMs)
    }

    @Test
    fun doubleEnterInMiddleOfCodeRemovesBothNewlinesAndRestoresCursor() {
        val first = evaluateDoubleEnter(
            previousText = "x = 1 + 2",
            newText = "x = 1\n + 2",
            newCursor = 6,
            enterState = EnterTapState(),
            nowMs = 2_000L,
        )
        val second = evaluateDoubleEnter(
            previousText = first.text,
            newText = "x = 1\n\n + 2",
            newCursor = 7,
            enterState = first.nextEnterState,
            nowMs = 2_450L, // exact 450ms boundary
        )
        assertTrue(second.shouldRun)
        assertEquals("x = 1 + 2", second.text)
        assertEquals(5, second.cursorOffset)
    }

    @Test
    fun doubleEnterNextToExistingNewlinePreservesOriginalNewline() {
        val first = evaluateDoubleEnter(
            previousText = "a = 1\nb = 2",
            newText = "a = 1\n\nb = 2",
            newCursor = 6,
            enterState = EnterTapState(),
            nowMs = 1_000L,
        )
        val second = evaluateDoubleEnter(
            previousText = first.text,
            newText = "a = 1\n\n\nb = 2",
            newCursor = 7,
            enterState = first.nextEnterState,
            nowMs = 1_200L,
        )
        assertTrue(second.shouldRun)
        assertEquals("a = 1\nb = 2", second.text)
        assertEquals(5, second.cursorOffset)
    }

    @Test
    fun doubleEnterOutside450msWindowDoesNotRunAndKeepsNewlines() {
        val first = evaluateDoubleEnter(
            previousText = "x = 1",
            newText = "x = 1\n",
            newCursor = 6,
            enterState = EnterTapState(),
            nowMs = 1_000L,
        )
        val second = evaluateDoubleEnter(
            previousText = first.text,
            newText = "x = 1\n\n",
            newCursor = 7,
            enterState = first.nextEnterState,
            nowMs = 1_451L,
        )
        assertFalse(second.shouldRun)
        assertEquals("x = 1\n\n", second.text)
        assertEquals(7, second.cursorOffset)
    }

    @Test
    fun typingBetweenTwoEntersResetsWindow() {
        val first = evaluateDoubleEnter("a", "a\n", 2, EnterTapState(), 1_000L)
        val middle = evaluateDoubleEnter("a\n", "a\nb", 3, first.nextEnterState, 1_100L)
        val second = evaluateDoubleEnter("a\nb", "a\nb\n", 4, middle.nextEnterState, 1_200L)
        assertFalse(middle.shouldRun)
        assertFalse(second.shouldRun)
        assertEquals("a\nb\n", second.text)
    }

    @Test
    fun movingCursorToDifferentOffsetPreventsAccidentalRun() {
        val first = evaluateDoubleEnter("abc\ndef", "abc\n\ndef", 4, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter("abc\n\ndef", "abc\n\ndef\n", 9, first.nextEnterState, 1_200L)
        assertFalse(second.shouldRun)
        assertEquals("abc\n\ndef\n", second.text)
    }

    @Test
    fun doubleEnterOnBlankCellRemovesNewlinesWithoutRunning() {
        val first = evaluateDoubleEnter("", "\n", 1, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter("\n", "\n\n", 2, first.nextEnterState, 1_150L)
        assertFalse(second.shouldRun)
        assertEquals("", second.text)
        assertEquals(0, second.cursorOffset)
    }

    @Test
    fun pastingTwoNewlinesAtOnceDoesNotTriggerRun() {
        val outcome = evaluateDoubleEnter("x = 1", "x = 1\n\n", 7, EnterTapState(), 1_000L)
        assertFalse(outcome.shouldRun)
        assertEquals("x = 1\n\n", outcome.text)
    }

    @Test
    fun crlfDoubleEnterRemovesBothNewlinePairs() {
        val first = evaluateDoubleEnter("x", "x\r\n", 3, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter("x\r\n", "x\r\n\r\n", 5, first.nextEnterState, 1_200L)
        assertTrue(second.shouldRun)
        assertEquals("x", second.text)
        assertEquals(1, second.cursorOffset)
    }

    @Test
    fun autoIndentedDoubleEnterStripsNewlinesAndIndentAndRuns() {
        val src = "if x:\n    a = 1"
        val first = evaluateDoubleEnter(src, "$src\n    ", src.length + 5, EnterTapState(), 1_000L)
        assertFalse(first.shouldRun)
        assertEquals("    ", first.nextEnterState.lastEnterIndent)

        val second = evaluateDoubleEnter(
            first.text,
            "${first.text}\n    ",
            first.text.length + 5,
            first.nextEnterState,
            1_300L,
        )
        assertTrue(second.shouldRun)
        assertEquals(src, second.text)
        assertEquals(src.length, second.cursorOffset)
        assertEquals(0L, second.nextEnterState.lastEnterAtMs)
    }

    @Test
    fun autoIndentedDoubleEnterWithTabIndentWorks() {
        val src = "def f():\n\treturn 1"
        val first = evaluateDoubleEnter(src, "$src\n\t", src.length + 2, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter(
            first.text,
            "${first.text}\n\t",
            first.text.length + 2,
            first.nextEnterState,
            1_250L,
        )
        assertTrue(second.shouldRun)
        assertEquals(src, second.text)
        assertEquals(src.length, second.cursorOffset)
    }

    @Test
    fun doubleEnterWithDifferentAutoIndentDoesNotRun() {
        val src = "if x:\n    a = 1"
        val first = evaluateDoubleEnter(src, "$src\n    ", src.length + 5, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter(
            first.text,
            "${first.text}\n",
            first.text.length + 1,
            first.nextEnterState,
            1_200L,
        )
        assertFalse(second.shouldRun)
        assertEquals("$src\n    \n", second.text)
        assertEquals("", second.nextEnterState.lastEnterIndent)
    }

    @Test
    fun doubleEnterWithAutoIndentOutsideWindowDoesNotRun() {
        val src = "if x:\n    a = 1"
        val first = evaluateDoubleEnter(src, "$src\n    ", src.length + 5, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter(
            first.text,
            "${first.text}\n    ",
            first.text.length + 5,
            first.nextEnterState,
            1_451L,
        )
        assertFalse(second.shouldRun)
        assertEquals("$src\n    \n    ", second.text)
    }

    @Test
    fun pastingNewlineWithCodeDoesNotTriggerDoubleEnter() {
        val first = evaluateDoubleEnter("x = 1", "x = 1\n    ", 10, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter(first.text, "${first.text}\n    y", first.text.length + 6, first.nextEnterState, 1_200L)
        assertFalse(second.shouldRun)
        assertEquals("x = 1\n    \n    y", second.text)
        assertEquals(0L, second.nextEnterState.lastEnterAtMs)
    }

    @Test
    fun autoIndentedDoubleEnterWithBogusCursorDoesNotRun() {
        val first = evaluateDoubleEnter("a = 1", "a = 1\n    ", 10, EnterTapState(), 1_000L)
        val second = evaluateDoubleEnter(first.text, "a = 1\n    \n    ", 5, first.nextEnterState, 1_200L)
        assertFalse(second.shouldRun)
        assertEquals("a = 1\n    \n    ", second.text)
    }

    @Test
    fun applyCompletionReplacesCaseInsensitivePrefixAndPreservesRest() {
        val suggestion = CompletionSuggestion(
            name = "print",
            kind = "function",
            insertSuffix = "int",
            insertText = "print",
            replaceStartOffset = 0,
            replaceEndOffset = 2,
        )
        val (text, cursor) = applyCompletion("PR + 1", 2, suggestion)
        assertEquals("print + 1", text)
        assertEquals(5, cursor)
    }

    @Test
    fun applyCompletionPositionsCursorInsideSnippetParens() {
        val suggestion = CompletionSuggestion(
            name = "print()",
            kind = "snippet",
            insertSuffix = "",
            insertText = "print()",
            replaceStartOffset = 0,
            replaceEndOffset = 2,
            cursorBackOffset = 1,
            isSnippet = true,
        )
        val (text, cursor) = applyCompletion("pr", 2, suggestion)
        assertEquals("print()", text)
        assertEquals(6, cursor)
    }

    @Test
    fun applyCompletionFallsBackToSuffixWhenNoRangeProvided() {
        val suggestion = CompletionSuggestion(
            name = "append",
            kind = "method",
            insertSuffix = "pend",
        )
        val (text, cursor) = applyCompletion("items.ap", 8, suggestion)
        assertEquals("items.append", text)
        assertEquals(12, cursor)
    }

    @Test
    fun inlineGhostTextRespectsCursorPositionAndSnippetFlag() {
        val fn = CompletionSuggestion("print", "function", "int", insertText = "print")
        assertEquals("int", inlineGhostText("pr", 2, listOf(fn)))
        assertEquals("int", inlineGhostText("pr + 1", 2, listOf(fn)))
        assertEquals("", inlineGhostText("prx", 2, listOf(fn)))

        val snippet = CompletionSuggestion("print()", "snippet", "int()", insertText = "print()", isSnippet = true)
        assertEquals("", inlineGhostText("pr", 2, listOf(snippet)))
    }

    @Test
    fun ghostTextVisualTransformationMapsOffsetsMonotonically() {
        val transform = GhostTextVisualTransformation(
            cursorOffset = 2,
            ghostText = "int",
            ghostColor = Color.Gray,
        )
        val transformed = transform.filter(AnnotatedString("pr + 1"))
        assertEquals("print + 1", transformed.text.text)

        val map = transformed.offsetMapping
        assertEquals(0, map.originalToTransformed(0))
        assertEquals(2, map.originalToTransformed(2))
        assertEquals(6, map.originalToTransformed(3))
        assertEquals(9, map.originalToTransformed(6))

        assertEquals(0, map.transformedToOriginal(0))
        assertEquals(2, map.transformedToOriginal(2))
        assertEquals(2, map.transformedToOriginal(4))
        assertEquals(2, map.transformedToOriginal(5))
        assertEquals(3, map.transformedToOriginal(6))
        assertEquals(6, map.transformedToOriginal(9))
    }

    @Test
    fun noOpValueChangeAtSameCursorPreservesDoubleEnterWindow() {
        val first = evaluateDoubleEnter("print(1)", "print(1)\n", 9, EnterTapState(), 1_000L)
        val noop = evaluateDoubleEnter("print(1)\n", "print(1)\n", 9, first.nextEnterState, 1_120L)
        val second = evaluateDoubleEnter("print(1)\n", "print(1)\n\n", 10, noop.nextEnterState, 1_250L)
        assertFalse(noop.shouldRun)
        assertTrue(second.shouldRun)
        assertEquals("print(1)", second.text)
        assertEquals(8, second.cursorOffset)
    }

    @Test
    fun noOpValueChangeMovingCursorResetsDoubleEnterWindow() {
        val first = evaluateDoubleEnter("abc\ndef", "abc\n\ndef", 4, EnterTapState(), 1_000L)
        val moved = evaluateDoubleEnter("abc\n\ndef", "abc\n\ndef", 8, first.nextEnterState, 1_100L)
        val second = evaluateDoubleEnter("abc\n\ndef", "abc\n\ndef\n", 9, moved.nextEnterState, 1_200L)
        assertFalse(second.shouldRun)
        assertEquals("abc\n\ndef\n", second.text)
    }

    @Test
    fun ghostTextVisualTransformationHandlesEndOfTextAndStartOfText() {
        val endTransform = GhostTextVisualTransformation(2, "int", Color.Gray)
        val endRes = endTransform.filter(AnnotatedString("pr"))
        assertEquals("print", endRes.text.text)
        assertEquals(2, endRes.offsetMapping.originalToTransformed(2))
        assertEquals(2, endRes.offsetMapping.transformedToOriginal(5))

        val startTransform = GhostTextVisualTransformation(0, "as ", Color.Gray)
        val startRes = startTransform.filter(AnnotatedString("np"))
        assertEquals("as np", startRes.text.text)
        assertEquals(0, startRes.offsetMapping.originalToTransformed(0))
        assertEquals(4, startRes.offsetMapping.originalToTransformed(1))
        assertEquals(0, startRes.offsetMapping.transformedToOriginal(2))
        assertEquals(1, startRes.offsetMapping.transformedToOriginal(4))
    }
}
