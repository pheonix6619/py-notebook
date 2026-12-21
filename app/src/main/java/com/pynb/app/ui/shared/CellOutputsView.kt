package com.pynb.app.ui.shared

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.TableOutput
import com.pynb.app.ui.theme.LocalPyNbCodeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CellOutputsView(
    outputs: List<CellOutput>,
    onImageClick: (CellOutput.ImageOutput) -> Unit,
    modifier: Modifier = Modifier,
    executionCount: Int? = null,
) {
    if (outputs.isEmpty()) return
    val codeColors = LocalPyNbCodeColors.current
    val outLabel = executionCount?.let { "Out [$it]" } ?: "Output"

    Surface(
        color = codeColors.outputSurface,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(codeColors.outputHeaderBackground)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = outLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                outputs.forEach { output ->
                    when (output) {
                        is CellOutput.Stream -> StreamOutputCard(output)
                        is CellOutput.ExecuteResult -> ExecuteResultView(output)
                        is CellOutput.ImageOutput -> PlotOutputCard(output) { onImageClick(output) }
                        is CellOutput.ErrorOutput -> ErrorOutputCard(output)
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamOutputCard(output: CellOutput.Stream) {
    val codeColors = LocalPyNbCodeColors.current
    val bg = if (output.isStderr) codeColors.stderrContainer else codeColors.outputSurface
    val fg = if (output.isStderr) codeColors.onStderrContainer else MaterialTheme.colorScheme.onSurface
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = output.text.trimEnd('\n'),
            color = fg,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
        )
    }
}

@Composable
private fun ExecuteResultView(output: CellOutput.ExecuteResult) {
    if (output.table != null) {
        DataFrameTableView(output.table)
    } else if (output.plainText.isNotEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = output.plainText,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
            )
        }
    }
}

@Composable
private fun DataFrameTableView(table: TableOutput) {
    var showAllRows by remember(table) { mutableStateOf(false) }
    val visibleRows = remember(table, showAllRows) {
        if (showAllRows || table.rows.size <= 20) table.rows else table.rows.take(20)
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "DataFrame · ${table.totalRows} × ${table.totalCols}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (table.rows.size > 20) {
                    TextButton(onClick = { showAllRows = !showAllRows }) {
                        Text(
                            text = if (showAllRows) "Show 20 rows" else "Show all ${table.rows.size}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    table.headers.forEach { header ->
                        Text(
                            text = header.ifEmpty { "#" },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(min = 56.dp, max = 160.dp)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                visibleRows.forEachIndexed { rowIdx, row ->
                    val rowBg = if (rowIdx % 2 == 1) {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    }
                    Row(modifier = Modifier.background(rowBg)) {
                        row.forEach { cell ->
                            Text(
                                text = cell,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(min = 56.dp, max = 160.dp)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlotOutputCard(output: CellOutput.ImageOutput, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, output.base64Png) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = Base64.decode(output.base64Png, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val loaded = bitmap ?: return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Image(
            bitmap = loaded,
            contentDescription = output.savedRelativePath ?: "Matplotlib figure",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth(),
        )
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(32.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.ZoomOutMap,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ErrorOutputCard(output: CellOutput.ErrorOutput) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "${output.errorName}: ${output.errorValue}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = output.tracebackLines.joinToString("").trimEnd('\n'),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            )
        }
    }
}
