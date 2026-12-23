package com.docuon.reader.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.docuon.reader.epub.EpubException
import com.docuon.reader.epub.EpubParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

data class FolderImportResult(
    val importedCount: Int,
    val failedCount: Int,
    val folderId: String?,
)

class BookImporter(
    private val ctx: Context,
    private val store: LibraryStore,
) {
    suspend fun import(
        uri: Uri,
        folderId: String? = null,
        displayName: String? = null,
        timestampMs: Long? = null,
    ): BookEntry = withContext(Dispatchers.IO) {
        val tempFile = File.createTempFile("import_", ".epub", ctx.cacheDir)
        try {
            val resolvedFileName = displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: queryOpenableDisplayName(uri)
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
            val now = timestampMs ?: System.currentTimeMillis()
            val existing = store.get(id)
            if (existing != null && File(existing.filePath).exists()) {
                val touched = existing.copy(
                    lastOpenedAt = now,
                    folderId = folderId ?: existing.folderId,
                    sourceFileName = resolvedFileName ?: existing.sourceFileName,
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
                sourceFileName = resolvedFileName,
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

    suspend fun importFolder(treeUri: Uri, targetFolderId: String? = null): FolderImportResult =
        withContext(Dispatchers.IO) {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val epubUris = mutableListOf<Pair<String, Uri>>()
            collectEpubsRecursively(treeUri, rootDocId, epubUris)

            if (epubUris.isEmpty()) {
                return@withContext FolderImportResult(0, 0, targetFolderId)
            }

            // Sort naturally so volumes are added in natural order
            epubUris.sortWith { a, b -> NaturalSort.compare(a.first, b.first) }

            val resolvedFolderId = targetFolderId ?: run {
                val folderName = queryDisplayName(treeUri, rootDocId)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "Thư mục mới"
                val existingFolder = store.folders.value.firstOrNull {
                    it.name.equals(folderName, ignoreCase = true)
                }
                existingFolder?.id ?: store.createFolder(folderName).id
            }

            val baseTime = System.currentTimeMillis()
            var imported = 0
            var failed = 0
            for ((idx, pair) in epubUris.withIndex()) {
                val (name, docUri) = pair
                try {
                    import(
                        uri = docUri,
                        folderId = resolvedFolderId,
                        displayName = name,
                        timestampMs = baseTime + idx,
                    )
                    imported++
                } catch (_: Exception) {
                    failed++
                }
            }
            FolderImportResult(imported, failed, resolvedFolderId)
        }

    private fun queryOpenableDisplayName(uri: Uri): String? {
        return try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun collectEpubsRecursively(
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<Pair<String, Uri>>,
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        ctx.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectEpubsRecursively(treeUri, docId, out)
                } else if (
                    name.endsWith(".epub", ignoreCase = true) ||
                    mime.equals("application/epub+zip", ignoreCase = true)
                ) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out += name to docUri
                }
            }
        }
    }

    private fun queryDisplayName(treeUri: Uri, docId: String): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return try {
            ctx.contentResolver.query(docUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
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
