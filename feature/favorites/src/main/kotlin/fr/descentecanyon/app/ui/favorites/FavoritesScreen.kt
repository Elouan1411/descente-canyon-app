package fr.descentecanyon.app.ui.favorites

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.descentecanyon.app.core.ui.R
import fr.descentecanyon.app.domain.model.CanyonSummary
import fr.descentecanyon.app.domain.model.FavoriteFolder
import fr.descentecanyon.app.ui.common.asString
import fr.descentecanyon.app.ui.common.startActivitySafely
import fr.descentecanyon.app.ui.components.CanyonSummaryCard
import fr.descentecanyon.app.ui.design.DcEmptyState
import fr.descentecanyon.app.ui.design.DcTabHeader
import fr.descentecanyon.app.ui.design.LocalDcColors
import fr.descentecanyon.app.ui.design.rememberDcContentWidth
import fr.descentecanyon.app.ui.design.rememberDcScreenHorizontalPadding
import fr.descentecanyon.app.ui.test.TestTags

@Composable
fun FavoritesScreen(
    onCanyonClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSearchClick: () -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val contentWidth = rememberDcContentWidth()
    val screenHorizontalPadding = rememberDcScreenHorizontalPadding()
    val snackbarHostState = remember { SnackbarHostState() }
    val removedMessage = uiState.removedFavorite?.let { stringResource(R.string.favorite_removed, it.nom) }
    val undoLabel = stringResource(R.string.undo)

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderToDelete by remember { mutableStateOf<FavoriteFolder?>(null) }
    var canyonForFolderAssignment by remember { mutableStateOf<CanyonSummary?>(null) }

    val context = LocalContext.current
    val shareFailed = stringResource(R.string.favorites_share_failed)
    val shareText = stringResource(R.string.favorites_share_text)
    LaunchedEffect(uiState.sharedListUrl, uiState.shareListFailed) {
        uiState.sharedListUrl?.let { url ->
            viewModel.sharedListHandled()
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$shareText $url")
            context.startActivitySafely(Intent.createChooser(send, null))
        }
        if (uiState.shareListFailed) {
            viewModel.sharedListHandled()
            snackbarHostState.showSnackbar(shareFailed)
        }
    }

    LaunchedEffect(removedMessage) {
        removedMessage ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(message = removedMessage, actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) viewModel.undoRemoveFavorite() else viewModel.onRemovedFavoriteShown()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LocalDcColors.current.backgroundBase)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(contentWidth)
                .align(Alignment.TopCenter)
                .padding(horizontal = screenHorizontalPadding),
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            DcTabHeader(
                title = stringResource(R.string.tab_favorites),
                subtitle = stringResource(R.string.favorites_screen_subtitle),
                modifier = Modifier.padding(bottom = 12.dp),
                action = if (uiState.canShareList && uiState.favorites.isNotEmpty()) {
                    {
                        // A well-known icon: no label, the name is read out by TalkBack.
                        IconButton(
                            onClick = viewModel::shareList,
                            enabled = !uiState.isSharingList,
                            modifier = Modifier.testTag(TestTags.FAVORITES_SHARE),
                        ) {
                            if (uiState.isSharingList) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.favorites_share))
                            }
                        }
                    }
                } else {
                    null
                },
            )

            if (uiState.totalCount > 0 || uiState.folders.isNotEmpty()) {
                FavoritesFoldersBar(
                    folders = uiState.folders,
                    selectedFolderId = uiState.selectedFolderId,
                    onSelectFolder = viewModel::selectFolder,
                    onCreateFolderClick = { showCreateFolderDialog = true },
                    onDeleteFolderClick = { folderToDelete = it },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            if (uiState.totalCount > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
                ) {
                    FavoritesFilters(uiState, viewModel)
                }
            }

            uiState.error?.let { error ->
                Text(
                    text = error.asString(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = contentPadding.calculateBottomPadding()),
            ) {
                if (uiState.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (uiState.favorites.isEmpty() && uiState.selectedFolderId != null && uiState.totalCount > 0) {
                    DcEmptyState(
                        title = stringResource(R.string.favorite_folder_empty),
                        icon = Icons.Default.FolderOpen,
                        modifier = Modifier.padding(32.dp),
                    )
                } else if (uiState.favorites.isEmpty() && uiState.toDoOnly && uiState.totalCount > 0) {
                    DcEmptyState(
                        title = stringResource(R.string.favorites_todo_empty),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        modifier = Modifier.padding(32.dp),
                    )
                } else if (uiState.favorites.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DcEmptyState(
                                title = stringResource(R.string.no_favorites),
                                icon = Icons.Default.FavoriteBorder,
                            )
                            Button(onClick = onSearchClick) {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Text(stringResource(R.string.search_canyon_action), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.testTag(TestTags.FAVORITES_LIST),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = uiState.favorites,
                            key = { it.id },
                        ) { canyon ->
                            FavoriteDismissItem(
                                onRemove = { viewModel.removeFavorite(canyon) },
                            ) {
                                CanyonSummaryCard(
                                    canyon = canyon,
                                    onClick = { onCanyonClick(canyon.id) },
                                    isDescended = canyon.id in uiState.descendedIds,
                                    estimate = uiState.estimates[canyon.id],
                                    onManageFoldersClick = { canyonForFolderAssignment = canyon },
                                    isInFolder = !uiState.canyonFolderMap[canyon.id].isNullOrEmpty(),
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp),
        )
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { name ->
                viewModel.createFolder(name)
                showCreateFolderDialog = false
            },
        )
    }

    folderToDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            title = { Text(stringResource(R.string.favorite_folder_delete_title)) },
            text = { Text(stringResource(R.string.favorite_folder_delete_confirm, folder.name)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteFolder(folder.id)
                        folderToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.pdf_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    canyonForFolderAssignment?.let { canyon ->
        ManageCanyonFoldersDialog(
            canyon = canyon,
            folders = uiState.folders,
            canyonFolderMap = uiState.canyonFolderMap,
            onToggleFolder = { folderId -> viewModel.toggleCanyonInFolder(canyon.id, folderId) },
            onCreateFolderClick = { showCreateFolderDialog = true },
            onDismiss = { canyonForFolderAssignment = null },
        )
    }
}

@Composable
private fun FavoritesFoldersBar(
    folders: List<FavoriteFolder>,
    selectedFolderId: Int?,
    onSelectFolder: (Int?) -> Unit,
    onCreateFolderClick: () -> Unit,
    onDeleteFolderClick: (FavoriteFolder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selectedFolderId == null,
            onClick = { onSelectFolder(null) },
            label = { Text(stringResource(R.string.favorite_folder_all)) },
            leadingIcon = {
                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        )

        folders.forEach { folder ->
            var showMenu by remember { mutableStateOf(false) }

            Box {
                FilterChip(
                    selected = selectedFolderId == folder.id,
                    onClick = { onSelectFolder(folder.id) },
                    label = { Text("${folder.name} (${folder.canyonCount})") },
                    leadingIcon = {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.size(16.dp),
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.favorite_folder_delete_title),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.favorite_folder_delete_title)) },
                        onClick = {
                            showMenu = false
                            onDeleteFolderClick(folder)
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                    )
                }
            }
        }

        FilterChip(
            selected = false,
            onClick = onCreateFolderClick,
            label = { Text(stringResource(R.string.favorite_folder_create)) },
            leadingIcon = {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            },
        )
    }
}

@Composable
private fun CreateFolderDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var folderName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.favorite_folder_create_title)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = { Text(stringResource(R.string.favorite_folder_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onCreate(folderName) },
                enabled = folderName.isNotBlank(),
            ) {
                Text(stringResource(R.string.favorite_folder_create_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun ManageCanyonFoldersDialog(
    canyon: CanyonSummary,
    folders: List<FavoriteFolder>,
    canyonFolderMap: Map<Int, Set<Int>>,
    onToggleFolder: (Int) -> Unit,
    onCreateFolderClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val assignedFolderIds = canyonFolderMap[canyon.id] ?: emptySet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${canyon.nom} — ${stringResource(R.string.favorite_folder_manage_title)}") },
        text = {
            Column {
                if (folders.isEmpty()) {
                    Text(
                        text = stringResource(R.string.favorite_folder_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    folders.forEach { folder ->
                        val isAssigned = assignedFolderIds.contains(folder.id)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleFolder(folder.id) }
                                .padding(vertical = 4.dp),
                        ) {
                            Checkbox(
                                checked = isAssigned,
                                onCheckedChange = { onToggleFolder(folder.id) },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        onDismiss()
                        onCreateFolderClick()
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.favorite_folder_create))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        },
    )
}

@Composable
private fun FavoriteDismissItem(onRemove: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Not saveable: a favorite brought back by "undo" must come back settled, not dismissed.
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    val dismissState = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold) }
    val currentOnRemove by rememberUpdatedState(onRemove)
    // Stable lambda: SwipeToDismissBox restarts its dismiss effect whenever the callback changes.
    val onDismiss = remember {
        { direction: SwipeToDismissBoxValue ->
            if (direction == SwipeToDismissBoxValue.EndToStart) currentOnRemove()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        onDismiss = onDismiss,
        modifier = modifier,
        backgroundContent = {
            val isDismissed = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart ||
                dismissState.currentValue == SwipeToDismissBoxValue.EndToStart
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.remove_favorite),
                        tint = if (isDismissed) MaterialTheme.colorScheme.error else Color.Transparent,
                        modifier = Modifier.padding(end = 20.dp),
                    )
                }
            }
        },
    ) {
        content()
    }
}

/** "To do" and the orders of the favorites. */
@Composable
private fun RowScope.FavoritesFilters(uiState: FavoritesUiState, viewModel: FavoritesViewModel) {
    FilterChip(
        selected = uiState.toDoOnly,
        onClick = viewModel::toggleToDoOnly,
        label = { Text(stringResource(R.string.favorites_filter_todo)) },
        leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.testTag(TestTags.FAVORITES_TODO_FILTER),
    )
    VerticalDivider(modifier = Modifier.height(32.dp).align(Alignment.CenterVertically))
    FavoritesSort.entries.forEach { sort ->
        FilterChip(
            selected = uiState.sort == sort,
            onClick = { viewModel.selectSort(sort) },
            label = {
                Text(
                    stringResource(
                        when (sort) {
                            FavoritesSort.ADDED -> R.string.favorites_sort_added
                            FavoritesSort.NAME -> R.string.favorites_sort_name
                            FavoritesSort.LATEST_REPORT -> R.string.favorites_sort_report
                        },
                    ),
                )
            },
        )
    }
}
