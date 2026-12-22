package com.docuon.reader.data

import java.text.Collator
import java.util.Locale

enum class BookSortOrder {
    RECENT,
    TITLE_ASC,
    TITLE_DESC,
    ADDED_DESC,
    ADDED_ASC,
}

object NaturalSort {
    private val CHUNK_REGEX = Regex("\\d+|\\D+")

    fun compare(a: String, b: String): Int {
        val collator = Collator.getInstance(Locale.forLanguageTag("vi-VN")).apply {
            strength = Collator.PRIMARY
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
        BookSortOrder.RECENT -> books.sortedByDescending { it.lastOpenedAt }
        BookSortOrder.TITLE_ASC -> books.sortedWith { x, y -> compare(x.title, y.title) }
        BookSortOrder.TITLE_DESC -> books.sortedWith { x, y -> compare(y.title, x.title) }
        BookSortOrder.ADDED_DESC -> books.sortedByDescending { it.addedAt }
        BookSortOrder.ADDED_ASC -> books.sortedBy { it.addedAt }
    }
}
