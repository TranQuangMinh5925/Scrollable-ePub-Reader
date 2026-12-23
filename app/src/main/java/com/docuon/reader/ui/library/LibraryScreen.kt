package com.docuon.reader.ui.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.docuon.reader.R
import com.docuon.reader.data.BookEntry
import com.docuon.reader.data.BookSortOrder
import com.docuon.reader.data.FolderEntry
import com.docuon.reader.data.NaturalSort
import com.docuon.reader.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: AppViewModel,
    onOpenBook: (String) -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    val currentFolder = folders.firstOrNull { it.id == currentFolderId }

    // If current folder was deleted, return to root
    LaunchedEffect(currentFolderId, folders) {
        if (currentFolderId != null && folders.none { it.id == currentFolderId }) {
            currentFolderId = null
        }
    }

    BackHandler(enabled = currentFolderId != null) {
        currentFolderId = null
    }

    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var folderMenuTarget by remember { mutableStateOf<FolderEntry?>(null) }
    var renameFolderTarget by remember { mutableStateOf<FolderEntry?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<FolderEntry?>(null) }

    var bookMenuTarget by remember { mutableStateOf<BookEntry?>(null) }
    var moveBookTarget by remember { mutableStateOf<BookEntry?>(null) }
    var deleteBookTarget by remember { mutableStateOf<BookEntry?>(null) }

    val importErrorText = stringResource(R.string.import_error)
    val markedFinishedText = stringResource(R.string.marked_finished_toast)
    LaunchedEffect(Unit) {
        viewModel.importErrors.collect {
            snackbarHostState.showSnackbar(importErrorText)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.folderImportResults.collect { res ->
            val msg = when {
                res.importedCount == 0 && res.failedCount == 0 ->
                    resources.getString(R.string.import_folder_empty)
                res.failedCount > 0 ->
                    resources.getString(R.string.import_folder_partial, res.importedCount, res.failedCount)
                else ->
                    resources.getString(R.string.import_folder_success, res.importedCount)
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBook(uri, folderId = currentFolderId) { entry ->
                onOpenBook(entry.id)
            }
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importFolder(treeUri, targetFolderId = currentFolderId) { result ->
                if (result.importedCount > 0 && result.folderId != null && currentFolderId == null) {
                    currentFolderId = result.folderId
                }
            }
        }
    }

    val visibleFolders = remember(folders, books, sortOrder) {
        NaturalSort.sortFolders(folders, books, sortOrder)
    }
    val visibleBooks = remember(books, currentFolderId, sortOrder) {
        NaturalSort.sortBooks(
            books.filter { it.folderId == currentFolderId },
            sortOrder,
        )
    }
    val bookCountByFolder = remember(books) {
        books.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
    }
    val coverByFolder = remember(folders, books) {
        folders.associate { folder ->
            folder.id to NaturalSort.folderCoverPath(folder.id, books)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (currentFolder != null) {
                        IconButton(onClick = { currentFolderId = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc),
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = currentFolder?.name ?: stringResource(R.string.library_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.sort_desc),
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                        ) {
                            val options = listOf(
                                BookSortOrder.RECENT to R.string.sort_recent,
                                BookSortOrder.TITLE_ASC to R.string.sort_title_asc,
                                BookSortOrder.TITLE_DESC to R.string.sort_title_desc,
                                BookSortOrder.FILENAME_ASC to R.string.sort_filename_asc,
                                BookSortOrder.FILENAME_DESC to R.string.sort_filename_desc,
                                BookSortOrder.ADDED_DESC to R.string.sort_added_desc,
                                BookSortOrder.ADDED_ASC to R.string.sort_added_asc,
                            )
                            options.forEach { (order, labelRes) ->
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(labelRes)) },
                                    trailingIcon = if (sortOrder == order) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        viewModel.setSortOrder(order)
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (!isImporting) openFolderLauncher.launch(null)
                        },
                        enabled = !isImporting,
                    ) {
                        Icon(
                            imageVector = Icons.Default.DriveFolderUpload,
                            contentDescription = stringResource(R.string.import_folder_desc),
                        )
                    }

                    if (currentFolder == null) {
                        IconButton(onClick = { showCreateFolder = true }) {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = stringResource(R.string.create_folder_desc),
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (!isImporting) {
                        openDocLauncher.launch(
                            arrayOf("application/epub+zip", "application/octet-stream", "application/zip")
                        )
                    }
                },
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.add_book_desc),
                    )
                }
            }
        },
    ) { innerPadding ->
        val showFolders = currentFolder == null && folders.isNotEmpty()
        if (!showFolders && visibleBooks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (currentFolder == null) R.string.library_empty else R.string.folder_empty
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (showFolders) {
                    items(visibleFolders, key = { "folder_${it.id}" }) { folder ->
                        FolderGridItem(
                            folder = folder,
                            bookCount = bookCountByFolder[folder.id] ?: 0,
                            coverPath = coverByFolder[folder.id],
                            onClick = { currentFolderId = folder.id },
                            onLongClick = { folderMenuTarget = folder },
                        )
                    }
                }
                items(visibleBooks, key = { it.id }) { book ->
                    BookGridItem(
                        book = book,
                        onClick = {
                            viewModel.markOpened(book.id)
                            onOpenBook(book.id)
                        },
                        onLongClick = { bookMenuTarget = book },
                    )
                }
            }
        }
    }

    if (showCreateFolder) {
        FolderNameDialog(
            title = stringResource(R.string.create_folder_title),
            confirmLabel = stringResource(R.string.create_confirm),
            initialName = "",
            onConfirm = { name ->
                viewModel.createFolder(name)
                showCreateFolder = false
            },
            onDismiss = { showCreateFolder = false },
        )
    }

    val fMenu = folderMenuTarget
    if (fMenu != null) {
        AlertDialog(
            onDismissRequest = { folderMenuTarget = null },
            title = { Text(text = fMenu.name) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.rename_action),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                folderMenuTarget = null
                                renameFolderTarget = fMenu
                            }
                            .padding(vertical = 12.dp),
                    )
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.delete_confirm),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                folderMenuTarget = null
                                deleteFolderTarget = fMenu
                            }
                            .padding(vertical = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { folderMenuTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    val fRename = renameFolderTarget
    if (fRename != null) {
        FolderNameDialog(
            title = stringResource(R.string.rename_folder_title),
            confirmLabel = stringResource(R.string.save_confirm),
            initialName = fRename.name,
            onConfirm = { name ->
                viewModel.renameFolder(fRename.id, name)
                renameFolderTarget = null
            },
            onDismiss = { renameFolderTarget = null },
        )
    }

    val fDelete = deleteFolderTarget
    if (fDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            title = { Text(text = stringResource(R.string.delete_folder_title)) },
            text = { Text(text = stringResource(R.string.delete_folder_message, fDelete.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteFolder(fDelete.id)
                        deleteFolderTarget = null
                    },
                ) {
                    Text(text = stringResource(R.string.delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    val bMenu = bookMenuTarget
    if (bMenu != null) {
        AlertDialog(
            onDismissRequest = { bookMenuTarget = null },
            title = {
                Text(
                    text = bMenu.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.mark_finished_action),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.markFinished(bMenu.id)
                                bookMenuTarget = null
                                scope.launch {
                                    snackbarHostState.showSnackbar(markedFinishedText)
                                }
                            }
                            .padding(vertical = 12.dp),
                    )
                    HorizontalDivider()
                    if (folders.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.move_to_folder),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    bookMenuTarget = null
                                    moveBookTarget = bMenu
                                }
                                .padding(vertical = 12.dp),
                        )
                        HorizontalDivider()
                    }
                    if (bMenu.folderId != null) {
                        Text(
                            text = stringResource(R.string.move_to_root),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.moveBookToFolder(bMenu.id, null)
                                    bookMenuTarget = null
                                }
                                .padding(vertical = 12.dp),
                        )
                        HorizontalDivider()
                    }
                    Text(
                        text = stringResource(R.string.delete_confirm),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                bookMenuTarget = null
                                deleteBookTarget = bMenu
                            }
                            .padding(vertical = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { bookMenuTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    val bMove = moveBookTarget
    if (bMove != null) {
        AlertDialog(
            onDismissRequest = { moveBookTarget = null },
            title = { Text(text = stringResource(R.string.choose_folder_title)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    folders.forEachIndexed { idx, folder ->
                        if (idx > 0) HorizontalDivider()
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (bMove.folderId == folder.id) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.moveBookToFolder(bMove.id, folder.id)
                                    moveBookTarget = null
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveBookTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }

    val bDelete = deleteBookTarget
    if (bDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteBookTarget = null },
            title = { Text(text = stringResource(R.string.delete_book_title)) },
            text = { Text(text = stringResource(R.string.delete_book_message, bDelete.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteBook(bDelete)
                        deleteBookTarget = null
                    },
                ) {
                    Text(text = stringResource(R.string.delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteBookTarget = null }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(text = stringResource(R.string.folder_name_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGridItem(
    folder: FolderEntry,
    bookCount: Int,
    coverPath: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val coverBitmap by produceState<Bitmap?>(initialValue = null, key1 = coverPath) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(coverPath, reqWidth = 360, reqHeight = 520)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 2.dp,
            shadowElevation = 1.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = coverBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = folder.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(4.dp)
                                .size(18.dp),
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = folder.name,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = folder.name,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.folder_book_count, bookCount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGridItem(
    book: BookEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val coverBitmap by produceState<Bitmap?>(initialValue = null, key1 = book.coverPath) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(book.coverPath, reqWidth = 360, reqHeight = 520)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(8.dp),
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
        ) {
            val bmp = coverBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.chapterIndex > 0 || book.progress > 0.01f) {
            Text(
                text = stringResource(R.string.reading_status),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun decodeSampledBitmap(path: String?, reqWidth: Int, reqHeight: Int): Bitmap? {
    if (path.isNullOrBlank()) return null
    val file = File(path)
    if (!file.exists()) return null
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var inSampleSize = 1
        val (height, width) = opts.outHeight to opts.outWidth
        if (height > reqHeight || width > reqWidth) {
            var halfH = height / 2
            var halfW = width / 2
            while (halfH / inSampleSize >= reqHeight && halfW / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply { this.inSampleSize = inSampleSize },
        )
    } catch (_: Exception) {
        null
    }
}
