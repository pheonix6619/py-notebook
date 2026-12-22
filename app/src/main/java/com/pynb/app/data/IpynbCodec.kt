package com.pynb.app.data

import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CellType
import com.pynb.app.domain.model.NotebookCell
import com.pynb.app.domain.model.NotebookDocument
import com.pynb.app.domain.model.TableOutput
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object IpynbCodec {
    fun decode(fileName: String, rawJson: String, modifiedMs: Long): NotebookDocument {
        val root = JSONObject(rawJson)
        val metadata = root.optJSONObject("metadata")
        val langInfo = metadata?.optJSONObject("language_info")
        val pythonVer = langInfo?.optString("version", "3.13").orEmpty().ifBlank { "3.13" }
        val cellsArray = root.optJSONArray("cells") ?: JSONArray()
        val cells = buildList {
            for (index in 0 until cellsArray.length()) {
                val cellObj = cellsArray.optJSONObject(index) ?: continue
                add(decodeCell(cellObj))
            }
        }
        return NotebookDocument(
            fileName = fileName,
            pythonVersion = pythonVer,
            cells = cells,
            lastSavedEpochMs = modifiedMs,
        )
    }

    fun encode(document: NotebookDocument): String {
        val cellsArray = JSONArray()
        for (cell in document.cells) {
            cellsArray.put(encodeCell(cell))
        }
        val languageInfo = JSONObject()
            .put("name", "python")
            .put("version", document.pythonVersion)
        val kernelSpec = JSONObject()
            .put("display_name", "Python ${document.pythonVersion}")
            .put("language", "python")
            .put("name", "python3")
        val metadata = JSONObject()
            .put("kernelspec", kernelSpec)
            .put("language_info", languageInfo)
        return JSONObject()
            .put("nbformat", 4)
            .put("nbformat_minor", 5)
            .put("metadata", metadata)
            .put("cells", cellsArray)
            .toString(1)
    }

    private fun decodeCell(cellObj: JSONObject): NotebookCell {
        val rawType = cellObj.optString("cell_type", "code")
        val cellType = if (rawType == "markdown") CellType.MARKDOWN else CellType.CODE
        val cellId = cellObj.optString("id").ifBlank { UUID.randomUUID().toString().take(8) }
        val source = readTextOrLines(cellObj.opt("source"))
        val execCount = if (cellObj.isNull("execution_count")) null else cellObj.optInt("execution_count")
        val outputsArray = cellObj.optJSONArray("outputs") ?: JSONArray()
        val outputs = if (cellType == CellType.CODE) {
            decodeOutputs(outputsArray)
        } else {
            emptyList()
        }
        return NotebookCell(
            id = cellId,
            type = cellType,
            source = source,
            executionCount = execCount,
            outputs = outputs,
        )
    }

    private fun decodeOutputs(outputsArray: JSONArray): List<CellOutput> = buildList {
        for (index in 0 until outputsArray.length()) {
            val outObj = outputsArray.optJSONObject(index) ?: continue
            when (outObj.optString("output_type")) {
                "stream" -> {
                    val isErr = outObj.optString("name", "stdout") == "stderr"
                    add(CellOutput.Stream(isErr, readTextOrLines(outObj.opt("text"))))
                }
                "execute_result" -> {
                    val dataObj = outObj.optJSONObject("data") ?: JSONObject()
                    val plain = readTextOrLines(dataObj.opt("text/plain"))
                    val tableObj = outObj.optJSONObject("table")
                    val table = if (tableObj != null) parseTableJson(tableObj) else parseHtmlTable(readTextOrLines(dataObj.opt("text/html")))
                    val execCount = if (outObj.isNull("execution_count")) null else outObj.optInt("execution_count")
                    if (plain.isNotEmpty() || table != null) {
                        add(CellOutput.ExecuteResult(execCount, plain, table))
                    }
                }
                "display_data" -> {
                    val dataObj = outObj.optJSONObject("data") ?: JSONObject()
                    val b64 = readTextOrLines(dataObj.opt("image/png"))
                    val savedPath = outObj.optJSONObject("metadata")?.optString("saved_path")?.ifBlank { null }
                    if (b64.isNotEmpty()) {
                        add(CellOutput.ImageOutput(b64, savedPath))
                    }
                }
                "error" -> {
                    val tb = readLinesList(outObj.opt("traceback"))
                    add(
                        CellOutput.ErrorOutput(
                            errorName = outObj.optString("ename", "Error"),
                            errorValue = outObj.optString("evalue", ""),
                            tracebackLines = tb,
                        ),
                    )
                }
            }
        }
    }

    private fun encodeCell(cell: NotebookCell): JSONObject {
        val obj = JSONObject()
            .put("id", cell.id)
            .put("cell_type", if (cell.type == CellType.MARKDOWN) "markdown" else "code")
            .put("metadata", JSONObject())
            .put("source", toLinesArray(cell.source))
        if (cell.type == CellType.CODE) {
            obj.put("execution_count", cell.executionCount ?: JSONObject.NULL)
            val outs = JSONArray()
            for (output in cell.outputs) {
                outs.put(encodeOutput(output))
            }
            obj.put("outputs", outs)
        }
        return obj
    }

    private fun encodeOutput(output: CellOutput): JSONObject = when (output) {
        is CellOutput.Stream -> JSONObject()
            .put("output_type", "stream")
            .put("name", if (output.isStderr) "stderr" else "stdout")
            .put("text", toLinesArray(output.text))
        is CellOutput.ExecuteResult -> JSONObject()
            .put("output_type", "execute_result")
            .put("execution_count", output.executionCount ?: JSONObject.NULL)
            .put("data", JSONObject().put("text/plain", toLinesArray(output.plainText)))
            .apply {
                output.table?.let { tbl ->
                    val headers = JSONArray(tbl.headers)
                    val rows = JSONArray()
                    tbl.rows.forEach { rows.put(JSONArray(it)) }
                    put(
                        "table",
                        JSONObject()
                            .put("headers", headers)
                            .put("rows", rows)
                            .put("total_rows", tbl.totalRows)
                            .put("total_cols", tbl.totalCols),
                    )
                }
            }
            .put("metadata", JSONObject())
        is CellOutput.ImageOutput -> JSONObject()
            .put("output_type", "display_data")
            .put("data", JSONObject().put("image/png", output.base64Png).put("text/plain", "<Figure>"))
            .put("metadata", output.savedRelativePath?.let { JSONObject().put("saved_path", it) } ?: JSONObject())
        is CellOutput.ErrorOutput -> JSONObject()
            .put("output_type", "error")
            .put("ename", output.errorName)
            .put("evalue", output.errorValue)
            .put("traceback", JSONArray(output.tracebackLines))
    }

    fun parseTableJson(tableObj: JSONObject): TableOutput {
        val headersArr = tableObj.optJSONArray("headers") ?: JSONArray()
        val rowsArr = tableObj.optJSONArray("rows") ?: JSONArray()
        val headers = (0 until headersArr.length()).map { headersArr.optString(it) }
        val rows = (0 until rowsArr.length()).map { rowIndex ->
            val rowArr = rowsArr.optJSONArray(rowIndex) ?: JSONArray()
            (0 until rowArr.length()).map { colIndex -> rowArr.optString(colIndex) }
        }
        return TableOutput(
            headers = headers,
            rows = rows,
            totalRows = tableObj.optInt("total_rows", rows.size),
            totalCols = tableObj.optInt("total_cols", headers.size),
        )
    }

    private fun parseHtmlTable(html: String): TableOutput? {
        if (!html.contains("<table", ignoreCase = true)) return null
        val rowRegex = Regex("<tr[^>]*>(.*?)</tr>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cellRegex = Regex("<t[hd][^>]*>(.*?)</t[hd]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tagStrip = Regex("<[^>]+>")
        val allRows = rowRegex.findAll(html).map { rowMatch ->
            cellRegex.findAll(rowMatch.groupValues[1]).map { cellMatch ->
                unescapeHtmlEntities(tagStrip.replace(cellMatch.groupValues[1], "").trim())
            }.toList()
        }.filter { it.isNotEmpty() }.toList()
        if (allRows.size < 2) return null
        val headers = allRows.first()
        val totalBodyRows = allRows.size - 1
        val bodyRows = allRows.drop(1).take(60)
        return TableOutput(headers, bodyRows, totalBodyRows, headers.size)
    }

    private fun unescapeHtmlEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")

    fun readTextOrLines(raw: Any?): String = when (raw) {
        is JSONArray -> (0 until raw.length()).joinToString("") { raw.optString(it) }
        is String -> raw
        else -> ""
    }

    fun readLinesList(raw: Any?): List<String> = when (raw) {
        is JSONArray -> (0 until raw.length()).map { raw.optString(it) }
        is String -> raw.lines()
        else -> emptyList()
    }

    private fun toLinesArray(text: String): JSONArray {
        val arr = JSONArray()
        if (text.isEmpty()) return arr
        val parts = text.split("\n")
        for (i in parts.indices) {
            val line = if (i < parts.lastIndex) "${parts[i]}\n" else parts[i]
            if (line.isNotEmpty()) arr.put(line)
        }
        return arr
    }
}
