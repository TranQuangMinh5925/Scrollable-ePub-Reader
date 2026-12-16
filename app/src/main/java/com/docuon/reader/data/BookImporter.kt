package com.docuon.reader.data

import android.content.Context
import android.net.Uri
import com.docuon.reader.epub.EpubException
import com.docuon.reader.epub.EpubParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

class BookImporter(
    private val ctx: Context,
    private val store: LibraryStore,
) {
    suspend fun import(uri: Uri, folderId: String? = null): BookEntry = withContext(Dispatchers.IO) {
        val tempFile = File.createTempFile("import_", ".epub", ctx.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-1")
            val input = ctx.contentResolver.openInputStream(uri)
                ?: throw EpubException("Không thể đọc file đã chọn")
            input.use { ins ->
                FileOutputStream(tempFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }

            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val now = System.currentTimeMillis()
            val existing = store.get(id)
            if (existing != null && File(existing.filePath).exists()) {
                val touched = existing.copy(
                    lastOpenedAt = now,
                    folderId = folderId ?: existing.folderId,
                )
                store.upsert(touched)
                return@withContext touched
            }

            // Validate and parse before moving into permanent storage
            val parsed = EpubParser.parse(tempFile)

            val booksDir = File(ctx.filesDir, "books").apply { mkdirs() }
            val destFile = File(booksDir, "$id.epub")
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
            }

            val coverFilePath = parsed.coverPath?.let { coverEntryPath ->
                extractCover(destFile, coverEntryPath, id)
            }

            val entry = BookEntry(
                id = id,
                title = parsed.title,
                author = parsed.author,
                filePath = destFile.absolutePath,
                coverPath = coverFilePath,
                addedAt = now,
                lastOpenedAt = now,
                folderId = folderId,
            )
            store.upsert(entry)
            entry
        } catch (e: EpubException) {
            throw e
        } catch (e: Exception) {
            throw EpubException("Không mở được file EPUB", e)
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun delete(entry: BookEntry) {
        store.remove(entry.id)
        File(entry.filePath).delete()
        entry.coverPath?.let { File(it).delete() }
    }

    private fun extractCover(epubFile: File, coverEntryPath: String, id: String): String? {
        return try {
            val ext = coverEntryPath.substringAfterLast('.', "img").lowercase()
                .takeIf { it.length <= 5 && it.all(Char::isLetterOrDigit) } ?: "img"
            val coversDir = File(ctx.filesDir, "covers").apply { mkdirs() }
            val outFile = File(coversDir, "$id.$ext")
            ZipFile(epubFile).use { zip ->
                val entry = zip.getEntry(coverEntryPath) ?: return null
                zip.getInputStream(entry).use { ins ->
                    FileOutputStream(outFile).use { out -> ins.copyTo(out) }
                }
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }
}
