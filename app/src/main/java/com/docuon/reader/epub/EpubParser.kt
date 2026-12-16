package com.docuon.reader.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

object EpubParser {

    fun parse(file: File): EpubBook {
        if (!file.exists() || !file.isFile) {
            throw EpubException("File EPUB không tồn tại: ${file.name}")
        }
        val zip = try {
            ZipFile(file)
        } catch (e: Exception) {
            throw EpubException("File không phải định dạng EPUB hợp lệ", e)
        }

        return zip.use { z ->
            val containerXml = readEntryText(z, "META-INF/container.xml")
                ?: throw EpubException("Thiếu META-INF/container.xml")
            val containerDoc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val opfPath = containerDoc.allElements
                .firstOrNull { it.localName() == "rootfile" && it.hasAttr("full-path") }
                ?.attr("full-path")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { PathUtil.normalize(PathUtil.decodePercent(it)) }
                ?: throw EpubException("Không tìm thấy đường dẫn OPF trong container.xml")

            val opfXml = readEntryText(z, opfPath)
                ?: throw EpubException("Không tìm thấy file OPF: $opfPath")
            val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())

            val metadataEl = opfDoc.allElements.firstOrNull { it.localName() == "metadata" }
            val title = metadataEl?.children()
                ?.firstOrNull { it.localName() == "title" }
                ?.text()?.trim()?.takeIf { it.isNotEmpty() }
                ?: file.nameWithoutExtension
            val author = metadataEl?.children()
                ?.firstOrNull { it.localName() == "creator" }
                ?.text()?.trim()?.takeIf { it.isNotEmpty() }

            data class ManifestItem(
                val id: String,
                val href: String,
                val mediaType: String,
                val properties: Set<String>,
            )

            val manifest = linkedMapOf<String, ManifestItem>()
            val manifestEl = opfDoc.allElements.firstOrNull { it.localName() == "manifest" }
            for (el in manifestEl?.children().orEmpty().filter { it.localName() == "item" }) {
                val id = el.attr("id").trim()
                val rawHref = el.attr("href").trim()
                if (id.isEmpty() || rawHref.isEmpty()) continue
                val resolved = PathUtil.resolve(opfPath, rawHref)
                val props = el.attr("properties").split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()
                manifest[id] = ManifestItem(
                    id = id,
                    href = resolved,
                    mediaType = el.attr("media-type").trim(),
                    properties = props,
                )
            }

            val spineEl = opfDoc.allElements.firstOrNull { it.localName() == "spine" }
                ?: throw EpubException("Thiếu thẻ spine trong OPF")
            val spine = mutableListOf<SpineItem>()
            for (ref in spineEl.children().filter { it.localName() == "itemref" }) {
                val idref = ref.attr("idref").trim()
                val item = manifest[idref] ?: continue
                spine += SpineItem(href = item.href, mediaType = item.mediaType)
            }
            if (spine.isEmpty()) {
                throw EpubException("Sách không có nội dung trong spine")
            }

            // Cover detection: EPUB3 properties="cover-image" or EPUB2 <meta name="cover" content="id">
            val coverByProp = manifest.values.firstOrNull { "cover-image" in it.properties }?.href
            val coverMetaId = metadataEl?.children()
                ?.firstOrNull { it.localName() == "meta" && it.attr("name").equals("cover", ignoreCase = true) }
                ?.attr("content")?.trim()
            val coverByMeta = coverMetaId?.let { id ->
                manifest[id]?.href ?: manifest.values.firstOrNull { it.href.endsWith(id) }?.href
            }
            val coverPath = (coverByProp ?: coverByMeta)?.takeIf { z.getEntry(it) != null }

            // TOC: prefer EPUB3 nav, fallback to EPUB2 NCX
            val navItem = manifest.values.firstOrNull { "nav" in it.properties }
            val ncxId = spineEl.attr("toc").trim()
            val ncxItem = manifest[ncxId]
                ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }

            val toc = buildList {
                if (navItem != null) {
                    val navText = readEntryText(z, navItem.href)
                    if (navText != null) {
                        addAll(parseNav(navText, navItem.href))
                    }
                }
                if (isEmpty() && ncxItem != null) {
                    val ncxText = readEntryText(z, ncxItem.href)
                    if (ncxText != null) {
                        addAll(parseNcx(ncxText, ncxItem.href))
                    }
                }
            }

            val chapters = ChapterGrouper.group(spine, toc)
            EpubBook(
                title = title,
                author = author,
                coverPath = coverPath,
                spine = spine,
                toc = toc,
                chapters = chapters,
            )
        }
    }

    private fun parseNav(navContent: String, navPath: String): List<TocEntry> {
        val doc = Jsoup.parse(navContent, "", Parser.htmlParser())
        val tocNav = doc.select("nav").firstOrNull { nav ->
            nav.attr("epub:type").split(Regex("\\s+")).any { it.equals("toc", ignoreCase = true) } ||
                nav.attr("role").equals("doc-toc", ignoreCase = true)
        } ?: doc.selectFirst("nav") ?: return emptyList()

        val rootOl = tocNav.selectFirst("ol") ?: return emptyList()
        val result = mutableListOf<TocEntry>()
        fun walk(ol: Element, depth: Int) {
            for (li in ol.children().filter { it.tagName().equals("li", ignoreCase = true) }) {
                val anchor = li.select("a").firstOrNull { a ->
                    a.parents().takeWhile { it != li }.none { it.tagName().equals("ol", ignoreCase = true) }
                }
                if (anchor != null) {
                    val href = anchor.attr("href").trim()
                    val title = anchor.text().trim()
                    if (href.isNotEmpty() && title.isNotEmpty()) {
                        result += TocEntry(
                            title = title,
                            href = PathUtil.resolve(navPath, href),
                            depth = depth,
                        )
                    }
                }
                val nestedOl = li.children().firstOrNull { it.tagName().equals("ol", ignoreCase = true) }
                if (nestedOl != null) {
                    walk(nestedOl, depth + 1)
                }
            }
        }
        walk(rootOl, 0)
        return result
    }

    private fun parseNcx(ncxContent: String, ncxPath: String): List<TocEntry> {
        val doc = Jsoup.parse(ncxContent, "", Parser.xmlParser())
        val navMap = doc.allElements.firstOrNull { it.localName() == "navmap" } ?: return emptyList()
        val result = mutableListOf<TocEntry>()
        fun walk(parent: Element, depth: Int) {
            for (point in parent.children().filter { it.localName() == "navpoint" }) {
                val label = point.children()
                    .firstOrNull { it.localName() == "navlabel" }
                    ?.children()?.firstOrNull { it.localName() == "text" }
                    ?.text()?.trim().orEmpty()
                val src = point.children()
                    .firstOrNull { it.localName() == "content" }
                    ?.attr("src")?.trim().orEmpty()
                if (label.isNotEmpty() && src.isNotEmpty()) {
                    result += TocEntry(
                        title = label,
                        href = PathUtil.resolve(ncxPath, src),
                        depth = depth,
                    )
                }
                walk(point, depth + 1)
            }
        }
        walk(navMap, 0)
        return result
    }

    private fun Element.localName(): String = tagName().substringAfter(':').lowercase()

    private fun readEntryText(zip: ZipFile, path: String): String? {
        val entry = zip.getEntry(path) ?: return null
        return zip.getInputStream(entry).use { it.bufferedReader(Charsets.UTF_8).readText() }
    }
}
