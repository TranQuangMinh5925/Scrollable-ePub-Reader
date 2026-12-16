package com.docuon.reader.epub

import java.net.URLDecoder

object PathUtil {
    fun resolve(baseFile: String, href: String): String {
        val cleanHref = href
            .substringBefore('#')
            .substringBefore('?')
            .trim()
        val decoded = decodePercent(cleanHref)
        if (decoded.isEmpty()) {
            return normalize(baseFile)
        }
        val combined = if (decoded.startsWith("/")) {
            decoded.trimStart('/')
        } else {
            val baseDir = baseFile.substringBeforeLast('/', "")
            if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
        }
        return normalize(combined)
    }

    fun splitFragment(href: String): Pair<String, String?> {
        val idx = href.indexOf('#')
        return if (idx >= 0) {
            href.substring(0, idx) to href.substring(idx + 1)
        } else {
            href to null
        }
    }

    fun normalize(path: String): String {
        val parts = ArrayDeque<String>()
        for (segment in path.replace('\\', '/').split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(segment)
            }
        }
        return parts.joinToString("/")
    }

    fun decodePercent(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        value
    }
}
