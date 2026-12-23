package com.docuon.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun entry(id: String, lastOpenedAt: Long) = BookEntry(
        id = id,
        title = "Sách $id",
        author = "Tác giả",
        filePath = "/books/$id.epub",
        coverPath = null,
        addedAt = 100L,
        lastOpenedAt = lastOpenedAt,
    )

    @Test
    fun persistsAcrossInstances() {
        val file = tmp.newFile("library.json")
        val s1 = LibraryStore(file)
        s1.upsert(entry("a", 10L))
        s1.upsert(entry("b", 20L))

        val s2 = LibraryStore(file)
        assertEquals(listOf("b", "a"), s2.books.value.map { it.id })
    }

    @Test
    fun saveProgressUpdatesOnlyThatBook() {
        val file = tmp.newFile("library.json")
        val store = LibraryStore(file)
        store.upsert(entry("a", 10L))
        store.upsert(entry("b", 20L))

        store.saveProgress("a", chapter = 3, progress = 0.45f)

        val a = store.get("a")!!
        val b = store.get("b")!!
        assertEquals(3, a.chapterIndex)
        assertEquals(0.45f, a.progress, 0.0001f)
        assertEquals(0, b.chapterIndex)
        assertEquals(0f, b.progress, 0.0001f)
    }

    @Test
    fun corruptJsonStartsEmpty() {
        val file = tmp.newFile("library.json")
        file.writeText("{not valid json")
        val store = LibraryStore(file)
        assertTrue(store.books.value.isEmpty())
    }

    @Test
    fun nanProgressDoesNotCrashOrCorrupt() {
        val file = tmp.newFile("library_nan.json")
        val store = LibraryStore(file)
        store.upsert(entry("a", 10L))
        store.saveProgress("a", chapter = 2, progress = Float.NaN)
        val reloaded = LibraryStore(file)
        assertEquals(2, reloaded.get("a")!!.chapterIndex)
        assertEquals(0f, reloaded.get("a")!!.progress, 0.0001f)
    }

    @Test
    fun folderCrudAndBookAssignmentPersist() {
        val file = tmp.newFile("library_folders_test.json")
        val store = LibraryStore(file)
        store.upsert(entry("a", 10L))
        val folder = store.createFolder("Light Novel", now = 100L)
        store.moveBookToFolder("a", folder.id)
        store.renameFolder(folder.id, "LN Nhật")

        val reloaded = LibraryStore(file)
        assertEquals(1, reloaded.folders.value.size)
        assertEquals("LN Nhật", reloaded.folders.value.first().name)
        assertEquals(folder.id, reloaded.get("a")!!.folderId)

        reloaded.deleteFolder(folder.id)
        assertTrue(reloaded.folders.value.isEmpty())
        assertEquals(null, reloaded.get("a")!!.folderId)
    }

    @Test
    fun markFinishedResetsChapterAndProgress() {
        val file = tmp.newFile("library_finish_test.json")
        val store = LibraryStore(file)
        store.upsert(entry("a", 10L))
        store.saveProgress("a", chapter = 12, progress = 0.85f)

        store.markFinished("a")

        val reloaded = LibraryStore(file).get("a")!!
        assertEquals(0, reloaded.chapterIndex)
        assertEquals(0f, reloaded.progress, 0.0001f)
    }

    @Test
    fun naturalSortOrdersVolumeNumbersCorrectly() {
        val list = listOf(
            entry("10", 10L).copy(title = "SAO Tập 10", addedAt = 1L),
            entry("2", 20L).copy(title = "SAO Tập 2", addedAt = 3L),
            entry("1", 30L).copy(title = "SAO Tập 1", addedAt = 2L),
        )
        assertEquals(
            listOf("SAO Tập 1", "SAO Tập 2", "SAO Tập 10"),
            NaturalSort.sortBooks(list, BookSortOrder.TITLE_ASC).map { it.title },
        )
        assertEquals(
            listOf("SAO Tập 10", "SAO Tập 2", "SAO Tập 1"),
            NaturalSort.sortBooks(list, BookSortOrder.TITLE_DESC).map { it.title },
        )
        assertEquals(
            listOf("SAO Tập 2", "SAO Tập 1", "SAO Tập 10"),
            NaturalSort.sortBooks(list, BookSortOrder.ADDED_DESC).map { it.title },
        )
    }

    @Test
    fun sortsFoldersAndBooksByFilenameAndFindsVolume01Cover() {
        val f1 = FolderEntry("f1", "Bộ 10", createdAt = 100L)
        val f2 = FolderEntry("f2", "Bộ 2", createdAt = 200L)
        val books = listOf(
            entry("b2", 10L).copy(title = "Fairy Dance", folderId = "f1", sourceFileName = "Volume 02.epub", coverPath = "/c/2.jpg"),
            entry("b1", 5L).copy(title = "Aincrad", folderId = "f1", sourceFileName = "Volume 01.epub", coverPath = "/c/1.jpg"),
            entry("b3", 50L).copy(title = "Other", folderId = "f2", sourceFileName = "Chapter 1.epub", coverPath = "/c/3.jpg"),
        )

        assertEquals(
            listOf("f2", "f1"),
            NaturalSort.sortFolders(listOf(f1, f2), books, BookSortOrder.TITLE_ASC).map { it.id },
        )
        assertEquals(
            listOf("f2", "f1"),
            NaturalSort.sortFolders(listOf(f1, f2), books, BookSortOrder.RECENT).map { it.id },
        )
        assertEquals(
            listOf("Volume 01.epub", "Volume 02.epub"),
            NaturalSort.sortBooks(books.filter { it.folderId == "f1" }, BookSortOrder.FILENAME_ASC).map { it.sourceFileName },
        )
        assertEquals("/c/1.jpg", NaturalSort.folderCoverPath("f1", books))
        assertEquals(null, NaturalSort.folderCoverPath("f2", books))
    }
}
