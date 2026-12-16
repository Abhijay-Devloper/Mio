package com.example.core.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Validates story photo selections (all standard image formats including .png, .jpg, .jpeg, .gif, .webp, .heic, .heif)
 * and saves posted story photos to the user's device gallery under Pictures/Mio without broad storage permissions.
 *
 * Future update note: Audio-with-photos and video stories will be supported in a later update;
 * Phase 1 Story creation strictly limits selection to image files.
 */
object StoryGallerySaver {

  /**
   * Ensures the picked URI is a valid image (rejects videos, audio files, or unreadable non-image URIs).
   */
  suspend fun validateStoryImageFormat(context: Context, uri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
      try {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)?.trim()?.lowercase().orEmpty()
        if (rawMime.startsWith("video/") || rawMime.startsWith("audio/")) {
          return@withContext Result.failure(IllegalArgumentException(MioCopy.STORY_INVALID_FORMAT_ERROR))
        }

        val displayName = resolveDisplayName(context, uri)
        val nameExt = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val urlExt = MimeTypeMap.getFileExtensionFromUrl(uri.toString())?.lowercase().orEmpty()
        val resolvedExt = when {
          nameExt.isNotBlank() -> nameExt
          urlExt.isNotBlank() -> urlExt
          else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(rawMime)?.lowercase().orEmpty()
        }

        val forbiddenVideoAudioExts = setOf("mp4", "m4v", "mov", "avi", "mkv", "webm", "3gp", "mp3", "wav", "m4a", "aac", "ogg", "flac")
        if (resolvedExt in forbiddenVideoAudioExts) {
          return@withContext Result.failure(IllegalArgumentException(MioCopy.STORY_INVALID_FORMAT_ERROR))
        }

        val mimeAllowed = rawMime.startsWith("image/") || rawMime in MioConstants.ALLOWED_STORY_MIME_TYPES
        val extAllowed = resolvedExt in MioConstants.ALLOWED_STORY_EXTENSIONS

        if (mimeAllowed || extAllowed) {
          return@withContext Result.success(Unit)
        }

        // Verify the stream is readable as an image when providers omit MIME type, requiring a valid allowed extension
        val isOpenable = resolver.openInputStream(uri)?.use { stream ->
          stream.read() != -1
        } ?: false
        if (rawMime.isBlank() && isOpenable && resolvedExt in MioConstants.ALLOWED_STORY_EXTENSIONS) {
          Result.success(Unit)
        } else {
          Result.failure(IllegalArgumentException(MioCopy.STORY_INVALID_FORMAT_ERROR))
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Result.failure(IllegalArgumentException(MioCopy.STORY_INVALID_FORMAT_ERROR))
      }
    }

  /**
   * Saves the posted story photo locally to Pictures/Mio.
   * On Android 10+ (API 29+), MediaStore allows scoped writes to Pictures/Mio with zero permissions.
   * On API 24-28, writes cleanly into app-scoped Pictures/Mio without broad storage permissions.
   */
  suspend fun saveStoryToGallery(
    context: Context,
    sourceFile: File,
    baseName: String,
    mimeType: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    try {
      require(sourceFile.exists() && sourceFile.isFile) { "Story file missing." }
      val safeExt = when (mimeType.lowercase()) {
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        else -> "jpg"
      }
      val fileName = "${baseName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}_${System.currentTimeMillis()}.$safeExt"

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
          put(MediaStore.Images.Media.MIME_TYPE, mimeType)
          put(MediaStore.Images.Media.RELATIVE_PATH, MioConstants.STORY_GALLERY_RELATIVE_PATH)
          put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
          ?: return@withContext Result.failure(IllegalStateException("Unable to create gallery entry."))
        try {
          resolver.openOutputStream(itemUri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
            out.flush()
          } ?: throw IllegalStateException("Unable to open gallery output stream.")
          val publishValues = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
          }
          resolver.update(itemUri, publishValues, null, null)
        } catch (t: Throwable) {
          runCatching { resolver.delete(itemUri, null, null) }
          throw t
        }
        Result.success(Unit)
      } else {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
        val albumDir = File(baseDir, MioConstants.STORY_GALLERY_ALBUM).apply {
          if (!exists()) mkdirs()
        }
        val destFile = File(albumDir, fileName)
        sourceFile.inputStream().use { input ->
          FileOutputStream(destFile).use { output ->
            input.copyTo(output)
            output.flush()
          }
        }
        Result.success(Unit)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) cursor.getString(idx) else null
        } else null
      }
    }.getOrNull()
  }
}
