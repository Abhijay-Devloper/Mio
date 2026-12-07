package com.example.data.remote

import android.util.Log
import com.example.core.config.MioConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class CloudinaryUploadResult(
  val secureUrl: String,
  val publicId: String,
)

interface ImageUploadService {
  suspend fun uploadImage(
    jpegBytes: ByteArray,
    fileName: String,
  ): Result<String>

  suspend fun uploadImageFile(
    file: File,
    fileName: String,
    mimeType: String = "image/webp",
  ): Result<String> = withContext(Dispatchers.IO) {
    val bytes = runCatching { file.readBytes() }.getOrElse { return@withContext Result.failure(it) }
    uploadImage(bytes, fileName)
  }

  suspend fun uploadImageFileWithMetadata(
    file: File,
    fileName: String,
    mimeType: String = "image/webp",
  ): Result<CloudinaryUploadResult> = Result.failure(
    UnsupportedOperationException("Metadata upload not implemented")
  )
}

class CloudinaryImageUploader(
  private val okHttpClient: OkHttpClient = defaultClient(),
  private val uploadUrl: String = MioConstants.CLOUDINARY_UPLOAD_URL,
  private val uploadPreset: String = MioConstants.CLOUDINARY_UPLOAD_PRESET,
) : ImageUploadService {

  override suspend fun uploadImage(
    jpegBytes: ByteArray,
    fileName: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      require(jpegBytes.isNotEmpty() && jpegBytes.size <= MAX_UPLOAD_BYTES) {
        "Image size must be under 8 MB."
      }
      val safeFileName = fileName.trim().ifBlank { "mio_upload.jpg" }
      executeUpload(
        fileName = safeFileName,
        body = jpegBytes.toRequestBody(JPEG_MEDIA_TYPE),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: IOException) {
      Log.w(TAG, "Cloudinary network error: ${e.javaClass.simpleName}")
      Result.failure(IllegalStateException("Network error while uploading photo. Check your connection and retry."))
    } catch (e: Exception) {
      Log.w(TAG, "Cloudinary upload failure: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun uploadImageFile(
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    try {
      require(file.exists() && file.isFile) {
        "Could not process this photo. Please try another image."
      }
      val fileSize = file.length()
      require(fileSize in 1L..MAX_UPLOAD_BYTES.toLong()) {
        "Image size must be under 8 MB."
      }
      val safeFileName = fileName.trim().ifBlank { "mio_upload.webp" }
      val mediaType = runCatching { mimeType.toMediaType() }.getOrElse { WEBP_MEDIA_TYPE }
      executeUpload(
        fileName = safeFileName,
        body = file.asRequestBody(mediaType),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: IOException) {
      Log.w(TAG, "Cloudinary network error: ${e.javaClass.simpleName}")
      Result.failure(IllegalStateException("Network error while uploading photo. Check your connection and retry."))
    } catch (e: Exception) {
      Log.w(TAG, "Cloudinary upload failure: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  override suspend fun uploadImageFileWithMetadata(
    file: File,
    fileName: String,
    mimeType: String,
  ): Result<CloudinaryUploadResult> = withContext(Dispatchers.IO) {
    try {
      require(file.exists() && file.isFile) {
        "Could not process this photo. Please try another image."
      }
      val fileSize = file.length()
      require(fileSize in 1L..MAX_UPLOAD_BYTES.toLong()) {
        "Image size must be under 8 MB."
      }
      val safeFileName = fileName.trim().ifBlank { "mio_upload.webp" }
      val mediaType = runCatching { mimeType.toMediaType() }.getOrElse { WEBP_MEDIA_TYPE }
      executeUploadWithMetadata(
        fileName = safeFileName,
        body = file.asRequestBody(mediaType),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: IOException) {
      Log.w(TAG, "Cloudinary network error: ${e.javaClass.simpleName}")
      Result.failure(IllegalStateException("Network error while uploading photo. Check your connection and retry."))
    } catch (e: Exception) {
      Log.w(TAG, "Cloudinary upload failure: ${e.javaClass.simpleName}")
      Result.failure(e)
    }
  }

  private fun executeUpload(
    fileName: String,
    body: RequestBody,
  ): Result<String> {
    val rawBodyResult = postUploadRequest(fileName, body)
    return rawBodyResult.mapCatching { rawBody ->
      parseCloudinarySecureUrl(rawBody)
        ?: throw IllegalStateException("Image upload did not return a valid URL. Please try again.")
    }
  }

  private fun executeUploadWithMetadata(
    fileName: String,
    body: RequestBody,
  ): Result<CloudinaryUploadResult> {
    val rawBodyResult = postUploadRequest(fileName, body)
    return rawBodyResult.mapCatching { rawBody ->
      parseCloudinaryUploadResult(rawBody)
        ?: throw IllegalStateException("Image upload did not return a valid URL. Please try again.")
    }
  }

  private fun postUploadRequest(
    fileName: String,
    body: RequestBody,
  ): Result<String> {
    val requestBody = MultipartBody.Builder()
      .setType(MultipartBody.FORM)
      .addFormDataPart("upload_preset", uploadPreset)
      .addFormDataPart(
        name = "file",
        filename = fileName,
        body = body,
      )
      .build()

    val request = Request.Builder()
      .url(uploadUrl)
      .post(requestBody)
      .build()

    return okHttpClient.newCall(request).execute().use { response ->
      val rawBody = response.body?.string().orEmpty()
      if (!response.isSuccessful) {
        Log.w(TAG, "Cloudinary upload HTTP error: ${response.code}")
        return Result.failure(
          IllegalStateException("Unable to upload photo right now. Please try again.")
        )
      }
      Result.success(rawBody)
    }
  }

  companion object {
    private const val TAG = "CloudinaryUploader"
    private const val MAX_UPLOAD_BYTES = 8 * 1024 * 1024
    private const val MAX_URL_LENGTH = 1024
    private const val MAX_PUBLIC_ID_LENGTH = 256
    private val JPEG_MEDIA_TYPE = "image/jpeg".toMediaType()
    private val WEBP_MEDIA_TYPE = "image/webp".toMediaType()

    private fun defaultClient(): OkHttpClient {
      return OkHttpClient.Builder()
        .connectTimeout(MioConstants.CLOUDINARY_UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(MioConstants.CLOUDINARY_UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(MioConstants.CLOUDINARY_UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()
    }

    internal fun parseCloudinarySecureUrl(jsonBody: String): String? {
      if (jsonBody.isBlank()) return null
      return runCatching {
        val obj = JSONObject(jsonBody)
        val url = obj.optString("secure_url", "").trim()
        url.takeIf { it.startsWith("https://") && it.length <= MAX_URL_LENGTH }
      }.getOrNull()
    }

    internal fun parseCloudinaryUploadResult(jsonBody: String): CloudinaryUploadResult? {
      if (jsonBody.isBlank()) return null
      return runCatching {
        val obj = JSONObject(jsonBody)
        val url = obj.optString("secure_url", "").trim()
        val publicId = obj.optString("public_id", "").trim()
        if (
          url.startsWith("https://") &&
          url.length <= MAX_URL_LENGTH &&
          publicId.length in 1..MAX_PUBLIC_ID_LENGTH
        ) {
          CloudinaryUploadResult(secureUrl = url, publicId = publicId)
        } else {
          null
        }
      }.getOrNull()
    }
  }
}
