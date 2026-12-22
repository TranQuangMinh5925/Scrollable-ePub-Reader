package com.docuon.reader.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import com.docuon.reader.DocCuonApp
import com.docuon.reader.data.BookEntry
import com.docuon.reader.data.BookSortOrder
import com.docuon.reader.data.FolderEntry
import com.docuon.reader.data.FolderImportResult
import com.docuon.reader.epub.EpubException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val docApp = app as DocCuonApp
    val books: StateFlow<List<BookEntry>> = docApp.libraryStore.books
    val folders: StateFlow<List<FolderEntry>> = docApp.libraryStore.folders
    val sortOrder: StateFlow<BookSortOrder> = docApp.settingsStore.sortOrder

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importErrors = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val importErrors: SharedFlow<Unit> = _importErrors.asSharedFlow()

    private val _folderImportResults = MutableSharedFlow<FolderImportResult>(extraBufferCapacity = 1)
    val folderImportResults: SharedFlow<FolderImportResult> = _folderImportResults.asSharedFlow()

    val readerViewModelStoreOwner: ViewModelStoreOwner = object : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore = ViewModelStore()
    }

    fun clearReader() {
        readerViewModelStoreOwner.viewModelStore.clear()
    }

    fun setSortOrder(order: BookSortOrder) {
        docApp.settingsStore.updateSortOrder(order)
    }

    fun importBook(uri: Uri, folderId: String? = null, onImported: (BookEntry) -> Unit) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val entry = docApp.bookImporter.import(uri, folderId)
                onImported(entry)
            } catch (_: EpubException) {
                _importErrors.tryEmit(Unit)
            } catch (_: Exception) {
                _importErrors.tryEmit(Unit)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun importFolder(treeUri: Uri, targetFolderId: String? = null, onDone: (FolderImportResult) -> Unit = {}) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val result = docApp.bookImporter.importFolder(treeUri, targetFolderId)
                _folderImportResults.tryEmit(result)
                onDone(result)
            } catch (_: Exception) {
                _importErrors.tryEmit(Unit)
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun deleteBook(entry: BookEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            docApp.bookImporter.delete(entry)
        }
    }

    fun markOpened(bookId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.touchOpened(bookId)
        }
    }

    fun markFinished(bookId: String) {
        clearReader()
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.markFinished(bookId)
        }
    }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.createFolder(name)
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.renameFolder(folderId, newName)
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.deleteFolder(folderId)
        }
    }

    fun moveBookToFolder(bookId: String, folderId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.moveBookToFolder(bookId, folderId)
        }
    }

    override fun onCleared() {
        readerViewModelStoreOwner.viewModelStore.clear()
        super.onCleared()
    }
}
