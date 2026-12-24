package com.pynb.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KernelPayloadParserTest {

    @Test
    fun parseCompletionsReadsRichOfflineMetadata() {
        val raw = """
            [
              {
                "name": "print",
                "type": "function",
                "complete": "int",
                "insert_text": "print",
                "replace_start": 0,
                "replace_end": 2,
                "cursor_back": 0,
                "match_indices": [0, 1],
                "detail": "(*objects, sep=' ', end='\\n')",
                "doc": "Print objects.",
                "is_snippet": false
              },
              {
                "name": "print()",
                "type": "snippet",
                "complete": "",
                "insert_text": "print()",
                "replace_start": 0,
                "replace_end": 2,
                "cursor_back": 1,
                "match_indices": [0, 1],
                "detail": "snippet",
                "is_snippet": true
              }
            ]
        """.trimIndent()

        val parsed = KernelPayloadParser.parseCompletions(raw)
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals("print", first.name)
        assertEquals("function", first.kind)
        assertEquals("int", first.insertSuffix)
        assertEquals("print", first.insertText)
        assertEquals(0, first.replaceStartOffset)
        assertEquals(2, first.replaceEndOffset)
        assertEquals(0, first.cursorBackOffset)
        assertEquals(listOf(0, 1), first.matchIndices)
        assertFalse(first.isSnippet)

        val second = parsed[1]
        assertEquals(1, second.cursorBackOffset)
        assertTrue(second.isSnippet)
    }

    @Test
    fun parseCompletionsSupportsLegacyMinimalPayload() {
        val raw = """[{"name": "sqrt", "type": "function", "complete": "rt"}]"""
        val parsed = KernelPayloadParser.parseCompletions(raw)
        assertEquals(1, parsed.size)
        val item = parsed[0]
        assertEquals("sqrt", item.name)
        assertEquals("rt", item.insertSuffix)
        assertEquals("", item.insertText)
        assertEquals("", item.detail)
        assertTrue(item.matchIndices.isEmpty())
        assertNull(item.replaceStartOffset)
        assertNull(item.replaceEndOffset)
        assertEquals(0, item.cursorBackOffset)
        assertFalse(item.isSnippet)
    }
}
