package com.docuon.reader.epub

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterGrouperTest {

    private fun spineOf(vararg paths: String) =
        paths.map { SpineItem(href = it, mediaType = "application/xhtml+xml") }

    @Test
    fun groupsSpineBetweenTocEntries() {
        val spine = spineOf("p0.xhtml", "p1.xhtml", "p2.xhtml", "p3.xhtml", "p4.xhtml")
        val toc = listOf(
            TocEntry("Ch 1", "p0.xhtml", 0),
            TocEntry("Ch 2", "p2.xhtml", 0),
        )
        val chapters = ChapterGrouper.group(spine, toc)
        assertEquals(2, chapters.size)
        assertEquals(Chapter("Ch 1", listOf("p0.xhtml", "p1.xhtml"), 0), chapters[0])
        assertEquals(Chapter("Ch 2", listOf("p2.xhtml", "p3.xhtml", "p4.xhtml"), 0), chapters[1])
    }

    @Test
    fun itemsBeforeFirstTocBecomePrologue() {
        val spine = spineOf("cover.xhtml", "intro.xhtml", "ch1.xhtml", "ch1b.xhtml")
        val toc = listOf(TocEntry("Chương 1", "ch1.xhtml", 0))
        val chapters = ChapterGrouper.group(spine, toc)
        assertEquals(2, chapters.size)
        assertEquals(Chapter("Mở đầu", listOf("cover.xhtml", "intro.xhtml"), 0), chapters[0])
        assertEquals(Chapter("Chương 1", listOf("ch1.xhtml", "ch1b.xhtml"), 0), chapters[1])
    }

    @Test
    fun duplicateTocTargetsKeepFirst() {
        val spine = spineOf("ch1.xhtml", "ch2.xhtml")
        val toc = listOf(
            TocEntry("First", "ch1.xhtml", 0),
            TocEntry("Second", "ch1.xhtml", 1),
            TocEntry("Ch 2", "ch2.xhtml", 0),
        )
        val chapters = ChapterGrouper.group(spine, toc)
        assertEquals(2, chapters.size)
        assertEquals("First", chapters[0].title)
        assertEquals(listOf("ch1.xhtml"), chapters[0].spineItems)
        assertEquals("Ch 2", chapters[1].title)
    }

    @Test
    fun noTocMakesOneChapterPerSpineItem() {
        val spine = spineOf("a.xhtml", "b.xhtml", "c.xhtml")
        val chapters = ChapterGrouper.group(spine, emptyList())
        assertEquals(3, chapters.size)
        assertEquals("Phần 1", chapters[0].title)
        assertEquals("Phần 2", chapters[1].title)
        assertEquals("Phần 3", chapters[2].title)
        assertEquals(listOf("b.xhtml"), chapters[1].spineItems)
    }

    @Test
    fun tocOutOfSpineOrderIsSortedBySpine() {
        val spine = spineOf("a.xhtml", "b.xhtml", "c.xhtml")
        val toc = listOf(
            TocEntry("C", "c.xhtml", 0),
            TocEntry("A", "a.xhtml", 0),
        )
        val chapters = ChapterGrouper.group(spine, toc)
        assertEquals(2, chapters.size)
        assertEquals(Chapter("A", listOf("a.xhtml", "b.xhtml"), 0), chapters[0])
        assertEquals(Chapter("C", listOf("c.xhtml"), 0), chapters[1])
    }
}
