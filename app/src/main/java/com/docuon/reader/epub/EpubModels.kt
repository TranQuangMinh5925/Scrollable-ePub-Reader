package com.docuon.reader.epub

class EpubException(msg: String, cause: Throwable? = null) : Exception(msg, cause)

data class SpineItem(
    val href: String,
    val mediaType: String,
)

data class TocEntry(
    val title: String,
    val href: String,
    val depth: Int,
)

data class Chapter(
    val title: String,
    val spineItems: List<String>,
    val depth: Int,
)

data class EpubBook(
    val title: String,
    val author: String?,
    val coverPath: String?,
    val spine: List<SpineItem>,
    val toc: List<TocEntry>,
    val chapters: List<Chapter>,
)
