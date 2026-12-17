package com.docuon.reader.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.docuon.reader.DocCuonApp
import com.docuon.reader.R
import com.docuon.reader.epub.Chapter
import com.docuon.reader.epub.ChapterComposer
import com.docuon.reader.epub.EpubBook
import com.docuon.reader.epub.EpubParser
import com.docuon.reader.epub.PathUtil
import com.docuon.reader.epub.ReaderStyle
import com.docuon.reader.reader.BookResourceServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class ReaderState(
    val title: String = "",
    val chapters: List<Chapter> = emptyList(),
    val index: Int = 0,
    val html: String? = null,
    val loadId: Long = 0L,
    val restoreProgress: Float = 0f,
    val restoreFragment: String? = null,
    val error: String? = null,
)

class ReaderViewModel(
    app: Application,
    private val bookId: String,
) : AndroidViewModel(app) {

    private val docApp = app as DocCuonApp
    val style: StateFlow<ReaderStyle> = docApp.settingsStore.style

    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    @Volatile
    var resourceServer: BookResourceServer? = null
        private set

    private var zipFile: ZipFile? = null
    private var composer: ChapterComposer? = null
    private var parsedBook: EpubBook? = null
    private var loadJob: Job? = null
    private var saveProgressJob: Job? = null
    @Volatile
    private var currentProgress: Float = 0f
    @Volatile
    private var isLoadingChapter: Boolean = false

    init {
        openBook()
    }

    fun latestProgress(): Float = currentProgress

    private fun openBook() {
        viewModelScope.launch {
            val entry = docApp.libraryStore.get(bookId)
            if (entry == null) {
                _state.value = ReaderState(error = docApp.getString(R.string.open_book_error))
                return@launch
            }
            val file = File(entry.filePath)
            if (!file.exists()) {
                _state.value = ReaderState(error = docApp.getString(R.string.open_book_error))
                return@launch
            }

            try {
                val (book, zip) = withContext(Dispatchers.IO) {
                    val b = EpubParser.parse(file)
                    val z = ZipFile(file)
                    b to z
                }
                parsedBook = book
                zipFile = zip
                composer = ChapterComposer(zip)
                resourceServer = BookResourceServer(zip, docApp.assets)

                val safeIndex = entry.chapterIndex.coerceIn(0, (book.chapters.size - 1).coerceAtLeast(0))
                currentProgress = entry.progress
                _state.value = ReaderState(
                    title = book.title,
                    chapters = book.chapters,
                    index = safeIndex,
                    restoreProgress = entry.progress,
                )
                loadChapter(safeIndex, entry.progress, null)
            } catch (_: Exception) {
                _state.value = ReaderState(error = docApp.getString(R.string.open_book_error))
            }
        }
    }

    fun goTo(chapter: Int, progress: Float = 0f, fragment: String? = null) {
        val chapters = parsedBook?.chapters ?: return
        if (chapters.isEmpty()) return
        val clamped = chapter.coerceIn(0, chapters.lastIndex)
        saveProgressJob?.cancel()
        currentProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        _state.value = _state.value.copy(
            index = clamped,
            restoreProgress = currentProgress,
            restoreFragment = fragment,
        )
        viewModelScope.launch(Dispatchers.IO) {
            docApp.libraryStore.saveProgress(bookId, clamped, currentProgress)
        }
        loadChapter(clamped, currentProgress, fragment)
    }

    fun next() {
        val current = _state.value
        if (current.index + 1 < current.chapters.size) {
            goTo(current.index + 1, 0f)
        }
    }

    fun prev(atEnd: Boolean = false) {
        val current = _state.value
        if (current.index > 0) {
            goTo(current.index - 1, if (atEnd) 1f else 0f)
        }
    }

    fun onScroll(fraction: Float) {
        if (isLoadingChapter || !fraction.isFinite()) return
        val clamped = fraction.coerceIn(0f, 1f)
        currentProgress = clamped
        val chapterIdx = _state.value.index
        saveProgressJob?.cancel()
        saveProgressJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1000L)
            docApp.libraryStore.saveProgress(bookId, chapterIdx, clamped)
        }
    }

    fun updateStyle(newStyle: ReaderStyle) {
        docApp.settingsStore.update(newStyle)
    }

    fun linkToChapter(zipPath: String): Int? {
        val normalized = PathUtil.normalize(zipPath)
        val chapters = parsedBook?.chapters ?: return null
        return chapters.indexOfFirst { chapter ->
            chapter.spineItems.any { PathUtil.normalize(it) == normalized }
        }.takeIf { it >= 0 }
    }

    private fun loadChapter(index: Int, restoreProgress: Float, restoreFragment: String?) {
        val book = parsedBook ?: return
        val chapter = book.chapters.getOrNull(index) ?: return
        val comp = composer ?: return
        val nextLabel = if (index + 1 < book.chapters.size) {
            docApp.getString(R.string.next_chapter)
        } else {
            null
        }
        val currentStyle = style.value

        loadJob?.cancel()
        isLoadingChapter = true
        loadJob = viewModelScope.launch {
            try {
                val html = withContext(Dispatchers.IO) {
                    comp.compose(chapter, currentStyle, nextLabel, hasPrev = index > 0)
                }
                val prev = _state.value
                _state.value = prev.copy(
                    index = index,
                    html = html,
                    loadId = prev.loadId + 1L,
                    restoreProgress = restoreProgress,
                    restoreFragment = restoreFragment,
                    error = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = _state.value.copy(
                    error = docApp.getString(R.string.open_book_error),
                )
            } finally {
                isLoadingChapter = false
            }
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        saveProgressJob?.cancel()
        val shouldSave = parsedBook != null
        val chapterIdx = _state.value.index
        val progressToSave = currentProgress
        val zipToClose = zipFile
        zipFile = null
        resourceServer = null
        composer = null

        cleanupScope.launch {
            if (shouldSave) {
                docApp.libraryStore.saveProgress(bookId, chapterIdx, progressToSave)
            }
            if (zipToClose != null) {
                synchronized(zipToClose) {
                    try {
                        zipToClose.close()
                    } catch (_: Exception) {
                    }
                }
            }
        }
        super.onCleared()
    }

    class Factory(
        private val app: Application,
        private val bookId: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(app, bookId) as T
        }
    }

    companion object {
        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
