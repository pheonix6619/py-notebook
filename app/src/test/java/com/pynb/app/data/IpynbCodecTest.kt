package com.pynb.app.data

import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.TableOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IpynbCodecTest {

    @Test
    fun roundTripPreservesCodeMarkdownAndTableOutputs() {
        val original = NotebookDocument(
            fileName = "demo.ipynb",
            pythonVersion = "3.13",
            cells = listOf(
                NotebookCell(id = "md01", type = CellType.MARKDOWN, source = "# Heading"),
                NotebookCell(
                    id = "py01",
                    type = CellType.CODE,
                    source = "import pandas as pd\ndf",
                    executionCount = 1,
                    outputs = listOf(
                        CellOutput.Stream(isStderr = false, text = "ok\n"),
                        CellOutput.ExecuteResult(
                            executionCount = 1,
                            plainText = "   a\n0  1",
                            table = TableOutput(listOf("#", "a"), listOf(listOf("0", "1")), 1, 1),
                        ),
                    ),
                ),
            ),
        )

        val encoded = IpynbCodec.encode(original)
        val decoded = IpynbCodec.decode("demo.ipynb", encoded, modifiedMs = 1234L)

        assertEquals(2, decoded.cells.size)
        assertEquals(CellType.MARKDOWN, decoded.cells[0].type)
        assertEquals("# Heading", decoded.cells[0].source)
        assertEquals(CellType.CODE, decoded.cells[1].type)
        assertEquals("import pandas as pd\ndf", decoded.cells[1].source)
        assertEquals(1, decoded.cells[1].executionCount)
        assertTrue(decoded.cells[1].outputs.first() is CellOutput.Stream)
    }
}
