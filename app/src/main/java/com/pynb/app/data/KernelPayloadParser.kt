package com.pynb.app.data

import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.CodeDiagnostic
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.domain.model.ExecutionOutcome
import com.pynb.app.domain.model.KernelRuntimeInfo
import org.json.JSONArray
import org.json.JSONObject

object KernelPayloadParser {
    fun parseRuntimeInfo(rawJson: String): KernelRuntimeInfo {
        val root = JSONObject(rawJson)
        val pkgObj = root.optJSONObject("packages") ?: JSONObject()
        val pkgs = buildMap {
            for (key in pkgObj.keys()) {
                put(key, pkgObj.optString(key))
            }
        }
        return KernelRuntimeInfo(
            alive = root.optBoolean("alive", true),
            busy = root.optBoolean("busy", false),
            execCount = root.optInt("exec_count", 0),
            pythonVersion = root.optString("python", "3.13"),
            rssMb = root.optDouble("rss_mb", 0.0),
            packages = pkgs,
        )
    }

    fun parseExecutionOutcome(rawJson: String): ExecutionOutcome {
        val root = JSONObject(rawJson)
        val outsArray = root.optJSONArray("outputs") ?: JSONArray()
        val outputs = buildList {
            for (index in 0 until outsArray.length()) {
                val item = outsArray.optJSONObject(index) ?: continue
                when (item.optString("output_type")) {
                    "stream" -> add(
                        CellOutput.Stream(
                            isStderr = item.optString("name") == "stderr",
                            text = item.optString("text"),
                        ),
                    )
                    "execute_result" -> {
                        val dataObj = item.optJSONObject("data") ?: JSONObject()
                        val tableObj = item.optJSONObject("table")
                        add(
                            CellOutput.ExecuteResult(
                                executionCount = if (item.isNull("execution_count")) null else item.optInt("execution_count"),
                                plainText = dataObj.optString("text/plain"),
                                table = tableObj?.let(IpynbCodec::parseTableJson),
                            ),
                        )
                    }
                    "display_data" -> {
                        val dataObj = item.optJSONObject("data") ?: JSONObject()
                        val b64 = dataObj.optString("image/png")
                        val savedPath = item.optJSONObject("metadata")?.optString("saved_path")?.ifBlank { null }
                        if (b64.isNotEmpty()) {
                            add(CellOutput.ImageOutput(b64, savedPath))
                        }
                    }
                    "error" -> add(
                        CellOutput.ErrorOutput(
                            errorName = item.optString("ename", "Error"),
                            errorValue = item.optString("evalue", ""),
                            tracebackLines = IpynbCodec.readLinesList(item.opt("traceback")),
                        ),
                    )
                }
            }
        }
        return ExecutionOutcome(
            succeeded = root.optString("status") == "ok",
            executionCount = root.optInt("execution_count", 0),
            elapsedMs = root.optDouble("elapsed_ms", 0.0),
            rssMb = root.optDouble("rss_mb", 0.0),
            outputs = outputs,
        )
    }

    fun parseCompletions(rawJson: String): List<CompletionSuggestion> {
        val arr = JSONArray(rawJson)
        return buildList {
            for (index in 0 until arr.length()) {
                val obj = arr.optJSONObject(index) ?: continue
                val indicesArr = obj.optJSONArray("match_indices")
                val matchIndices = buildList {
                    if (indicesArr != null) {
                        for (i in 0 until indicesArr.length()) {
                            add(indicesArr.optInt(i))
                        }
                    }
                }
                val replaceStart = if (obj.has("replace_start") && !obj.isNull("replace_start")) {
                    obj.optInt("replace_start")
                } else {
                    null
                }
                val replaceEnd = if (obj.has("replace_end") && !obj.isNull("replace_end")) {
                    obj.optInt("replace_end")
                } else {
                    null
                }
                add(
                    CompletionSuggestion(
                        name = obj.optString("name"),
                        kind = obj.optString("type", "name"),
                        insertSuffix = obj.optString("complete"),
                        insertText = obj.optString("insert_text"),
                        detail = obj.optString("detail"),
                        doc = obj.optString("doc"),
                        matchIndices = matchIndices,
                        replaceStartOffset = replaceStart,
                        replaceEndOffset = replaceEnd,
                        cursorBackOffset = obj.optInt("cursor_back", 0),
                        isSnippet = obj.optBoolean("is_snippet", false),
                    ),
                )
            }
        }
    }

    fun parseDiagnostics(rawJson: String): List<CodeDiagnostic> {
        val arr = JSONArray(rawJson)
        return buildList {
            for (index in 0 until arr.length()) {
                val obj = arr.optJSONObject(index) ?: continue
                add(
                    CodeDiagnostic(
                        line = obj.optInt("line", 1),
                        column = obj.optInt("column", 1),
                        message = obj.optString("message", "Syntax error"),
                    ),
                )
            }
        }
    }
}
