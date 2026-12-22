package com.pynb.app.ui.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pynb.app.R
import com.pynb.app.domain.model.WorkspaceItem
import com.pynb.app.ui.shared.NamePromptDialog
import com.pynb.app.ui.shared.datasetLoadSnippet
import com.pynb.app.ui.shared.readUriBytesWithName
import com.pynb.app.ui.shared.shareWorkspaceFile
import kotlinx.coroutines.launch

@Composable
fun FilesRoute(
    onOpenNotebook: (String) -> Unit,
    viewModel: FilesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                readUriBytesWithName(context, uri)
                    .onSuccess { (name, bytes) ->
                        viewModel.onEvent(FilesUiEvent.ImportBytes(name, bytes))
                    }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Unable to read selected file")
                    }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is FilesUiEffect.NavigateToNotebook -> onOpenNotebook(effect.fileName)
                is FilesUiEffect.ShareLocalFile -> {
                    if (!shareWorkspaceFile(context, effect.absolutePath, effect.mimeType)) {
                        snackbarHostState.showSnackbar("No app available to share this file")
                    }
                }
                is FilesUiEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    FilesScreen(
        state = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onLaunchImport = { importLauncher.launch(arrayOf("*/*")) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilesScreen(
    state: FilesUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (FilesUiEvent) -> Unit,
    onLaunchImport: () -> Unit,
) {
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<WorkspaceItem?>(null) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val copiedMsg = stringResource(R.string.dataset_snippet_copied)
    val isDataTab = state.selectedFilter == WorkspaceFilter.DATA

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.app_name))
                        KernelStatusChip(
                            pythonVersion = state.runtimeInfo.pythonVersion,
                            isBooting = state.isBootingKernel,
                            busy = state.runtimeInfo.busy,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.files_search_hint))
                    }
                    IconButton(onClick = onLaunchImport) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = stringResource(R.string.files_import))
                    }
                },
            )
        },
        floatingActionButton = {
            if (isDataTab) {
                ExtendedFloatingActionButton(
                    onClick = onLaunchImport,
                    icon = { Icon(Icons.Outlined.FileUpload, contentDescription = null) },
                    text = { Text(stringResource(R.string.files_add_dataset)) },
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = { onEvent(FilesUiEvent.OpenCreateDialog) },
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.files_new_notebook)) },
                )
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (showSearch) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = { onEvent(FilesUiEvent.SearchChanged(it)) },
                    placeholder = { Text(stringResource(R.string.files_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            FilterRow(selected = state.selectedFilter, onSelect = { onEvent(FilesUiEvent.FilterSelected(it)) })

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.errorMessage != null -> ErrorStateBox(state.errorMessage) { onEvent(FilesUiEvent.Refresh) }
                state.visibleItems.isEmpty() -> if (isDataTab && state.searchQuery.isBlank()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(stringResource(R.string.dataset_empty_title), style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.dataset_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onLaunchImport) {
                            Text(stringResource(R.string.files_add_dataset))
                        }
                    }
                } else {
                    EmptyWorkspaceBox { onEvent(FilesUiEvent.OpenCreateDialog) }
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.visibleItems, key = { it.relativePath }) { item ->
                        WorkspaceItemCard(
                            item = item,
                            onClick = { onEvent(FilesUiEvent.OpenItem(item)) },
                            onShare = { onEvent(FilesUiEvent.ShareItem(item)) },
                            onRename = { onEvent(FilesUiEvent.OpenRenameDialog(item)) },
                            onDelete = { deleteCandidate = item },
                        )
                    }
                }
            }
        }
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.files_delete)) },
            text = { Text("Delete ${target.displayName}? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        onEvent(FilesUiEvent.DeleteItem(target))
                    },
                ) {
                    Text(stringResource(R.string.files_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text(stringResource(R.string.notebook_cancel))
                }
            },
        )
    }

    state.datasetTarget?.let { dataset ->
        val snippet = remember(dataset.relativePath) { datasetLoadSnippet(dataset.relativePath) }
        AlertDialog(
            onDismissRequest = { onEvent(FilesUiEvent.DismissDatasetDialog) },
            title = { Text(dataset.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = dataset.relativePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = snippet,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(snippet))
                        onEvent(FilesUiEvent.DismissDatasetDialog)
                        scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                    },
                ) {
                    Text(stringResource(R.string.dataset_copy_snippet))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onEvent(FilesUiEvent.DismissDatasetDialog)
                            onEvent(FilesUiEvent.ShareItem(dataset))
                        },
                    ) {
                        Text(stringResource(R.string.files_share))
                    }
                    TextButton(onClick = { onEvent(FilesUiEvent.DismissDatasetDialog) }) {
                        Text(stringResource(R.string.notebook_cancel))
                    }
                }
            },
        )
    }

    if (state.showCreateDialog) {
        NamePromptDialog(
            title = stringResource(R.string.files_create_title),
            initialValue = "",
            hint = stringResource(R.string.files_name_hint),
            confirmLabel = stringResource(R.string.files_new_notebook),
            onDismiss = { onEvent(FilesUiEvent.DismissCreateDialog) },
            onConfirm = { onEvent(FilesUiEvent.CreateNotebook(it)) },
        )
    }

    state.renameTarget?.let { target ->
        NamePromptDialog(
            title = stringResource(R.string.files_rename_title),
            initialValue = target.displayName,
            hint = stringResource(R.string.files_name_hint),
            confirmLabel = stringResource(R.string.files_rename),
            onDismiss = { onEvent(FilesUiEvent.DismissRenameDialog) },
            onConfirm = { onEvent(FilesUiEvent.RenameNotebook(target.displayName, it)) },
        )
    }
}

@Composable
private fun KernelStatusChip(pythonVersion: String, isBooting: Boolean, busy: Boolean) {
    val label = when {
        isBooting -> stringResource(R.string.kernel_booting)
        busy -> "Python $pythonVersion · ${stringResource(R.string.kernel_busy)}"
        else -> "Python $pythonVersion · ${stringResource(R.string.kernel_idle)}"
    }
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FilterRow(selected: WorkspaceFilter, onSelect: (WorkspaceFilter) -> Unit) {
    val labels = mapOf(
        WorkspaceFilter.ALL to R.string.files_filter_all,
        WorkspaceFilter.NOTEBOOKS to R.string.files_filter_notebooks,
        WorkspaceFilter.DATA to R.string.files_filter_data,
        WorkspaceFilter.OUTPUTS to R.string.files_filter_outputs,
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(WorkspaceFilter.entries, key = { it.name }) { filter ->
            FilterChip(
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(labels.getValue(filter))) },
            )
        }
    }
}
