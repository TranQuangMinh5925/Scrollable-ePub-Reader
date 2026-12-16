package com.docuon.reader.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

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
)

class LibraryStore(private val file: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val lock = Any()
    private val _books = MutableStateFlow(load())
    val books: StateFlow<List<BookEntry>> = _books.asStateFlow()

    fun upsert(b: BookEntry) {
        synchronized(lock) {
            val next = (_books.value.filterNot { it.id == b.id } + b)
                .sortedByDescending { it.lastOpenedAt }
            _books.value = next
            persist(next)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val next = _books.value.filterNot { it.id == id }
            _books.value = next
            persist(next)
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
            persist(next)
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
            persist(next)
        }
    }

    private fun load(): List<BookEntry> {
        if (!file.exists() || file.length() == 0L) return emptyList()
        return try {
            val text = file.readText(Charsets.UTF_8)
            json.decodeFromString<List<BookEntry>>(text)
                .sortedByDescending { it.lastOpenedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persist(list: List<BookEntry>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(list), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
