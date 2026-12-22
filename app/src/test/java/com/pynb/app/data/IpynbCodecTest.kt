package com.pynb.app.data

import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.TableOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
        val result = decoded.cells[1].outputs[1] as CellOutput.ExecuteResult
        assertEquals("   a\n0  1", result.plainText)
        assertNotNull(result.table)
        assertEquals(listOf("#", "a"), result.table?.headers)
        assertEquals(listOf(listOf("0", "1")), result.table?.rows)
        assertEquals(1, result.table?.totalRows)
    }

    @Test
    fun roundTripPreservesImageAndErrorOutputs() {
        val original = NotebookDocument(
            fileName = "plots.ipynb",
            pythonVersion = "3.13",
            cells = listOf(
                NotebookCell(
                    id = "img1",
                    type = CellType.CODE,
                    source = "plt.plot([1, 2])",
                    executionCount = 3,
                    outputs = listOf(
                        CellOutput.ImageOutput(base64Png = "AAAA", savedRelativePath = "outputs/plot_001.png"),
                        CellOutput.ErrorOutput("ValueError", "bad", listOf("Traceback...\n", "ValueError: bad\n")),
                    ),
                ),
            ),
        )

        val decoded = IpynbCodec.decode("plots.ipynb", IpynbCodec.encode(original), modifiedMs = 55L)
        val outs = decoded.cells.first().outputs
        assertEquals(2, outs.size)
        val img = outs[0] as CellOutput.ImageOutput
        assertEquals("AAAA", img.base64Png)
        assertEquals("outputs/plot_001.png", img.savedRelativePath)
        val err = outs[1] as CellOutput.ErrorOutput
        assertEquals("ValueError", err.errorName)
        assertEquals("bad", err.errorValue)
    }

    @Test
    fun decodeHtmlTableUnescapesEntitiesAndKeepsTotalRowCount() {
        val html = "<table><tr><th>Expr</th></tr>" + (1..65).joinToString("") { "<tr><td>a &lt; $it &amp; b</td></tr>" } + "</table>"
        val json = """
            {"nbformat":4,"nbformat_minor":5,"metadata":{},"cells":[
              {"id":"c1","cell_type":"code","execution_count":1,"source":["df"],"outputs":[
                {"output_type":"execute_result","execution_count":1,"data":{"text/html":"$html","text/plain":"df"}}
              ]}
            ]}
        """.trimIndent()

        val decoded = IpynbCodec.decode("t.ipynb", json, 10L)
        val res = decoded.cells.first().outputs.first() as CellOutput.ExecuteResult
        val tbl = res.table!!
        assertEquals(65, tbl.totalRows)
        assertEquals(60, tbl.rows.size)
        assertEquals("a < 1 & b", tbl.rows.first().first())
    }
}
