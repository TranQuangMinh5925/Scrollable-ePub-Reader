package com.docuon.reader.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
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
    // Noto Serif is Google's official Droid Serif successor with full native Vietnamese glyphs
    DROID_SERIF("'Noto Serif', 'Droid Serif', serif"),
}

data class ReaderStyle(
    val fontSizePx: Int = 19,
    val lineHeight: Float = 1.7f,
    val wordSpacingPx: Float = 0f,
    val font: ReaderFont = ReaderFont.TIMES_NEW_ROMAN,
    val theme: ReaderTheme = ReaderTheme.LIGHT,
    val justifyText: Boolean = false,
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
            val doc = parsePartDocument(raw)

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

            val body = doc.selectFirst("body") ?: doc.body()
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
                // Uses position:fixed indicators so documentElement.scrollHeight never changes during pull.
                var topInd = document.getElementById('dc-pull-top');
                var botInd = document.getElementById('dc-pull-bottom');
                var pullDir = 0; // -1 = pulling down at top (prev), 1 = pulling up at bottom (next)
                var anchorY = null;
                var pullDist = 0;
                var THRESHOLD = 85;
                var DEADZONE = 18;

                function hideIndicators() {
                  if (topInd) {
                    topInd.style.opacity = '0';
                    topInd.style.transform = 'translateX(-50%) translateY(-16px)';
                  }
                  if (botInd) {
                    botInd.style.opacity = '0';
                    botInd.style.transform = 'translateX(-50%) translateY(16px)';
                  }
                  pullDir = 0;
                  anchorY = null;
                  pullDist = 0;
                }

                window.addEventListener('touchstart', function(e) {
                  hideIndicators();
                  if (e.touches.length !== 1) return;
                  var max = maxScroll();
                  if (window.scrollY <= 2 || window.scrollY >= max - 2) {
                    anchorY = e.touches[0].clientY;
                  }
                }, { passive: true });

                window.addEventListener('touchmove', function(e) {
                  if (e.touches.length !== 1) { hideIndicators(); return; }
                  var curY = e.touches[0].clientY;
                  var max = maxScroll();
                  var atTop = window.scrollY <= 2;
                  var atBottom = window.scrollY >= max - 2;

                  if (!atTop && !atBottom) {
                    if (pullDir !== 0 && window.scrollY > 10 && window.scrollY < max - 10) {
                      hideIndicators();
                    } else if (pullDir === 0) {
                      anchorY = null;
                    }
                    return;
                  }

                  if (anchorY === null) {
                    anchorY = curY;
                    return;
                  }

                  var dy = curY - anchorY;

                  if (hasPrev && atTop && dy > DEADZONE) {
                    pullDir = -1;
                    pullDist = dy - DEADZONE;
                    var progress = Math.min(1, pullDist / THRESHOLD);
                    var ready = pullDist >= THRESHOLD;
                    if (topInd) {
                      topInd.style.opacity = progress.toFixed(2);
                      topInd.style.transform = 'translateX(-50%) translateY(' + Math.round(-16 + progress * 16) + 'px)';
                      topInd.textContent = ready ? '↑ Thả ra để về chương trước' : '↓ Kéo thêm để về chương trước';
                    }
                    if (botInd) botInd.style.opacity = '0';
                  } else if (hasNext && atBottom && dy < -DEADZONE) {
                    pullDir = 1;
                    pullDist = -dy - DEADZONE;
                    var progressNext = Math.min(1, pullDist / THRESHOLD);
                    var readyNext = pullDist >= THRESHOLD;
                    if (botInd) {
                      botInd.style.opacity = progressNext.toFixed(2);
                      botInd.style.transform = 'translateX(-50%) translateY(' + Math.round(16 - progressNext * 16) + 'px)';
                      botInd.textContent = readyNext ? '↓ Thả ra để sang chương sau' : '↑ Kéo thêm để sang chương sau';
                    }
                    if (topInd) topInd.style.opacity = '0';
                  } else if (pullDir !== 0) {
                    if ((pullDir === -1 && dy <= 4) || (pullDir === 1 && dy >= -4)) {
                      hideIndicators();
                    }
                  }
                }, { passive: true });

                window.addEventListener('touchend', function() {
                  var dir = pullDir;
                  var dist = pullDist;
                  hideIndicators();
                  if (dist >= THRESHOLD && typeof DC !== 'undefined') {
                    if (dir === 1 && hasNext) DC.next();
                    else if (dir === -1 && hasPrev) DC.prev();
                  }
                }, { passive: true });

                window.addEventListener('touchcancel', hideIndicators, { passive: true });

                window.dcSetLocked = function(isLocked) {
                  locked = !!isLocked;
                  document.body.style.userSelect = locked ? 'none' : '';
                  document.body.style.webkitUserSelect = locked ? 'none' : '';
                  if (nextBtn) nextBtn.style.display = locked ? 'none' : '';
                };
                var restoreToken = 0;
                window.addEventListener('touchstart', function() {
                  restoreToken += 1;
                  restoring = false;
                }, { passive: true });

                window.dcRestore = function(frac) {
                  restoreToken += 1;
                  var token = restoreToken;
                  var targetFrac = (typeof frac === 'number' && isFinite(frac)) ? Math.min(1, Math.max(0, frac)) : 0;
                  if (targetFrac <= 0) {
                    restoring = true;
                    window.scrollTo(0, 0);
                    requestAnimationFrame(function() {
                      if (token === restoreToken) window.scrollTo(0, 0);
                      restoring = false;
                    });
                    return;
                  }
                  restoring = true;
                  var apply = function() {
                    if (token !== restoreToken) return;
                    var max = maxScroll();
                    if (targetFrac >= 0.999) {
                      window.scrollTo(0, max);
                    } else if (max > 0) {
                      window.scrollTo(0, Math.round(max * targetFrac));
                    }
                  };
                  apply();
                  requestAnimationFrame(apply);
                  setTimeout(apply, 100);
                  setTimeout(apply, 280);
                  if (targetFrac >= 0.999) {
                    var imgs = document.querySelectorAll('img');
                    for (var i = 0; i < imgs.length; i++) {
                      if (!imgs[i].complete) {
                        imgs[i].addEventListener('load', apply, { once: true });
                      }
                    }
                    setTimeout(function() {
                      apply();
                      if (token === restoreToken) restoring = false;
                    }, 550);
                  } else {
                    setTimeout(function() {
                      if (token === restoreToken) restoring = false;
                    }, 300);
                  }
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

    /**
     * EPUB spine documents are usually XHTML (XML) and may use self-closing non-void tags such as
     * `<h1 class="preface-title"/>` or `<a id="page-1"/>`. HTML5's parser treats those as unclosed
     * start tags, wrapping all following paragraphs inside `<h1>` or `<a>`.
     * Parse as XML first when well-formed, then emit HTML5 syntax (`<h1></h1>`, `<a></a>`); fall
     * back to the lenient HTML parser (after expanding non-void self-closing tags) for malformed files.
     */
    private fun parsePartDocument(raw: String): Document {
        val xmlParser = Parser.xmlParser().setTrackErrors(10)
        val xmlDoc = Jsoup.parse(raw, "", xmlParser)
        val hasBody = xmlDoc.selectFirst("body") != null
        if (hasBody && xmlParser.errors.isEmpty()) {
            xmlDoc.outputSettings().syntax(Document.OutputSettings.Syntax.html)
            return xmlDoc
        }
        val normalized = expandNonVoidSelfClosingTags(raw)
        return Jsoup.parse(normalized, "", Parser.htmlParser())
    }

    private fun expandNonVoidSelfClosingTags(html: String): String {
        return SELF_CLOSING_TAG_REGEX.replace(html) { m ->
            val tag = m.groupValues[1]
            if (tag.lowercase() in HTML_VOID_OR_SVG_LEAF_TAGS) {
                m.value
            } else {
                "<$tag${m.groupValues[2]}></$tag>"
            }
        }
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

        private val SELF_CLOSING_TAG_REGEX =
            Regex("""<([A-Za-z][A-Za-z0-9:-]*)(\s[^>]*?)?\s*/>""")

        private val HTML_VOID_OR_SVG_LEAF_TAGS = setOf(
            "area", "base", "br", "col", "embed", "hr", "img", "input",
            "link", "meta", "param", "source", "track", "wbr", "image",
        )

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
                  font-family: 'Noto Serif';
                  src: url('$ORIGIN/fonts/NotoSerif-Regular.ttf') format('truetype');
                  font-weight: 400;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Noto Serif';
                  src: url('$ORIGIN/fonts/NotoSerif-Italic.ttf') format('truetype');
                  font-weight: 400;
                  font-style: italic;
                }
                @font-face {
                  font-family: 'Noto Serif';
                  src: url('$ORIGIN/fonts/NotoSerif-Bold.ttf') format('truetype');
                  font-weight: 700;
                  font-style: normal;
                }
                @font-face {
                  font-family: 'Noto Serif';
                  src: url('$ORIGIN/fonts/NotoSerif-BoldItalic.ttf') format('truetype');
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
                p {
                  margin-top: 0 !important;
                  margin-bottom: 0.7em !important;
                }
                ${if (style.justifyText) """
                p, li, blockquote {
                  text-align: justify !important;
                  text-justify: inter-word;
                }
                """.trimIndent() else ""}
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
                  position: fixed;
                  left: 50%;
                  transform: translateX(-50%);
                  opacity: 0;
                  pointer-events: none;
                  z-index: 9999;
                  white-space: nowrap;
                  padding: 8px 18px;
                  border-radius: 20px;
                  background-color: $btnBg !important;
                  color: ${style.theme.fg} !important;
                  border: 1px solid $btnBorder !important;
                  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.16);
                  font-size: 14px !important;
                  line-height: 1.4 !important;
                  transition: opacity 0.12s ease-out;
                }
                #dc-pull-top {
                  top: 18px;
                }
                #dc-pull-bottom {
                  bottom: 18px;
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
