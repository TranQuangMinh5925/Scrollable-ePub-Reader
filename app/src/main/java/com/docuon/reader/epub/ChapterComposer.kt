package com.docuon.reader.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.util.zip.ZipFile

enum class ReaderTheme(val bg: String, val fg: String) {
    LIGHT("#FFFFFF", "#1A1A1A"),
    SEPIA("#F4ECD8", "#3B2F1E"),
    DARK("#121212", "#D0D0D0"),
}

data class ReaderStyle(
    val fontSizePx: Int = 19,
    val lineHeight: Float = 1.7f,
    val theme: ReaderTheme = ReaderTheme.LIGHT,
)

class ChapterComposer(private val zip: ZipFile) {

    fun compose(chapter: Chapter, style: ReaderStyle, nextLabel: String?): String {
        val stylesheetUrls = linkedSetOf<String>()
        val inlineStyles = mutableListOf<String>()
        val bodyParts = StringBuilder()

        for (partPath in chapter.spineItems) {
            if (isImagePath(partPath)) {
                val imgUrl = escapeAttr(toBookUrl(partPath, null))
                bodyParts.append("""<div class="dc-part"><img src="$imgUrl"/></div>""")
                bodyParts.append('\n')
                continue
            }

            val raw = synchronized(zip) {
                val entry = zip.getEntry(partPath) ?: return@synchronized null
                zip.getInputStream(entry).use { it.bufferedReader(Charsets.UTF_8).readText() }
            } ?: continue
            val doc = Jsoup.parse(raw, "", Parser.htmlParser())

            for (link in doc.select("link[rel~=stylesheet][href]")) {
                val href = link.attr("href").trim()
                if (href.isNotEmpty() && !isExternalOrSpecial(href)) {
                    val resolved = PathUtil.resolve(partPath, href)
                    stylesheetUrls += toBookUrl(resolved, null)
                }
            }
            for (styleEl in doc.select("style")) {
                val css = styleEl.data()
                if (css.isNotBlank()) {
                    inlineStyles += css.replace(Regex("</style", RegexOption.IGNORE_CASE), "<\\/style")
                }
            }

            val body = doc.body()
            sanitizeBody(body)
            rewriteUrls(body, partPath)
            bodyParts.append("<div class=\"dc-part\">")
            bodyParts.append(body.html())
            bodyParts.append("</div>\n")
        }

        val headLinks = stylesheetUrls.joinToString("\n") { url ->
            """<link rel="stylesheet" type="text/css" href="${escapeAttr(url)}"/>"""
        }
        val headInlineStyles = inlineStyles.joinToString("\n") { css ->
            "<style>$css</style>"
        }
        val nextButtonHtml = if (nextLabel != null) {
            """<div class="dc-next-wrap"><button id="dc-next" type="button">${escapeHtml(nextLabel)}</button></div>"""
        } else {
            ""
        }

        return """
            <!DOCTYPE html>
            <html lang="vi">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0"/>
              $headLinks
              $headInlineStyles
              <style id="dc-style">${styleCss(style)}</style>
            </head>
            <body>
              <div id="dc-content">
                $bodyParts
              </div>
              $nextButtonHtml
              <script>
              (function() {
                var restoring = false;
                var scrollTimer = null;
                function maxScroll() {
                  return Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
                }
                function reportScroll() {
                  if (restoring || typeof DC === 'undefined') return;
                  var max = maxScroll();
                  var frac = max > 0 ? Math.min(1, Math.max(0, window.scrollY / max)) : 0;
                  DC.onScroll(frac);
                }
                window.addEventListener('scroll', function() {
                  if (restoring) return;
                  if (scrollTimer) return;
                  scrollTimer = setTimeout(function() {
                    scrollTimer = null;
                    reportScroll();
                  }, 300);
                }, { passive: true });
                document.addEventListener('click', function(e) {
                  if (e.target && e.target.closest && e.target.closest('a, button')) return;
                  var sel = window.getSelection ? window.getSelection().toString() : '';
                  if (sel && sel.length > 0) return;
                  if (typeof DC !== 'undefined') DC.onTap();
                });
                var nextBtn = document.getElementById('dc-next');
                if (nextBtn) {
                  nextBtn.addEventListener('click', function() {
                    if (typeof DC !== 'undefined') DC.next();
                  });
                }
                window.dcRestore = function(frac) {
                  if (!frac || frac <= 0) return;
                  restoring = true;
                  var apply = function() {
                    var max = maxScroll();
                    if (max > 0) window.scrollTo(0, Math.round(max * frac));
                  };
                  apply();
                  setTimeout(function() { apply(); restoring = false; }, 120);
                };
                window.dcScrollToFragment = function(id) {
                  if (!id) return;
                  var target = document.getElementById(id) || document.getElementsByName(id)[0];
                  if (target && target.scrollIntoView) target.scrollIntoView();
                };
                window.dcSetStyle = function(css) {
                  var el = document.getElementById('dc-style');
                  if (el) el.textContent = css;
                };
              })();
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun sanitizeBody(body: Element) {
        body.select("script, iframe, object, embed").remove()
        for (el in body.allElements) {
            val attrsToRemove = mutableListOf<String>()
            for (attr in el.attributes()) {
                val key = attr.key.lowercase()
                val value = attr.value.trim().lowercase()
                if (key.startsWith("on") || value.startsWith("javascript:")) {
                    attrsToRemove += attr.key
                }
            }
            for (key in attrsToRemove) {
                el.removeAttr(key)
            }
        }
    }

    private fun rewriteUrls(root: Element, partPath: String) {
        val attrs = listOf("src", "href", "xlink:href", "poster")
        for (el in root.allElements) {
            for (attr in attrs) {
                if (!el.hasAttr(attr)) continue
                val raw = el.attr(attr).trim()
                if (raw.isEmpty() || raw.startsWith("#") || isExternalOrSpecial(raw)) continue
                val (pathOnly, fragment) = PathUtil.splitFragment(raw)
                val resolved = PathUtil.resolve(partPath, pathOnly)
                val keepFragment = if (attr == "href" || attr == "xlink:href") fragment else null
                el.attr(attr, toBookUrl(resolved, keepFragment))
            }
        }
    }

    private fun isImagePath(path: String): Boolean {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg", "png", "gif", "webp", "svg" -> true
            else -> false
        }
    }

    private fun isExternalOrSpecial(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("data:") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("tel:")
    }

    private fun toBookUrl(zipPath: String, fragment: String?): String {
        val encodedPath = zipPath.split('/').joinToString("/") { seg ->
            seg.replace("%", "%25")
                .replace(" ", "%20")
                .replace("#", "%23")
                .replace("?", "%3F")
        }
        return if (fragment != null) {
            "$ORIGIN/book/$encodedPath#$fragment"
        } else {
            "$ORIGIN/book/$encodedPath"
        }
    }

    private fun escapeAttr(s: String): String =
        s.replace("&", "&amp;").replace("\"", "&quot;")

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    companion object {
        const val ORIGIN = "https://appassets.androidplatform.net"

        fun styleCss(style: ReaderStyle): String {
            val btnBg = when (style.theme) {
                ReaderTheme.LIGHT -> "#EFEFEF"
                ReaderTheme.SEPIA -> "#E6D9BE"
                ReaderTheme.DARK -> "#242424"
            }
            val btnBorder = when (style.theme) {
                ReaderTheme.LIGHT -> "#CCCCCC"
                ReaderTheme.SEPIA -> "#C9B896"
                ReaderTheme.DARK -> "#3E3E3E"
            }
            return """
                @font-face {
                  font-family: 'Tinos';
                  src: url('$ORIGIN/fonts/Tinos-Regular.ttf') format('truetype');
                  font-weight: 400;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Tinos';
                  src: url('$ORIGIN/fonts/Tinos-Italic.ttf') format('truetype');
                  font-weight: 400;
                  font-style: italic;
                }
                @font-face {
                  font-family: 'Tinos';
                  src: url('$ORIGIN/fonts/Tinos-Bold.ttf') format('truetype');
                  font-weight: 700;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Tinos';
                  src: url('$ORIGIN/fonts/Tinos-BoldItalic.ttf') format('truetype');
                  font-weight: 700;
                  font-style: italic;
                }
                html, body {
                  background-color: ${style.theme.bg} !important;
                  color: ${style.theme.fg} !important;
                  margin: 0 !important;
                  padding: 0 !important;
                  overflow-x: hidden !important;
                }
                body {
                  font-family: 'Times New Roman', 'Tinos', serif !important;
                  font-size: ${style.fontSizePx}px !important;
                  line-height: ${style.lineHeight} !important;
                  padding: 20px 18px 64px 18px !important;
                  box-sizing: border-box !important;
                  word-wrap: break-word !important;
                }
                body * {
                  font-family: 'Times New Roman', 'Tinos', serif !important;
                  color: inherit !important;
                  background-color: transparent !important;
                  max-width: 100% !important;
                  box-sizing: border-box !important;
                }
                .dc-part {
                  margin: 0;
                  padding: 0;
                }
                img, svg {
                  max-width: 100% !important;
                  height: auto !important;
                  display: block;
                  margin: 12px auto;
                }
                .dc-next-wrap {
                  margin-top: 36px;
                  text-align: center;
                }
                #dc-next {
                  background-color: $btnBg !important;
                  color: ${style.theme.fg} !important;
                  border: 1px solid $btnBorder !important;
                  border-radius: 10px;
                  padding: 14px 28px;
                  font-size: 16px !important;
                  font-weight: 700;
                  width: 100%;
                  max-width: 320px;
                  cursor: pointer;
                }
            """.trimIndent()
        }
    }
}
