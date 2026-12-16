# Đọc Cuộn Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Offline Android EPUB reader that shows each TOC chapter as one seamless vertical scroll, with prev/next chapter buttons and a TOC.

**Architecture:** Pure-Kotlin EPUB layer (`ZipFile` + jsoup) parses OPF/TOC and groups spine items into chapters; a composer merges a chapter's XHTML bodies into one HTML document rendered by a WebView whose resources are served from the zip. Compose UI: Library screen + Reader screen, state-driven navigation, JSON/SharedPreferences persistence.

**Tech Stack:** AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, Gradle 9.9.4, Compose BOM 2026.12.00, Material 3, androidx.webkit 1.18.0, jsoup 1.24.1, kotlinx-serialization-json 1.13.0, JUnit 4. JDK: Android Studio JBR.

**Spec:** `docs/superpowers/specs/2026-12-16-scrollable-epub-reader-design.md`

## Global Constraints
- Package `com.docuon.reader`, app name "Đọc Cuộn", minSdk 26, compile/targetSdk 37.
- All user-visible strings Vietnamese, in `res/values/strings.xml`.
- Book text font: `font-family: 'Times New Roman', 'Tinos', serif` with Tinos TTFs bundled in `assets/fonts/`.
- No INTERNET permission; fully offline.
- WebView resource origin: `https://appassets.androidplatform.net/book/<zip-entry-path>`; fonts at `.../fonts/<file>`.

## Review Focus
- EPUB whose OPF is not at `OEBPS/` (any `container.xml` rootfile path) → still opens; test `opensRootfileInSubdir`.
- TOC hrefs with `#fragment`, URL-encoded names (`%20`), or `../` → map to correct spine item; test `resolvesEncodedAndFragmentHrefs`.
- XHTML with HTML entities (`&nbsp;`) or not well-formed → still rendered (jsoup lenient); test `composesNonWellFormedXhtml`.
- Image-only chapters (manga) and SVG-wrapped images (`<image xlink:href>`) → images resolve; test `rewritesSvgImageHref`.
- Corrupt / non-EPUB file picked → Vietnamese error message, no crash; test `invalidZipThrowsEpubException`.

---

### Task 1: Project scaffold
**Files:** `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, gradle wrapper, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/docuon/reader/MainActivity.kt`, `res/values/strings.xml`, `res/values/themes.xml`, launcher icon (adaptive vector), `.gitignore`, `app/src/main/assets/fonts/Tinos-{Regular,Italic,Bold,BoldItalic}.ttf` (from github.com/google/fonts `apache/tinos`).
- [ ] Create files; MainActivity shows "Đọc Cuộn" text.
- [ ] Verify: `gradlew :app:assembleDebug` → BUILD SUCCESSFUL.
- [ ] Commit.

### Task 2: EPUB parsing + chapter grouping
**Files:** `epub/EpubModels.kt`, `epub/EpubParser.kt`, `epub/ChapterGrouper.kt`, `epub/PathUtil.kt`; tests `EpubParserTest.kt`, `ChapterGrouperTest.kt`, `TestEpubBuilder.kt` (builds zip in temp dir).

**Interfaces (Produces):**
```kotlin
class EpubException(msg: String, cause: Throwable? = null) : Exception(msg, cause)
data class SpineItem(val href: String /* full zip path */, val mediaType: String)
data class TocEntry(val title: String, val href: String /* full zip path, no fragment */, val depth: Int)
data class Chapter(val title: String, val spineItems: List<String> /* zip paths */, val depth: Int)
data class EpubBook(val title: String, val author: String?, val coverPath: String?, val spine: List<SpineItem>, val toc: List<TocEntry>, val chapters: List<Chapter>)
object EpubParser { fun parse(file: java.io.File): EpubBook }   // throws EpubException
object ChapterGrouper { fun group(spine: List<SpineItem>, toc: List<TocEntry>, untitled: (Int) -> String = { "Phần $it" }, prologue: String = "Mở đầu"): List<Chapter> }
object PathUtil { fun resolve(baseFile: String, href: String): String /* strips fragment/query, decodes %xx, normalizes ../ */ }
```
- [ ] Tests: `groupsSpineBetweenTocEntries` (toc at spine 0,2 of 5 → chapters [0,1],[2,3,4]); `itemsBeforeFirstTocBecomePrologue`; `duplicateTocTargetsKeepFirst`; `noTocMakesOneChapterPerSpineItem` ("Phần 1".."Phần n"); `tocOutOfSpineOrderIsSortedBySpine`; `parsesNcx`; `parsesNav` (EPUB3, nested → depth 1); `opensRootfileInSubdir`; `resolvesEncodedAndFragmentHrefs`; `findsCoverByMetaAndByProperty`; `invalidZipThrowsEpubException`; `saoSample` (if `C:/Users/tranq/Downloads/Sword Art Online - LN 01 Aincrad (VI).epub` exists: chapter titled "Chương 3" has 5 spine items ending `chapter003d.xhtml`; "Tranh minh họa" has 6).
- [ ] Run tests → fail; implement; run → pass. Prefer nav over NCX when both exist. Commit.

### Task 3: Chapter HTML composer + resource server
**Files:** `epub/ChapterComposer.kt`, `reader/BookResourceServer.kt`; test `ChapterComposerTest.kt`.

**Interfaces:**
```kotlin
data class ReaderStyle(val fontSizePx: Int, val lineHeight: Float, val theme: ReaderTheme)
enum class ReaderTheme(val bg: String, val fg: String) { LIGHT("#FFFFFF","#1A1A1A"), SEPIA("#F4ECD8","#3B2F1E"), DARK("#121212","#D0D0D0") }
class ChapterComposer(private val zip: java.util.zip.ZipFile) {
  fun compose(chapter: Chapter, style: ReaderStyle, nextLabel: String?): String  // full HTML doc
  companion object { const val ORIGIN = "https://appassets.androidplatform.net"; fun styleCss(style: ReaderStyle): String }
}
class BookResourceServer(private val zip: ZipFile, private val assets: android.content.res.AssetManager) { fun handle(url: android.net.Uri): android.webkit.WebResourceResponse? }
```
Composer: for each spine item parse with jsoup, take `<body>` children wrapped in `<div class="dc-part">`; rewrite `src`, `href`, `xlink:href`, `poster` (non-absolute, non-`#`) to `ORIGIN/book/<resolved>` (keep fragment for links); collect `<link rel=stylesheet>` (deduped) and inline `<style>` into head; append `<style id="dc-style">` from `styleCss` (font-face Tinos ×4, `html,body{background;color}`, `body *{font-family:… !important; color:inherit !important; background-color:transparent !important}`, `body{font-size;line-height;margin:0;padding:16px 18px 48px}`, `img,svg{max-width:100%;height:auto}`); append end-of-chapter `<button id="dc-next">` only if `nextLabel != null`; append a script that posts scroll fraction (throttled 300ms) via `DC.onScroll(f)`, tap via `DC.onTap()` (not on `a`/`button`), next via `DC.next()`, and defines `window.dcRestore(f)` and `window.dcSetStyle(css)`.
- [ ] Tests: `mergesAllPartsInOrder`; `rewritesImgSrcRelativeToPart` (`../Images/a.jpg` from `OEBPS/Text/x.xhtml` → `…/book/OEBPS/Images/a.jpg`); `rewritesSvgImageHref`; `keepsFragmentOnLinks`; `dedupesStylesheets`; `composesNonWellFormedXhtml`; `omitsNextButtonOnLastChapter`; `styleCssContainsTimesNewRoman`.
- [ ] Implement `BookResourceServer` (paths `/book/…` from zip with mime by extension, `/fonts/…` from assets; else null). Commit.

### Task 4: Persistence
**Files:** `data/LibraryStore.kt`, `data/SettingsStore.kt`, `data/BookImporter.kt`; test `LibraryStoreTest.kt`.
```kotlin
@Serializable data class BookEntry(val id: String, val title: String, val author: String?, val filePath: String, val coverPath: String?, val addedAt: Long, val lastOpenedAt: Long, val chapterIndex: Int = 0, val progress: Float = 0f)
class LibraryStore(private val file: File) { val books: StateFlow<List<BookEntry>> /* sorted lastOpenedAt desc */; fun upsert(b: BookEntry); fun remove(id: String); fun get(id: String): BookEntry?; fun saveProgress(id: String, chapter: Int, progress: Float) }
class SettingsStore(ctx: Context) { val style: StateFlow<ReaderStyle>; fun update(s: ReaderStyle) }  // defaults 19px, 1.7, LIGHT; ranges 14..30, 1.3..2.2
class BookImporter(private val ctx: Context, private val store: LibraryStore) { suspend fun import(uri: Uri): BookEntry /* throws EpubException */; fun delete(entry: BookEntry) }
```
Importer: copy to `cacheDir` temp while computing SHA-1 → id; if exists in store, return it (touch lastOpenedAt); else move to `filesDir/books/<id>.epub`, parse (validates), extract cover to `filesDir/covers/<id>`, upsert.
- [ ] Tests: `persistsAcrossInstances`, `saveProgressUpdatesOnlyThatBook`, `corruptJsonStartsEmpty`. Implement. Commit.

### Task 5: Library screen
**Files:** `ui/AppViewModel.kt`, `ui/library/LibraryScreen.kt`, `ui/theme/Theme.kt`, `MainActivity.kt`.
- Grid (`LazyVerticalGrid` adaptive 110dp) of cover (BitmapFactory with inSampleSize, placeholder with title) + title + "Chương x/y"? (show progress text "Đang đọc" only). FAB "+" → `OpenDocument(arrayOf("application/epub+zip","application/octet-stream"))`. Long-press → AlertDialog "Xóa sách này?". Empty state "Chưa có sách. Bấm + để thêm file EPUB." Import error → Snackbar "Không mở được file này".
- Navigation: `rememberSaveable var openBookId: String?`; BackHandler in reader returns to library.
- [ ] Build + commit.

### Task 6: Reader screen
**Files:** `ui/reader/ReaderViewModel.kt`, `ui/reader/ReaderScreen.kt`, `ui/reader/ChapterWebView.kt`, `ui/reader/TocSheet.kt`, `ui/reader/SettingsSheet.kt`.
```kotlin
class ReaderViewModel(app: Application, bookId: String) { val state: StateFlow<ReaderState>; fun goTo(chapter: Int, progress: Float = 0f); fun next(); fun prev(); fun onScroll(f: Float); fun linkToChapter(zipPath: String): Int? }
data class ReaderState(val title: String = "", val chapters: List<Chapter> = emptyList(), val index: Int = 0, val html: String? = null, val restoreProgress: Float = 0f, val error: String? = null)
```
- WebView via AndroidView: `WebViewClient.shouldInterceptRequest` → BookResourceServer; `shouldOverrideUrlLoading` → our origin `/book/…` → `linkToChapter` → `goTo`; other URLs blocked. `loadDataWithBaseURL(ORIGIN + "/", html, …)`; on `onPageFinished` call `dcRestore(progress)`. JS interface `DC` (calls marshalled to main thread). Style changes: re-compose HTML keeping current progress.
- Controls overlay (AnimatedVisibility): top bar (back, chapter title, TOC icon, "Aa" settings); bottom bar (◀ Chương trước, "n/N", Chương sau ▶, disabled at ends). Hidden controls → hide system bars (WindowInsetsControllerCompat, transient swipe).
- TocSheet: ModalBottomSheet LazyColumn, indent by depth, current bold + scrolled into view.
- SettingsSheet: slider cỡ chữ, slider giãn dòng, 3 chip Sáng/Sepia/Tối.
- Progress saved on every onScroll (debounced in VM, 1s) and on chapter change (progress 0).
- [ ] Build, run on emulator with SAO epub, commit.
