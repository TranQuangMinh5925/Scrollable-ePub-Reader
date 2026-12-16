package com.docuon.reader.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EpubParserTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun parsesNcx() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("ncx.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("OEBPS/content.opf"),
                "OEBPS/content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Truyện Mẫu</dc:title>
                        <dc:creator>Tác Giả</dc:creator>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="c1" href="Text/c1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c1a" href="Text/c1a.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="Text/c2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx">
                        <itemref idref="c1"/>
                        <itemref idref="c1a"/>
                        <itemref idref="c2"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "OEBPS/toc.ncx" to """
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
                      <navMap>
                        <navPoint id="n1"><navLabel><text>Chương 1</text></navLabel><content src="Text/c1.xhtml"/></navPoint>
                        <navPoint id="n2"><navLabel><text>Chương 2</text></navLabel><content src="Text/c2.xhtml"/></navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent(),
                "OEBPS/Text/c1.xhtml" to "<html><body><p>1</p></body></html>",
                "OEBPS/Text/c1a.xhtml" to "<html><body><p>1a</p></body></html>",
                "OEBPS/Text/c2.xhtml" to "<html><body><p>2</p></body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals("Truyện Mẫu", book.title)
        assertEquals("Tác Giả", book.author)
        assertEquals(2, book.chapters.size)
        assertEquals(listOf("OEBPS/Text/c1.xhtml", "OEBPS/Text/c1a.xhtml"), book.chapters[0].spineItems)
        assertEquals(listOf("OEBPS/Text/c2.xhtml"), book.chapters[1].spineItems)
    }

    @Test
    fun parsesNav() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("nav.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("EPUB/package.opf"),
                "EPUB/package.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>EPUB3 Book</dc:title>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="p1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="p2" href="ch1_sub.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="p1"/>
                        <itemref idref="p2"/>
                      </spine>
                    </package>
                """.trimIndent(),
                "EPUB/nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <nav epub:type="toc">
                          <ol>
                            <li><a href="ch1.xhtml">Phần 1</a>
                              <ol>
                                <li><a href="ch1_sub.xhtml">Mục 1.1</a></li>
                              </ol>
                            </li>
                          </ol>
                        </nav>
                      </body>
                    </html>
                """.trimIndent(),
                "EPUB/ch1.xhtml" to "<html><body>1</body></html>",
                "EPUB/ch1_sub.xhtml" to "<html><body>1.1</body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals(2, book.chapters.size)
        assertEquals(0, book.chapters[0].depth)
        assertEquals(1, book.chapters[1].depth)
        assertEquals("Mục 1.1", book.chapters[1].title)
    }

    @Test
    fun opensRootfileInSubdir() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("subdir.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("deep/nested/book.opf"),
                "deep/nested/book.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Nested</dc:title>
                      </metadata>
                      <manifest>
                        <item id="p1" href="text/p1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="p1"/></spine>
                    </package>
                """.trimIndent(),
                "deep/nested/text/p1.xhtml" to "<html><body>hi</body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals("Nested", book.title)
        assertEquals(listOf("deep/nested/text/p1.xhtml"), book.chapters[0].spineItems)
    }

    @Test
    fun resolvesEncodedAndFragmentHrefs() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("enc.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("OEBPS/content.opf"),
                "OEBPS/content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Encoded</dc:title>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="nav/toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="c1" href="Text/chapter%201.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx"><itemref idref="c1"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/nav/toc.ncx" to """
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
                      <navMap>
                        <navPoint id="n1"><navLabel><text>Ch 1</text></navLabel><content src="../Text/chapter%201.xhtml#top"/></navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent(),
                "OEBPS/Text/chapter 1.xhtml" to "<html><body>ok</body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals(1, book.chapters.size)
        assertEquals("Ch 1", book.chapters[0].title)
        assertEquals(listOf("OEBPS/Text/chapter 1.xhtml"), book.chapters[0].spineItems)
    }

    @Test
    fun findsCoverByMetaAndByProperty() {
        val epub2 = TestEpubBuilder.buildText(
            tmp.newFile("cov2.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("OEBPS/content.opf"),
                "OEBPS/content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Cov2</dc:title>
                        <meta name="cover" content="cover-img"/>
                      </metadata>
                      <manifest>
                        <item id="cover-img" href="Images/c.jpg" media-type="image/jpeg"/>
                        <item id="p1" href="p1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="p1"/></spine>
                    </package>
                """.trimIndent(),
                "OEBPS/Images/c.jpg" to "jpg",
                "OEBPS/p1.xhtml" to "<html><body/></html>",
            )
        )
        assertEquals("OEBPS/Images/c.jpg", EpubParser.parse(epub2).coverPath)

        val epub3 = TestEpubBuilder.buildText(
            tmp.newFile("cov3.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("content.opf"),
                "content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Cov3</dc:title>
                      </metadata>
                      <manifest>
                        <item id="img" href="cover.png" media-type="image/png" properties="cover-image"/>
                        <item id="p1" href="p1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="p1"/></spine>
                    </package>
                """.trimIndent(),
                "cover.png" to "png",
                "p1.xhtml" to "<html><body/></html>",
            )
        )
        assertEquals("cover.png", EpubParser.parse(epub3).coverPath)
    }

    @Test(expected = EpubException::class)
    fun invalidZipThrowsEpubException() {
        val bad = tmp.newFile("bad.epub")
        bad.writeText("not a zip file")
        EpubParser.parse(bad)
    }

    @Test
    fun saoSample() {
        val sao = File("C:/Users/tranq/Downloads/Sword Art Online - LN 01 Aincrad (VI).epub")
        if (!sao.exists()) return
        val book = EpubParser.parse(sao)
        val ch3 = book.chapters.find { it.title == "Chương 3" }
        assertNotNull("Chương 3 not found", ch3)
        assertEquals(5, ch3!!.spineItems.size)
        assertTrue(ch3.spineItems.last().endsWith("chapter003d.xhtml"))

        val art = book.chapters.find { it.title == "Tranh minh họa" }
        assertNotNull("Tranh minh họa not found", art)
        assertEquals(6, art!!.spineItems.size)
    }

    @Test
    fun parsesPrefixedOpfAndNcx() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("prefixed.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("OEBPS/content.opf"),
                "OEBPS/content.opf" to """
                    <opf:package xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                      <opf:metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Prefixed Book</dc:title>
                      </opf:metadata>
                      <opf:manifest>
                        <opf:item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <opf:item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                      </opf:manifest>
                      <opf:spine toc="ncx">
                        <opf:itemref idref="c1"/>
                      </opf:spine>
                    </opf:package>
                """.trimIndent(),
                "OEBPS/toc.ncx" to """
                    <ncx:ncx xmlns:ncx="http://www.daisy.org/z3986/2005/ncx/">
                      <ncx:navMap>
                        <ncx:navPoint id="n1">
                          <ncx:navLabel><ncx:text>Chương 1</ncx:text></ncx:navLabel>
                          <ncx:content src="c1.xhtml"/>
                        </ncx:navPoint>
                      </ncx:navMap>
                    </ncx:ncx>
                """.trimIndent(),
                "OEBPS/c1.xhtml" to "<html><body>ok</body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals("Prefixed Book", book.title)
        assertEquals(1, book.chapters.size)
        assertEquals("Chương 1", book.chapters[0].title)
    }

    @Test
    fun parsesWrappedNavLinks() {
        val file = TestEpubBuilder.buildText(
            tmp.newFile("wrapped_nav.epub"),
            mapOf(
                "META-INF/container.xml" to TestEpubBuilder.containerXml("package.opf"),
                "package.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Nav</dc:title></metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine><itemref idref="c1"/></spine>
                    </package>
                """.trimIndent(),
                "nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body><nav epub:type="toc"><ol><li><span><a href="c1.xhtml">Chương bọc span</a></span></li></ol></nav></body>
                    </html>
                """.trimIndent(),
                "c1.xhtml" to "<html><body>ok</body></html>",
            )
        )
        val book = EpubParser.parse(file)
        assertEquals("Chương bọc span", book.chapters[0].title)
    }
}
