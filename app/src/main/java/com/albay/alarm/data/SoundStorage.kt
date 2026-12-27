package com.albay.alarm.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

sealed class SoundImportResult {
    data class Success(val uri: String, val displayName: String) : SoundImportResult()
    data object TooLarge : SoundImportResult()
    data object InvalidFormat : SoundImportResult()
    data object Failed : SoundImportResult()
}

object SoundStorage {
    private const val DIR_NAME = "alarm_sounds"
    private const val MAX_SOUND_BYTES = 20L * 1024 * 1024 // 20 MB
    private val ALLOWED_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus", "amr")

    suspend fun importAudio(
        context: Context,
        sourceUri: Uri,
        fallbackName: String,
    ): SoundImportResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val (rawName, reportedSize) = queryMeta(context, sourceUri)
        if (reportedSize != null && reportedSize > MAX_SOUND_BYTES) {
            return@withContext SoundImportResult.TooLarge
        }

        val mime = resolver.getType(sourceUri)
        val extFromName = rawName?.substringAfterLast('.', "")
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.matches(Regex("^[a-z0-9]{1,8}$")) }
        val extFromMime = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.lowercase(Locale.ROOT)

        val validAudio = mime?.startsWith("audio/") == true ||
                (extFromName != null && extFromName in ALLOWED_EXTENSIONS)
        if (!validAudio) {
            return@withContext SoundImportResult.InvalidFormat
        }

        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val ext = extFromName ?: extFromMime ?: "audio"
        val target = File(dir, "${UUID.randomUUID()}.$ext")

        try {
            val input = resolver.openInputStream(sourceUri) ?: return@withContext SoundImportResult.Failed
            input.use { stream ->
                FileOutputStream(target).use { out ->
                    val buffer = ByteArray(8 * 1024)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_SOUND_BYTES) {
                            target.delete()
                            return@withContext SoundImportResult.TooLarge
                        }
                        out.write(buffer, 0, read)
                    }
                    if (total == 0L) {
                        target.delete()
                        return@withContext SoundImportResult.InvalidFormat
                    }
                }
            }
            val displayName = rawName?.takeIf { it.isNotBlank() } ?: fallbackName
            SoundImportResult.Success(uri = Uri.fromFile(target).toString(), displayName = displayName)
        } catch (e: Exception) {
            target.delete()
            SoundImportResult.Failed
        }
    }

    /** Uygulama açılışında hiçbir alarmın kullanmadığı eski kopya sesleri temizler (Undo'yu bozmaz). */
    suspend fun cleanupUnused(context: Context, activeUris: Set<String>) = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) return@withContext
        val keptPaths = activeUris
            .mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            .filter { it.scheme == "file" && !it.path.isNullOrBlank() }
            .map { File(it.path!!).canonicalPath }
            .toSet()

        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.canonicalPath !in keptPaths) {
                runCatching { file.delete() }
            }
        }
    }

    private fun queryMeta(context: Context, uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }
}
