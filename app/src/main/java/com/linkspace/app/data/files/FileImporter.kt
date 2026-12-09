package com.linkspace.app.data.files

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.linkspace.app.domain.model.ItemType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** A shared file that passed the cheap checks and can be offered for saving. */
data class FileCandidate(val uri: Uri, val displayName: String, val mimeType: String, val type: ItemType)

data class ImportedFile(val relativePath: String, val mimeType: String, val displayName: String, val type: ItemType)

enum class ImportFailure { NOT_ALLOWED, UNSUPPORTED_TYPE, UNREADABLE, TOO_LARGE, INVALID_CONTENT }

sealed interface ImportResult {
    data class Success(val file: ImportedFile) : ImportResult
    data class Failure(val reason: ImportFailure) : ImportResult
}

/**
 * Copies shared files into private app storage. The sender's URI permission only lasts while the
 * share screen is open, so the bytes must be copied before it closes.
 */
@Singleton
class FileImporter @Inject constructor(@ApplicationContext private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver
    private val filesRoot: File get() = context.filesDir

    /** Reads name and type only. Returns a failure reason when the file can never be saved. */
    suspend fun inspect(uri: Uri, mimeHint: String?): Result<FileCandidate> = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return@withContext failure(ImportFailure.NOT_ALLOWED)
        // Never accept our own provider: that would let another app point us at our private files.
        if (uri.authority == providerAuthority()) return@withContext failure(ImportFailure.NOT_ALLOWED)
        val mime = (resolver.getType(uri) ?: mimeHint)?.lowercase()?.substringBefore(';')?.trim()
        val type = when {
            mime == "application/pdf" -> ItemType.PDF
            mime != null && mime.startsWith("image/") && mime != "image/svg+xml" -> ItemType.IMAGE
            else -> return@withContext failure(ImportFailure.UNSUPPORTED_TYPE)
        }
        // Fail early when the sender gave no usable read access, instead of after the user taps Save.
        try {
            resolver.openInputStream(uri)?.close() ?: return@withContext failure(ImportFailure.UNREADABLE)
        } catch (_: IOException) {
            return@withContext failure(ImportFailure.UNREADABLE)
        } catch (_: SecurityException) {
            return@withContext failure(ImportFailure.UNREADABLE)
        }
        val name = queryDisplayName(uri) ?: "shared." + (MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin")
        Result.success(FileCandidate(uri, name, mime, type))
    }

    suspend fun import(candidate: FileCandidate, itemId: String, baseDir: String = ITEMS_DIR): ImportResult = withContext(Dispatchers.IO) {
        val folder = File(filesRoot, "$baseDir/$itemId")
        val target = File(folder, safeName(candidate.displayName, candidate.mimeType))
        try {
            folder.mkdirs()
            copyLimited(candidate.uri, target)
            if (!looksValid(target, candidate.type)) {
                folder.deleteRecursively()
                return@withContext ImportResult.Failure(ImportFailure.INVALID_CONTENT)
            }
            ImportResult.Success(
                ImportedFile("$baseDir/$itemId/${target.name}", candidate.mimeType, candidate.displayName, candidate.type),
            )
        } catch (_: TooLargeException) {
            folder.deleteRecursively()
            ImportResult.Failure(ImportFailure.TOO_LARGE)
        } catch (_: IOException) {
            folder.deleteRecursively()
            ImportResult.Failure(ImportFailure.UNREADABLE)
        } catch (_: SecurityException) {
            folder.deleteRecursively()
            ImportResult.Failure(ImportFailure.UNREADABLE)
        }
    }

    /** Removes an imported file folder, for example when saving to the database failed afterwards. */
    suspend fun discard(itemId: String) = withContext(Dispatchers.IO) {
        File(filesRoot, "$ITEMS_DIR/$itemId").deleteRecursively()
    }

    /** Picks an image from the device and copies it into covers/. @return relative path, or null when unusable. */
    suspend fun importCover(uri: Uri): String? {
        val candidate = inspect(uri, null).getOrNull()?.takeIf { it.type == ItemType.IMAGE } ?: return null
        val result = import(candidate, com.linkspace.app.core.util.newId(), COVERS_DIR)
        return (result as? ImportResult.Success)?.file?.relativePath
    }

    /**
     * Deletes the folder that holds an imported file (items/<id>/ or covers/<id>/).
     * Paths outside those two folders are ignored, so a bad value can never delete anything else.
     */
    suspend fun deleteFolderOf(relativePath: String?) = withContext(Dispatchers.IO) {
        if (relativePath == null) return@withContext
        val folder = File(filesRoot, relativePath).parentFile ?: return@withContext
        val canonical = folder.canonicalFile
        val allowed = listOf(ITEMS_DIR, COVERS_DIR).map { File(filesRoot, it).canonicalFile }
        if (allowed.any { canonical.parentFile == it }) canonical.deleteRecursively()
    }

    private fun copyLimited(uri: Uri, target: File) {
        val input = resolver.openInputStream(uri) ?: throw IOException("cannot open")
        input.use { source ->
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw TooLargeException()
                    out.write(buffer, 0, n)
                }
            }
        }
    }

    private fun looksValid(file: File, type: ItemType): Boolean = when (type) {
        ItemType.PDF -> file.inputStream().use { s ->
            val head = ByteArray(1024)
            val n = s.read(head).coerceAtLeast(0)
            String(head, 0, n, Charsets.ISO_8859_1).contains("%PDF-")
        }
        else -> BitmapFactory.Options().let { o ->
            o.inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.path, o)
            o.outWidth > 0 && o.outHeight > 0
        }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    } catch (_: Exception) {
        null
    }

    private fun providerAuthority() = "${context.packageName}.fileprovider"

    private class TooLargeException : IOException()

    companion object {
        const val ITEMS_DIR = "items"
        const val COVERS_DIR = "covers"
        const val MAX_BYTES = 100L * 1024 * 1024

        /** No path pieces, no odd characters, and an extension that matches the type. */
        fun safeName(displayName: String, mime: String): String {
            val base = displayName.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").trim().trim('.').take(80)
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            val stem = base.substringBeforeLast('.', base).ifBlank { "file" }
            return "$stem.$ext"
        }

        private fun failure(reason: ImportFailure): Result<FileCandidate> =
            Result.failure(ImportRejected(reason))
    }
}

class ImportRejected(val reason: ImportFailure) : Exception(reason.name)
