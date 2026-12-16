package com.docuon.reader.reader

import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceResponse
import com.docuon.reader.epub.ChapterComposer
import com.docuon.reader.epub.PathUtil
import java.io.ByteArrayInputStream
import java.util.zip.ZipFile

class BookResourceServer(
    private val zip: ZipFile,
    private val assets: AssetManager,
) {
    fun handle(url: Uri): WebResourceResponse? {
        if (url.scheme != "https" || url.host != "appassets.androidplatform.net") {
            return null
        }
        val path = url.path ?: return null
        return when {
            path.startsWith("/book/") -> serveZipEntry(path.removePrefix("/book/"))
            path.startsWith("/fonts/") -> serveFontAsset(path.removePrefix("/fonts/"))
            else -> null
        }
    }

    private fun serveZipEntry(rawPath: String): WebResourceResponse? {
        val entryPath = PathUtil.normalize(rawPath)
        val entry = synchronized(zip) { zip.getEntry(entryPath) } ?: return null
        val bytes = try {
            synchronized(zip) {
                zip.getInputStream(entry).use { it.readBytes() }
            }
        } catch (_: Exception) {
            return null
        }
        val mime = guessMimeType(entryPath)
        val encoding = if (mime.startsWith("text/") || mime.contains("xml") || mime.contains("javascript")) "utf-8" else null
        return WebResourceResponse(mime, encoding, ByteArrayInputStream(bytes)).apply {
            responseHeaders = mapOf("Access-Control-Allow-Origin" to ChapterComposer.ORIGIN)
        }
    }

    private fun serveFontAsset(fileName: String): WebResourceResponse? {
        val cleanName = fileName.substringAfterLast('/')
        if (cleanName.isEmpty() || cleanName.contains("..")) return null
        return try {
            val stream = assets.open("fonts/$cleanName")
            WebResourceResponse("font/ttf", null, stream).apply {
                responseHeaders = mapOf("Access-Control-Allow-Origin" to ChapterComposer.ORIGIN)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun guessMimeType(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "css" -> "text/css"
            "html", "htm" -> "text/html"
            "xhtml" -> "application/xhtml+xml"
            "xml", "ncx", "opf" -> "application/xml"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "js" -> "application/javascript"
            else -> "application/octet-stream"
        }
    }
}
