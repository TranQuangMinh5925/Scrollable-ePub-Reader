package com.docuon.reader.data

import java.text.Collator
import java.util.Locale

enum class BookSortOrder {
    RECENT,
    TITLE_ASC,
    TITLE_DESC,
    FILENAME_ASC,
    FILENAME_DESC,
    ADDED_DESC,
    ADDED_ASC,
}

object NaturalSort {
    private val CHUNK_REGEX = Regex("\\d+|\\D+")

    fun compare(a: String, b: String): Int {
        val collator = Collator.getInstance(Locale.forLanguageTag("vi-VN")).apply {
            strength = Collator.SECONDARY
        }
        val chunksA = CHUNK_REGEX.findAll(a).map { it.value }.toList()
        val chunksB = CHUNK_REGEX.findAll(b).map { it.value }.toList()
        val count = minOf(chunksA.size, chunksB.size)

        for (i in 0 until count) {
            val ca = chunksA[i]
            val cb = chunksB[i]
            val cmp = if (ca[0].isDigit() && cb[0].isDigit()) {
                compareNumeric(ca, cb)
            } else {
                collator.compare(ca, cb)
            }
            if (cmp != 0) return cmp
        }
        return chunksA.size.compareTo(chunksB.size)
    }

    private fun compareNumeric(a: String, b: String): Int {
        val trimA = a.trimStart('0')
        val trimB = b.trimStart('0')
        if (trimA.length != trimB.length) {
            return trimA.length.compareTo(trimB.length)
        }
        val valCmp = trimA.compareTo(trimB)
        if (valCmp != 0) return valCmp
        return a.length.compareTo(b.length)
    }

    fun sortBooks(books: List<BookEntry>, order: BookSortOrder): List<BookEntry> = when (order) {
        BookSortOrder.RECENT -> books.sortedWith(
            compareByDescending<BookEntry> { it.lastOpenedAt }
                .thenComparator { x, y -> compare(x.sourceFileName ?: x.title, y.sourceFileName ?: y.title) }
        )
        BookSortOrder.TITLE_ASC -> books.sortedWith { x, y ->
            val t = compare(x.title, y.title)
            if (t != 0) t else compare(x.sourceFileName.orEmpty(), y.sourceFileName.orEmpty())
        }
        BookSortOrder.TITLE_DESC -> books.sortedWith { x, y ->
            val t = compare(y.title, x.title)
            if (t != 0) t else compare(y.sourceFileName.orEmpty(), x.sourceFileName.orEmpty())
        }
        BookSortOrder.FILENAME_ASC -> books.sortedWith { x, y ->
            compare(x.sourceFileName ?: x.title, y.sourceFileName ?: y.title)
        }
        BookSortOrder.FILENAME_DESC -> books.sortedWith { x, y ->
            compare(y.sourceFileName ?: y.title, x.sourceFileName ?: x.title)
        }
        BookSortOrder.ADDED_DESC -> books.sortedWith(
            compareByDescending<BookEntry> { it.addedAt }
                .thenComparator { x, y -> compare(x.sourceFileName ?: x.title, y.sourceFileName ?: y.title) }
        )
        BookSortOrder.ADDED_ASC -> books.sortedWith(
            compareBy<BookEntry> { it.addedAt }
                .thenComparator { x, y -> compare(x.sourceFileName ?: x.title, y.sourceFileName ?: y.title) }
        )
    }

    fun sortFolders(
        folders: List<FolderEntry>,
        books: List<BookEntry>,
        order: BookSortOrder,
    ): List<FolderEntry> {
        val latestOpenedByFolder = books
            .filter { it.folderId != null }
            .groupBy { it.folderId!! }
            .mapValues { (_, list) -> list.maxOf { it.lastOpenedAt } }

        return when (order) {
            BookSortOrder.RECENT -> folders.sortedWith(
                compareByDescending<FolderEntry> { latestOpenedByFolder[it.id] ?: it.createdAt }
                    .thenComparator { x, y -> compare(x.name, y.name) }
            )
            BookSortOrder.TITLE_ASC, BookSortOrder.FILENAME_ASC ->
                folders.sortedWith { x, y -> compare(x.name, y.name) }
            BookSortOrder.TITLE_DESC, BookSortOrder.FILENAME_DESC ->
                folders.sortedWith { x, y -> compare(y.name, x.name) }
            BookSortOrder.ADDED_DESC -> folders.sortedWith(
                compareByDescending<FolderEntry> { it.createdAt }
                    .thenComparator { x, y -> compare(x.name, y.name) }
            )
            BookSortOrder.ADDED_ASC -> folders.sortedWith(
                compareBy<FolderEntry> { it.createdAt }
                    .thenComparator { x, y -> compare(x.name, y.name) }
            )
        }
    }

    fun folderCoverPath(folderId: String, books: List<BookEntry>): String? {
        return books.firstOrNull { book ->
            book.folderId == folderId &&
                book.sourceFileName?.trim()?.equals(DEFAULT_FOLDER_COVER_FILE, ignoreCase = true) == true &&
                !book.coverPath.isNullOrBlank()
        }?.coverPath
    }

    const val DEFAULT_FOLDER_COVER_FILE = "Volume 01.epub"
}
