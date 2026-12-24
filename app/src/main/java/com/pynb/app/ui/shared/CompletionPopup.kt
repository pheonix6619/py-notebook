package com.pynb.app.ui.shared

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pynb.app.R
import com.pynb.app.domain.model.CompletionSuggestion
import com.pynb.app.ui.theme.LocalPyNbCodeColors
import com.pynb.app.ui.theme.PyNbCodeColors

@Composable
fun CompletionPopup(
    completions: List<CompletionSuggestion>,
    hasGhostText: Boolean,
    isCompact: Boolean,
    onApply: (CompletionSuggestion) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (completions.isEmpty()) return

    val maxListHeight = if (isCompact) 128.dp else 196.dp
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.completion_count_offline, completions.size),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (hasGhostText) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.clickable { onApply(completions.first()) },
                        ) {
                            Text(
                                text = stringResource(R.string.completion_accept_hint),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.completion_dismiss),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight),
            ) {
                itemsIndexed(
                    items = completions,
                    key = { index, item -> "${item.kind}:${item.name}:$index" },
                ) { index, suggestion ->
                    CompletionRow(
                        suggestion = suggestion,
                        isSelected = index == 0,
                        onClick = { onApply(suggestion) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletionRow(
    suggestion: CompletionSuggestion,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val codeColors = LocalPyNbCodeColors.current
    val (badgeLabel, badgeTint) = resolveKindBadge(suggestion.kind, codeColors, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    val rowBg = if (isSelected) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        Color.Transparent
    }
    val highlightedName = highlightMatchIndices(
        text = suggestion.name,
        matchIndices = suggestion.matchIndices,
        highlightColor = MaterialTheme.colorScheme.primary,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent),
        )
        Spacer(Modifier.width(9.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(badgeTint.copy(alpha = 0.16f)),
        ) {
            Text(
                text = badgeLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = badgeTint,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = highlightedName,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(10.dp))
        val secondary = suggestion.detail.ifBlank { suggestion.kind }
        Text(
            text = secondary,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun highlightMatchIndices(
    text: String,
    matchIndices: List<Int>,
    highlightColor: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    if (matchIndices.isEmpty()) return@buildAnnotatedString
    val style = SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)
    for (idx in matchIndices) {
        if (idx in text.indices) {
            addStyle(style, idx, idx + 1)
        }
    }
}

private fun resolveKindBadge(
    kind: String,
    codeColors: PyNbCodeColors,
    primaryColor: Color,
    tertiaryColor: Color,
): Pair<String, Color> = when (kind.lowercase()) {
    "function", "method", "builtin" -> "F" to codeColors.builtin
    "class", "type" -> "C" to codeColors.numberLiteral
    "module", "package" -> "M" to codeColors.keyword
    "keyword", "statement" -> "K" to codeColors.keyword
    "variable", "var", "instance", "param" -> "V" to primaryColor
    "property", "attr", "attribute", "field" -> "A" to codeColors.stringLiteral
    "snippet" -> "S" to tertiaryColor
    "magic" -> "%" to codeColors.numberLiteral
    "file", "path" -> "D" to codeColors.stringLiteral
    else -> "•" to primaryColor
}
