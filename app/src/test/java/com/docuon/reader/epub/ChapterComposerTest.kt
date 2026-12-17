package com.docuon.reader.epub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

class ChapterComposerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val defaultStyle = ReaderStyle(fontSizePx = 19, lineHeight = 1.7f, theme = ReaderTheme.LIGHT)

    private fun composeFrom(
        entries: Map<String, String>,
        spineItems: List<String>,
        style: ReaderStyle = defaultStyle,
        nextLabel: String? = "Chương sau",
    ): String {
        val file = TestEpubBuilder.buildText(tmp.newFile(), entries)
        return ZipFile(file).use { zip ->
            ChapterComposer(zip).compose(
                chapter = Chapter("Chương 1", spineItems, 0),
                style = style,
                nextLabel = nextLabel,
            )
        }
    }

    @Test
    fun mergesAllPartsInOrder() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/p1.xhtml" to "<html><body><p>Đoạn một</p></body></html>",
                "OEBPS/Text/p2.xhtml" to "<html><body><p>Đoạn hai</p></body></html>",
                "OEBPS/Text/p3.xhtml" to "<html><body><p>Đoạn ba</p></body></html>",
            ),
            spineItems = listOf("OEBPS/Text/p1.xhtml", "OEBPS/Text/p2.xhtml", "OEBPS/Text/p3.xhtml"),
        )
        val i1 = html.indexOf("Đoạn một")
        val i2 = html.indexOf("Đoạn hai")
        val i3 = html.indexOf("Đoạn ba")
        assertTrue(i1 in 0 until i2 && i2 < i3)
    }

    @Test
    fun rewritesImgSrcRelativeToPart() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/x.xhtml" to """<html><body><img src="../Images/a.jpg"/></body></html>""",
            ),
            spineItems = listOf("OEBPS/Text/x.xhtml"),
        )
        assertTrue(
            "Expected rewritten img src in: $html",
            html.contains("${ChapterComposer.ORIGIN}/book/OEBPS/Images/a.jpg")
        )
    }

    @Test
    fun rewritesSvgImageHref() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/cover.xhtml" to """
                    <html><body>
                      <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">
                        <image width="600" height="800" xlink:href="../Images/cover.jpg"/>
                      </svg>
                    </body></html>
                """.trimIndent(),
            ),
            spineItems = listOf("OEBPS/Text/cover.xhtml"),
        )
        assertTrue(
            "Expected rewritten svg image xlink:href in: $html",
            html.contains("${ChapterComposer.ORIGIN}/book/OEBPS/Images/cover.jpg")
        )
    }

    @Test
    fun keepsFragmentOnLinks() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/toc.xhtml" to """<html><body><a href="ch2.xhtml#sec1">Ch 2</a></body></html>""",
            ),
            spineItems = listOf("OEBPS/Text/toc.xhtml"),
        )
        assertTrue(
            "Expected fragment preserved in: $html",
            html.contains("${ChapterComposer.ORIGIN}/book/OEBPS/Text/ch2.xhtml#sec1")
        )
    }

    @Test
    fun dedupesStylesheets() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/p1.xhtml" to """<html><head><link rel="stylesheet" href="../Styles/s.css"/></head><body><p>1</p></body></html>""",
                "OEBPS/Text/p2.xhtml" to """<html><head><link rel="stylesheet" href="../Styles/s.css"/></head><body><p>2</p></body></html>""",
            ),
            spineItems = listOf("OEBPS/Text/p1.xhtml", "OEBPS/Text/p2.xhtml"),
        )
        val cssUrl = "${ChapterComposer.ORIGIN}/book/OEBPS/Styles/s.css"
        val first = html.indexOf(cssUrl)
        val last = html.lastIndexOf(cssUrl)
        assertTrue("Expected stylesheet link", first >= 0)
        assertTrue("Expected deduped stylesheet link", first == last)
    }

    @Test
    fun composesNonWellFormedXhtml() {
        val html = composeFrom(
            entries = mapOf(
                "OEBPS/Text/bad.xhtml" to "<html><body><p>Xin&nbsp;chào<br>Dòng hai</body></html>",
            ),
            spineItems = listOf("OEBPS/Text/bad.xhtml"),
        )
        assertTrue(html.contains("Xin"))
        assertTrue(html.contains("Dòng hai"))
    }

    @Test
    fun omitsNextButtonOnLastChapter() {
        val htmlWithNext = composeFrom(
            entries = mapOf("p.xhtml" to "<html><body><p>end</p></body></html>"),
            spineItems = listOf("p.xhtml"),
            nextLabel = "Chương sau",
        )
        assertTrue(htmlWithNext.contains("id=\"dc-next\""))

        val htmlLast = composeFrom(
            entries = mapOf("p.xhtml" to "<html><body><p>end</p></body></html>"),
            spineItems = listOf("p.xhtml"),
            nextLabel = null,
        )
        assertFalse(htmlLast.contains("id=\"dc-next\""))
    }

    @Test
    fun styleCssContainsTimesNewRoman() {
        val css = ChapterComposer.styleCss(defaultStyle)
        assertTrue(css.contains("Times New Roman"))
        assertTrue(css.contains("Tinos"))
    }

    @Test
    fun stripsScriptsAndEventHandlersAndEscapesStyle() {
        val html = composeFrom(
            entries = mapOf(
                "p.xhtml" to """
                    <html><head><style>p{color:red}</style><script>DC.next()</script></head>
                    <body>
                      <p onclick="DC.next()">An toàn</p>
                      <script>DC.next();</script>
                      <a href="javascript:DC.next()">link</a>
                    </body></html>
                """.trimIndent(),
            ),
            spineItems = listOf("p.xhtml"),
        )
        assertTrue(html.contains("An toàn"))
        assertFalse(html.contains("onclick="))
        assertFalse(html.contains("javascript:DC.next()"))
        // Our own bridge script has DC.next(), ensure injected <script>DC.next();</script> is stripped
        assertFalse(html.contains("<script>DC.next();</script>"))
    }

    @Test
    fun rendersDirectImageSpineItem() {
        val html = composeFrom(
            entries = mapOf("Images/page01.jpg" to "fakejpg"),
            spineItems = listOf("Images/page01.jpg"),
        )
        assertTrue(html.contains("""<img src="${ChapterComposer.ORIGIN}/book/Images/page01.jpg"/>"""))
        assertFalse(html.contains("fakejpg"))
    }

    @Test
    fun doesNotOverrideSvgImageElementHeight() {
        val css = ChapterComposer.styleCss(defaultStyle)
        assertFalse(css.contains("img, svg, image"))
    }

    @Test
    fun lineHeightAndWordSpacingApplyToAllChildren() {
        val css = ChapterComposer.styleCss(
            ReaderStyle(
                fontSizePx = 20,
                lineHeight = 2.1f,
                wordSpacingPx = 3.5f,
                font = ReaderFont.DROID_SERIF,
                theme = ReaderTheme.SEPIA,
            )
        )
        assertTrue(css.contains("line-height: 2.1 !important;"))
        assertTrue(css.contains("line-height: inherit !important;"))
        assertTrue(css.contains("word-spacing: 3.5px !important;"))
        assertTrue(css.contains("word-spacing: inherit !important;"))
        assertTrue(css.contains("Noto Serif"))
        assertTrue(css.contains("NotoSerif-Regular.ttf"))
        assertTrue(css.contains("margin-bottom: 0.7em !important;"))
        assertTrue(css.contains("position: fixed;"))
    }
}
