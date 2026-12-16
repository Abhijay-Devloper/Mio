package com.example.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import android.webkit.MimeTypeMap
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

enum class ImageUploadStage {
  IDLE,
  COMPRESSING,
  UPLOADING,
}

data class PreparedImageUpload(
  val file: File,
  val mimeType: String,
  val uploadFileName: String,
  val isTemporaryCacheFile: Boolean,
  val usedFallback: Boolean,
  val originalSizeBytes: Long,
  val finalSizeBytes: Long,
) {
  fun cleanup() {
    if (isTemporaryCacheFile) {
      runCatching {
        if (file.exists()) {
          file.delete()
        }
      }
    }
  }
}

object WebpImageCompressor {
  private const val TAG = "WebpImageCompressor"

  suspend fun prepareForUpload(
    context: Context,
    uri: Uri,
    baseFileName: String,
    maxEdgePx: Int = MioConstants.IMAGE_COMPRESS_MAX_EDGE_PX,
    quality: Int = MioConstants.IMAGE_WEBP_QUALITY,
  ): Result<PreparedImageUpload> = withContext(Dispatchers.IO) {
    val cacheDir = File(context.cacheDir, MioConstants.IMAGE_UPLOAD_CACHE_DIR).apply {
      if (!exists()) mkdirs()
    }
    val safeBase = sanitizeBaseFileName(baseFileName)
    val uniqueToken = UUID.randomUUID().toString().replace("-", "").take(12)
    val resolvedMimeType = resolveImageMimeType(context, uri)
    val originalExtension = resolveExtensionForMimeType(resolvedMimeType)
    val originalTempFile = File(cacheDir, "${safeBase}_${uniqueToken}_orig.$originalExtension")

    try {
      val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(originalTempFile).use { output ->
          val total = input.copyTo(output)
          output.flush()
          total
        }
      } ?: 0L

      if (copiedBytes <= 0L || !originalTempFile.exists() || originalTempFile.length() <= 0L) {
        runCatching { originalTempFile.delete() }
        return@withContext Result.failure(IllegalStateException(MioCopy.IMAGE_COMPRESS_ERROR))
      }

      val prepared = compressOriginalFileWithFallback(
        originalFile = originalTempFile,
        originalMimeType = resolvedMimeType,
        originalExtension = originalExtension,
        cacheDir = cacheDir,
        baseFileName = safeBase,
        uniqueToken = uniqueToken,
        maxEdgePx = maxEdgePx,
        quality = quality,
      )
      Result.success(prepared)
    } catch (e: CancellationException) {
      runCatching { originalTempFile.delete() }
      throw e
    } catch (t: Throwable) {
      Log.w(TAG, "Failed to read image URI for upload: ${t.javaClass.simpleName}")
      runCatching { originalTempFile.delete() }
      Result.failure(IllegalStateException(MioCopy.IMAGE_COMPRESS_ERROR))
    }
  }

  suspend fun decodeSampledPreview(
    context: Context,
    uri: Uri,
    maxEdgePx: Int,
  ): Bitmap? = withContext(Dispatchers.IO) {
    decodeSampledUriBlocking(context, uri, maxEdgePx)
  }

  fun decodeSampledUriBlocking(
    context: Context,
    uri: Uri,
    maxEdgePx: Int,
  ): Bitmap? {
    if (maxEdgePx <= 0) return null
    return runCatching {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
      }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

      val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
      } ?: return@runCatching null

      val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
          ExifInterface(stream).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
          )
        } ?: ExifInterface.ORIENTATION_NORMAL
      }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      scaleDownToMaxEdge(applyExifOrientation(decoded, orientation), maxEdgePx)
    }.getOrNull()
  }

  fun decodeSampledFile(
    filePath: String?,
    maxEdgePx: Int,
  ): Bitmap? {
    if (filePath.isNullOrBlank() || maxEdgePx <= 0) return null
    return runCatching {
      val file = File(filePath)
      if (!file.exists() || !file.isFile || file.length() <= 0L) return@runCatching null

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(file.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

      val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return@runCatching null
      val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

      scaleDownToMaxEdge(applyExifOrientation(decoded, orientation), maxEdgePx)
    }.getOrNull()
  }

  private fun scaleDownToMaxEdge(bitmap: Bitmap, maxEdgePx: Int): Bitmap {
    val (targetWidth, targetHeight) = computeTargetDimensions(
      width = bitmap.width,
      height = bitmap.height,
      maxEdgePx = maxEdgePx,
    )
    if (targetWidth == bitmap.width && targetHeight == bitmap.height) return bitmap
    return runCatching {
      val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
      if (scaled !== bitmap) {
        bitmap.recycle()
      }
      scaled
    }.getOrDefault(bitmap)
  }

  internal fun compressOriginalFileWithFallback(
    originalFile: File,
    originalMimeType: String,
    originalExtension: String,
    cacheDir: File,
    baseFileName: String,
    uniqueToken: String = UUID.randomUUID().toString().replace("-", "").take(12),
    maxEdgePx: Int = MioConstants.IMAGE_COMPRESS_MAX_EDGE_PX,
    quality: Int = MioConstants.IMAGE_WEBP_QUALITY,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ): PreparedImageUpload {
    val safeBase = sanitizeBaseFileName(baseFileName)
    val originalSizeBytes = originalFile.length()
    val compressedWebpFile = File(cacheDir, "${safeBase}_${uniqueToken}.webp")

    return try {
      compressToWebpFile(
        sourceFile = originalFile,
        destWebpFile = compressedWebpFile,
        maxEdgePx = maxEdgePx,
        quality = quality,
        sdkInt = sdkInt,
      )
      val compressedSizeBytes = compressedWebpFile.length()
      if (compressedWebpFile.exists() && compressedSizeBytes in 1L until originalSizeBytes) {
        // Compression saved space; remove temporary original copy and keep only WebP cache file.
        runCatching { originalFile.delete() }
        PreparedImageUpload(
          file = compressedWebpFile,
          mimeType = MIME_WEBP,
          uploadFileName = "$safeBase.webp",
          isTemporaryCacheFile = true,
          usedFallback = false,
          originalSizeBytes = originalSizeBytes,
          finalSizeBytes = compressedSizeBytes,
        )
      } else {
        // Fallback rule: resulting WebP is >= original size (or empty), upload original instead.
        runCatching { compressedWebpFile.delete() }
        PreparedImageUpload(
          file = originalFile,
          mimeType = originalMimeType,
          uploadFileName = "$safeBase.$originalExtension",
          isTemporaryCacheFile = true,
          usedFallback = true,
          originalSizeBytes = originalSizeBytes,
          finalSizeBytes = originalSizeBytes,
        )
      }
    } catch (e: CancellationException) {
      runCatching { compressedWebpFile.delete() }
      throw e
    } catch (t: Throwable) {
      Log.w(TAG, "WebP compression failed (${t.javaClass.simpleName}); falling back to original image.")
      runCatching { compressedWebpFile.delete() }
      PreparedImageUpload(
        file = originalFile,
        mimeType = originalMimeType,
        uploadFileName = "$safeBase.$originalExtension",
        isTemporaryCacheFile = true,
        usedFallback = true,
        originalSizeBytes = originalSizeBytes,
        finalSizeBytes = originalSizeBytes,
      )
    }
  }

  internal fun compressToWebpFile(
    sourceFile: File,
    destWebpFile: File,
    maxEdgePx: Int = MioConstants.IMAGE_COMPRESS_MAX_EDGE_PX,
    quality: Int = MioConstants.IMAGE_WEBP_QUALITY,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      throw IllegalArgumentException("Unable to decode image bounds.")
    }

    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxEdgePx)
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val sampledBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
      ?: throw IllegalStateException("Unable to decode image bitmap.")

    val orientation = runCatching {
      ExifInterface(sourceFile.absolutePath).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL,
      )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    var workingBitmap: Bitmap? = null
    var finalBitmap: Bitmap? = null
    try {
      workingBitmap = applyExifOrientation(sampledBitmap, orientation)
      val (targetWidth, targetHeight) = computeTargetDimensions(
        width = workingBitmap.width,
        height = workingBitmap.height,
        maxEdgePx = maxEdgePx,
      )
      finalBitmap = if (targetWidth != workingBitmap.width || targetHeight != workingBitmap.height) {
        val scaled = Bitmap.createScaledBitmap(workingBitmap, targetWidth, targetHeight, true)
        if (scaled !== workingBitmap) {
          workingBitmap.recycle()
          workingBitmap = null
        }
        scaled
      } else {
        workingBitmap
      }

      val compressFormat = resolveWebpCompressFormat(sdkInt)
      val clampedQuality = quality.coerceIn(0, 100)
      FileOutputStream(destWebpFile).use { output ->
        val encoded = finalBitmap.compress(compressFormat, clampedQuality, output)
        output.flush()
        if (!encoded) {
          throw IllegalStateException("Bitmap.compress returned false for WebP.")
        }
      }
    } finally {
      if (finalBitmap != null && !finalBitmap.isRecycled) {
        finalBitmap.recycle()
      }
      if (workingBitmap != null && workingBitmap !== finalBitmap && !workingBitmap.isRecycled) {
        workingBitmap.recycle()
      }
    }
  }

  internal fun calculateInSampleSize(
    rawWidth: Int,
    rawHeight: Int,
    maxEdgePx: Int,
  ): Int {
    if (rawWidth <= 0 || rawHeight <= 0 || maxEdgePx <= 0) return 1
    var sampleSize = 1
    while ((rawWidth / (sampleSize * 2)) >= maxEdgePx || (rawHeight / (sampleSize * 2)) >= maxEdgePx) {
      sampleSize *= 2
    }
    return sampleSize
  }

  internal fun computeTargetDimensions(
    width: Int,
    height: Int,
    maxEdgePx: Int = MioConstants.IMAGE_COMPRESS_MAX_EDGE_PX,
  ): Pair<Int, Int> {
    if (width <= 0 || height <= 0 || maxEdgePx <= 0) return width to height
    val longestEdge = maxOf(width, height)
    if (longestEdge <= maxEdgePx) {
      // Never upscale images whose longest edge is already <= maxEdgePx.
      return width to height
    }
    val scale = maxEdgePx.toFloat() / longestEdge.toFloat()
    val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
    return targetWidth to targetHeight
  }

  internal fun resolveWebpCompressFormat(sdkInt: Int = Build.VERSION.SDK_INT): Bitmap.CompressFormat {
    // WEBP_LOSSY was introduced in API 30 (Android 11); older APIs (24-29) only expose WEBP.
    return if (sdkInt >= Build.VERSION_CODES.R) {
      Bitmap.CompressFormat.WEBP_LOSSY
    } else {
      @Suppress("DEPRECATION")
      Bitmap.CompressFormat.WEBP
    }
  }

  private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.preScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.preScale(-1f, 1f)
      }
      else -> return bitmap
    }

    return runCatching {
      val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
      if (transformed !== bitmap) {
        bitmap.recycle()
      }
      transformed
    }.getOrDefault(bitmap)
  }

  private fun resolveImageMimeType(context: Context, uri: Uri): String {
    val mime = context.contentResolver.getType(uri)?.trim()?.lowercase().orEmpty()
    if (mime.startsWith("image/")) return mime
    val ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString())?.lowercase().orEmpty()
    val fromExt = if (ext.isNotBlank()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
    return fromExt?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
  }

  private fun resolveExtensionForMimeType(mimeType: String): String {
    return when (mimeType.lowercase()) {
      "image/webp" -> "webp"
      "image/png" -> "png"
      "image/gif" -> "gif"
      "image/heic" -> "heic"
      "image/heif" -> "heif"
      else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.takeIf { it.isNotBlank() } ?: "jpg"
    }
  }

  private fun sanitizeBaseFileName(raw: String): String {
    val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
    return cleaned.ifBlank { "mio_image" }.take(64)
  }

  private const val MIME_WEBP = "image/webp"
}
