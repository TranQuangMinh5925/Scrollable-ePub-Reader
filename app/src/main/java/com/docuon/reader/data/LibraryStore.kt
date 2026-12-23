package com.docuon.reader.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class FolderEntry(
    val id: String,
    val name: String,
    val createdAt: Long,
)

@Serializable
data class BookEntry(
    val id: String,
    val title: String,
    val author: String?,
    val filePath: String,
    val coverPath: String?,
    val addedAt: Long,
    val lastOpenedAt: Long,
    val chapterIndex: Int = 0,
    val progress: Float = 0f,
    val folderId: String? = null,
    val sourceFileName: String? = null,
)

class LibraryStore(private val file: File) {

    private val foldersFile: File = File(file.parentFile ?: File("."), "${file.nameWithoutExtension}_folders.json")

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val lock = Any()
    private val _books = MutableStateFlow(loadBooks())
    val books: StateFlow<List<BookEntry>> = _books.asStateFlow()

    private val _folders = MutableStateFlow(loadFolders())
    val folders: StateFlow<List<FolderEntry>> = _folders.asStateFlow()

    fun upsert(b: BookEntry) {
        synchronized(lock) {
            val next = (_books.value.filterNot { it.id == b.id } + b)
                .sortedByDescending { it.lastOpenedAt }
            _books.value = next
            persistBooks(next)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val next = _books.value.filterNot { it.id == id }
            _books.value = next
            persistBooks(next)
        }
    }

    fun get(id: String): BookEntry? = _books.value.firstOrNull { it.id == id }

    fun touchOpened(id: String, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val existing = _books.value.firstOrNull { it.id == id } ?: return
            val updated = existing.copy(lastOpenedAt = now)
            val next = (_books.value.filterNot { it.id == id } + updated)
                .sortedByDescending { it.lastOpenedAt }
            _books.value = next
            persistBooks(next)
        }
    }

    fun saveProgress(id: String, chapter: Int, progress: Float) {
        synchronized(lock) {
            val existing = _books.value.firstOrNull { it.id == id } ?: return
            val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
            val updated = existing.copy(
                chapterIndex = chapter.coerceAtLeast(0),
                progress = safeProgress,
            )
            val next = _books.value.map { if (it.id == id) updated else it }
            _books.value = next
            persistBooks(next)
        }
    }

    fun markFinished(id: String) {
        saveProgress(id, chapter = 0, progress = 0f)
    }

    fun createFolder(name: String, now: Long = System.currentTimeMillis()): FolderEntry {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Tên thư mục không được trống" }
        synchronized(lock) {
            val folder = FolderEntry(
                id = UUID.randomUUID().toString(),
                name = trimmed,
                createdAt = now,
            )
            val next = _folders.value + folder
            _folders.value = next
            persistFolders(next)
            return folder
        }
    }

    fun renameFolder(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        synchronized(lock) {
            val next = _folders.value.map { if (it.id == id) it.copy(name = trimmed) else it }
            _folders.value = next
            persistFolders(next)
        }
    }

    fun deleteFolder(id: String) {
        synchronized(lock) {
            val nextFolders = _folders.value.filterNot { it.id == id }
            _folders.value = nextFolders
            persistFolders(nextFolders)

            if (_books.value.any { it.folderId == id }) {
                val nextBooks = _books.value.map {
                    if (it.folderId == id) it.copy(folderId = null) else it
                }
                _books.value = nextBooks
                persistBooks(nextBooks)
            }
        }
    }

    fun moveBookToFolder(bookId: String, folderId: String?) {
        synchronized(lock) {
            val targetFolder = folderId?.takeIf { fid -> _folders.value.any { it.id == fid } }
            val next = _books.value.map {
                if (it.id == bookId) it.copy(folderId = targetFolder) else it
            }
            _books.value = next
            persistBooks(next)
        }
    }

    private fun loadBooks(): List<BookEntry> {
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            val text = file.readText(Charsets.UTF_8)
            json.decodeFromString<List<BookEntry>>(text)
                .sortedByDescending { it.lastOpenedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadFolders(): List<FolderEntry> {
        if (!foldersFile.exists() || foldersFile.length() == 0L) return emptyList()
        return try {
            val text = foldersFile.readText(Charsets.UTF_8)
            json.decodeFromString<List<FolderEntry>>(text)
                .sortedBy { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistBooks(list: List<BookEntry>) = writeAtomically(file, json.encodeToString(list))

    private fun persistFolders(list: List<FolderEntry>) = writeAtomically(foldersFile, json.encodeToString(list))

    private fun writeAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
