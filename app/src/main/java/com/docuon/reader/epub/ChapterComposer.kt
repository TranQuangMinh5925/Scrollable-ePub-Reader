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

enum class ReaderFont(val cssFamily: String) {
    TIMES_NEW_ROMAN("'Times New Roman', 'Tinos', serif"),
    DROID_SERIF("'Droid Serif', 'Tinos', serif"),
}

data class ReaderStyle(
    val fontSizePx: Int = 19,
    val lineHeight: Float = 1.7f,
    val wordSpacingPx: Float = 0f,
    val font: ReaderFont = ReaderFont.TIMES_NEW_ROMAN,
    val theme: ReaderTheme = ReaderTheme.LIGHT,
)

class ChapterComposer(private val zip: ZipFile) {

    fun compose(
        chapter: Chapter,
        style: ReaderStyle,
        nextLabel: String?,
        hasPrev: Boolean = false,
    ): String {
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
        val hasNext = nextLabel != null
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
              <div id="dc-pull-top" class="dc-pull-indicator"></div>
              <div id="dc-content">
                $bodyParts
              </div>
              $nextButtonHtml
              <div id="dc-pull-bottom" class="dc-pull-indicator"></div>
              <script>
              (function() {
                var restoring = false;
                var scrollTimer = null;
                var locked = false;
                var hasPrev = $hasPrev;
                var hasNext = $hasNext;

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
                  if (locked) {
                    if (e.target && e.target.closest && e.target.closest('a, button')) {
                      e.preventDefault();
                      e.stopPropagation();
                    }
                    if (typeof DC !== 'undefined') DC.onTap();
                    return;
                  }
                  if (e.target && e.target.closest && e.target.closest('a, button')) return;
                  var sel = window.getSelection ? window.getSelection().toString() : '';
                  if (sel && sel.length > 0) return;
                  if (typeof DC !== 'undefined') DC.onTap();
                }, true);

                var nextBtn = document.getElementById('dc-next');
                if (nextBtn) {
                  nextBtn.addEventListener('click', function() {
                    if (locked) return;
                    if (typeof DC !== 'undefined') DC.next();
                  });
                }

                // Pull past bottom -> next chapter; pull past top -> previous chapter
                var topInd = document.getElementById('dc-pull-top');
                var botInd = document.getElementById('dc-pull-bottom');
                var pullDir = 0; // -1 = pulling down at top (prev), 1 = pulling up at bottom (next)
                var startY = 0;
                var pullDist = 0;
                var THRESHOLD = 95;

                function clearIndicators() {
                  if (topInd) { topInd.style.height = '0px'; topInd.style.opacity = '0'; topInd.textContent = ''; }
                  if (botInd) { botInd.style.height = '0px'; botInd.style.opacity = '0'; botInd.textContent = ''; }
                  pullDir = 0;
                  pullDist = 0;
                }

                window.addEventListener('touchstart', function(e) {
                  if (e.touches.length !== 1) { clearIndicators(); return; }
                  startY = e.touches[0].clientY;
                  pullDir = 0;
                  pullDist = 0;
                }, { passive: true });

                window.addEventListener('touchmove', function(e) {
                  if (e.touches.length !== 1) { clearIndicators(); return; }
                  var curY = e.touches[0].clientY;
                  var dy = curY - startY;
                  var max = maxScroll();
                  var atTop = window.scrollY <= 2;
                  var atBottom = (window.scrollY >= max - 2);

                  if (hasPrev && atTop && dy > 16) {
                    pullDir = -1;
                    pullDist = dy - 16;
                    var ready = pullDist >= THRESHOLD;
                    if (topInd) {
                      topInd.style.height = Math.min(56, Math.round(pullDist * 0.5)) + 'px';
                      topInd.style.opacity = Math.min(1, pullDist / THRESHOLD).toFixed(2);
                      topInd.textContent = ready ? '↑ Thả ra để về chương trước' : '↓ Kéo thêm để về chương trước';
                    }
                  } else if (hasNext && atBottom && dy < -16) {
                    pullDir = 1;
                    pullDist = -dy - 16;
                    var readyNext = pullDist >= THRESHOLD;
                    if (botInd) {
                      botInd.style.height = Math.min(56, Math.round(pullDist * 0.5)) + 'px';
                      botInd.style.opacity = Math.min(1, pullDist / THRESHOLD).toFixed(2);
                      botInd.textContent = readyNext ? '↓ Thả ra để sang chương sau' : '↑ Kéo thêm để sang chương sau';
                    }
                  } else if (pullDir !== 0) {
                    clearIndicators();
                  }
                }, { passive: true });

                window.addEventListener('touchend', function() {
                  var dir = pullDir;
                  var dist = pullDist;
                  clearIndicators();
                  if (dist >= THRESHOLD && typeof DC !== 'undefined') {
                    if (dir === 1 && hasNext) DC.next();
                    else if (dir === -1 && hasPrev) DC.prev();
                  }
                }, { passive: true });

                window.addEventListener('touchcancel', clearIndicators, { passive: true });

                window.dcSetLocked = function(isLocked) {
                  locked = !!isLocked;
                  document.body.style.userSelect = locked ? 'none' : '';
                  document.body.style.webkitUserSelect = locked ? 'none' : '';
                  if (nextBtn) nextBtn.style.display = locked ? 'none' : '';
                };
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
            val fontFamily = style.font.cssFamily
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
                @font-face {
                  font-family: 'Droid Serif';
                  src: url('$ORIGIN/fonts/DroidSerif-Regular.ttf') format('truetype');
                  font-weight: 400;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Droid Serif';
                  src: url('$ORIGIN/fonts/DroidSerif-Italic.ttf') format('truetype');
                  font-weight: 400;
                  font-style: italic;
                }
                @font-face {
                  font-family: 'Droid Serif';
                  src: url('$ORIGIN/fonts/DroidSerif-Bold.ttf') format('truetype');
                  font-weight: 700;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Droid Serif';
                  src: url('$ORIGIN/fonts/DroidSerif-BoldItalic.ttf') format('truetype');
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
                  font-family: $fontFamily !important;
                  font-size: ${style.fontSizePx}px !important;
                  line-height: ${style.lineHeight} !important;
                  word-spacing: ${style.wordSpacingPx}px !important;
                  padding: 20px 18px 64px 18px !important;
                  box-sizing: border-box !important;
                  word-wrap: break-word !important;
                }
                body * {
                  font-family: $fontFamily !important;
                  line-height: inherit !important;
                  word-spacing: inherit !important;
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
                .dc-pull-indicator {
                  height: 0px;
                  opacity: 0;
                  overflow: hidden;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  font-size: 14px !important;
                  line-height: 1.4 !important;
                  transition: height 0.1s ease-out;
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
