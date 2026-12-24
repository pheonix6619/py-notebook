package com.pynb.app.ui.console

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.R
import com.pynb.app.domain.model.CellOutput
import com.pynb.app.domain.model.ConsoleEntry
import com.pynb.app.ui.shared.CellOutputsView
import com.pynb.app.ui.shared.CompletionPopup
import com.pynb.app.ui.shared.EnterTapState
import com.pynb.app.ui.shared.GhostTextVisualTransformation
import com.pynb.app.ui.shared.PlotZoomDialog
import com.pynb.app.ui.shared.evaluateDoubleEnter
import com.pynb.app.ui.shared.inlineGhostText
import com.pynb.app.ui.theme.LocalPyNbCodeColors

@Composable
fun ConsoleRoute(viewModel: ConsoleViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ConsoleUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    ConsoleScreen(state = state, snackbarHostState = snackbarHostState, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsoleScreen(
    state: ConsoleUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (ConsoleUiEvent) -> Unit,
) {
    val listState = rememberLazyListState()
    val codeColors = LocalPyNbCodeColors.current
    val config = LocalConfiguration.current
    val isCompactLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenHeightDp < 500
    var tfv by remember { mutableStateOf(TextFieldValue(state.inputText, TextRange(state.inputText.length))) }
    var enterState by remember { mutableStateOf(EnterTapState()) }

    LaunchedEffect(state.inputText, state.cursorOffset) {
        if (tfv.text != state.inputText) {
            val targetPos = state.cursorOffset.coerceIn(0, state.inputText.length)
            tfv = TextFieldValue(state.inputText, TextRange(targetPos))
            enterState = EnterTapState()
        }
    }
    LaunchedEffect(state.entries.size) {
        if (state.entries.isNotEmpty()) {
            listState.animateScrollToItem(state.entries.lastIndex)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = {
                    Column {
                        Text(stringResource(R.string.tab_console))
                        if (!isCompactLandscape) {
                            Text(
                                text = "${stringResource(R.string.console_subtitle_shared)} · Python ${state.runtimeInfo.pythonVersion} · ${state.runtimeInfo.rssMb} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onEvent(ConsoleUiEvent.RestartKernel) }) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = stringResource(R.string.kernel_restart))
                    }
                    IconButton(onClick = { onEvent(ConsoleUiEvent.ClearHistory) }) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.console_clear))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            if (state.entries.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.console_empty_title), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.console_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(if (isCompactLandscape) 10.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactLandscape) 8.dp else 10.dp),
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        ConsoleEntryCard(entry) { img -> onEvent(ConsoleUiEvent.ZoomImage(img)) }
                    }
                }
            }

            val ghostText = remember(tfv.text, tfv.selection, state.completions) {
                if (tfv.selection.collapsed) {
                    inlineGhostText(tfv.text, tfv.selection.start, state.completions)
                } else {
                    ""
                }
            }
            if (state.completions.isNotEmpty()) {
                CompletionPopup(
                    completions = state.completions,
                    hasGhostText = ghostText.isNotEmpty(),
                    isCompact = isCompactLandscape,
                    onApply = { suggestion -> onEvent(ConsoleUiEvent.ApplyCompletion(suggestion)) },
                    onDismiss = { onEvent(ConsoleUiEvent.DismissCompletions) },
                )
            }
            val visualTransformation = remember(tfv.selection.start, ghostText, codeColors) {
                GhostTextVisualTransformation(
                    cursorOffset = tfv.selection.start,
                    ghostText = ghostText,
                    ghostColor = codeColors.ghostText,
                    codeColors = codeColors,
                )
            }

            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    IconButton(onClick = { onEvent(ConsoleUiEvent.ToggleMultiLine) }) {
                        Icon(
                            Icons.Outlined.UnfoldMore,
                            contentDescription = stringResource(R.string.console_multiline),
                            tint = if (state.multiLineMode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    OutlinedTextField(
                        value = tfv,
                        onValueChange = { updated ->
                            val outcome = evaluateDoubleEnter(
                                previousText = tfv.text,
                                newText = updated.text,
                                newCursor = updated.selection.start,
                                enterState = enterState,
                                nowMs = SystemClock.uptimeMillis(),
                            )
                            enterState = outcome.nextEnterState
                            tfv = if (outcome.shouldRun || outcome.text != updated.text) {
                                TextFieldValue(outcome.text, TextRange(outcome.cursorOffset))
                            } else {
                                updated
                            }
                            onEvent(ConsoleUiEvent.InputChanged(tfv.text, tfv.selection.start))
                            if (outcome.shouldRun && !state.isExecuting) {
                                onEvent(ConsoleUiEvent.SubmitInput)
                            }
                        },
                        visualTransformation = visualTransformation,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        placeholder = { Text(stringResource(R.string.console_input_hint)) },
                        singleLine = false,
                        maxLines = if (state.multiLineMode) (if (isCompactLandscape) 3 else 6) else 2,
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            capitalization = KeyboardCapitalization.None,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Default,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    keyEvent.key == Key.Tab &&
                                        state.completions.isNotEmpty() &&
                                        !keyEvent.isShiftPressed &&
                                        !keyEvent.isCtrlPressed &&
                                        !keyEvent.isAltPressed -> {
                                        onEvent(ConsoleUiEvent.AcceptTopCompletion)
                                        true
                                    }
                                    keyEvent.key == Key.Escape && state.completions.isNotEmpty() -> {
                                        onEvent(ConsoleUiEvent.DismissCompletions)
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            if (state.isExecuting) {
                                onEvent(ConsoleUiEvent.InterruptExecution)
                            } else {
                                onEvent(ConsoleUiEvent.SubmitInput)
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (state.isExecuting) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,
                            contentDescription = stringResource(
                                if (state.isExecuting) R.string.notebook_stop else R.string.console_run,
                            ),
                        )
                    }
                }
            }
        }
    }

    state.zoomedImage?.let { img ->
        PlotZoomDialog(imageOutput = img, onDismiss = { onEvent(ConsoleUiEvent.ZoomImage(null)) })
    }
}

@Composable
private fun ConsoleEntryCard(
    entry: ConsoleEntry,
    onImageClick: (CellOutput.ImageOutput) -> Unit,
) {
    val codeColors = LocalPyNbCodeColors.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = codeColors.codeSurface,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = ">>> ${entry.code}",
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${entry.outcome.elapsedMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            CellOutputsView(
                outputs = entry.outcome.outputs,
                executionCount = entry.outcome.executionCount,
                onImageClick = onImageClick,
            )
        }
    }
}
