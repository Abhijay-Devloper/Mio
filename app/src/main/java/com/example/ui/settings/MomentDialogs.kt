package com.example.ui.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.PreparedImageUpload
import com.example.core.media.WebpImageCompressor
import com.example.data.model.MomentItem
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun AddMomentDialog(
  ownerUid: String,
  imageUri: Uri,
  onDismiss: () -> Unit,
  onSaveMoment: suspend (
    momentId: String,
    localPath: String,
    preparedUpload: PreparedImageUpload,
    caption: String,
  ) -> Result<Unit>,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var caption by rememberSaveable { mutableStateOf("") }
  var uploadStage by remember { mutableStateOf(ImageUploadStage.IDLE) }
  val isSaving = uploadStage != ImageUploadStage.IDLE
  var saveError by remember { mutableStateOf<String?>(null) }

  val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = imageUri) {
    value = WebpImageCompressor.decodeSampledPreview(context, imageUri, 900)
  }

  val stageLabel = when (uploadStage) {
    ImageUploadStage.COMPRESSING -> MioCopy.IMAGE_STATUS_COMPRESSING
    ImageUploadStage.UPLOADING -> MioCopy.IMAGE_STATUS_UPLOADING
    ImageUploadStage.IDLE -> null
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    containerColor = MioColors.CardSurface,
    title = {
      Text(
        text = MioCopy.ADD_MOMENT_TITLE,
        style = MaterialTheme.typography.titleLarge,
        color = MioColors.PrimaryText,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(MioRadii.md))
            .background(MioColors.PureBlack)
            .border(1.dp, MioColors.SubtleBorder, RoundedCornerShape(MioRadii.md)),
          contentAlignment = Alignment.Center,
        ) {
          if (previewBitmap != null) {
            Image(
              bitmap = previewBitmap!!.asImageBitmap(),
              contentDescription = MioCopy.ADD_MOMENT_TITLE,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            CircularProgressIndicator(color = MioColors.RoseAccent)
          }

          if (stageLabel != null) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(MioColors.PureBlack.copy(alpha = 0.65f)),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
              ) {
                CircularProgressIndicator(
                  color = MioColors.RoseAccent,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = stageLabel,
                  style = MaterialTheme.typography.labelLarge,
                  color = MioColors.PrimaryText,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.testTag("moment_upload_progress_label"),
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = caption,
          onValueChange = { caption = it.take(MioConstants.MAX_MOMENT_CAPTION_LENGTH) },
          enabled = !isSaving,
          placeholder = {
            Text(MioCopy.ADD_MOMENT_HINT, color = MioColors.MutedText)
          },
          maxLines = 3,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MioColors.RoseAccent,
            unfocusedBorderColor = MioColors.SubtleBorder,
            focusedTextColor = MioColors.PrimaryText,
            unfocusedTextColor = MioColors.PrimaryText,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("add_moment_caption_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = MioCopy.PROFILE_EMPTY_MOMENTS_BODY,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
          Text(
            text = "${caption.length}/${MioConstants.MAX_MOMENT_CAPTION_LENGTH}",
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }

        saveError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.bodySmall,
            color = MioColors.DangerEmber,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (isSaving) return@Button
          uploadStage = ImageUploadStage.COMPRESSING
          saveError = null
          scope.launch {
            val momentId = UUID.randomUUID().toString().replace("-", "")
            val prepResult = WebpImageCompressor.prepareForUpload(
              context = context,
              uri = imageUri,
              baseFileName = "moment_$momentId",
              maxEdgePx = MioConstants.MOMENT_IMAGE_MAX_DIM,
            )
            if (prepResult.isFailure) {
              uploadStage = ImageUploadStage.IDLE
              saveError = MioCopy.IMAGE_COMPRESS_ERROR
              return@launch
            }

            val prepared = prepResult.getOrThrow()
            try {
              val localPath = withContext(Dispatchers.IO) {
                runCatching {
                  val dir = File(context.filesDir, "moments/$ownerUid")
                  if (!dir.exists()) {
                    dir.mkdirs()
                  }
                  val ext = prepared.file.extension.ifBlank { "webp" }
                  val localFile = File(dir, "moment_$momentId.$ext")
                  prepared.file.copyTo(localFile, overwrite = true)
                  localFile.absolutePath
                }.getOrNull()
              }
              if (localPath == null) {
                saveError = MioCopy.IMAGE_COMPRESS_ERROR
                return@launch
              }

              uploadStage = ImageUploadStage.UPLOADING
              val uploadResult = onSaveMoment(momentId, localPath, prepared, caption.trim())
              uploadResult.onSuccess {
                onDismiss()
              }.onFailure { err ->
                saveError = err.message?.takeIf { it.isNotBlank() && !it.contains("Exception") }
                  ?: MioCopy.MOMENT_UPLOAD_ERROR
              }
            } finally {
              withContext(Dispatchers.IO) {
                prepared.cleanup()
              }
              uploadStage = ImageUploadStage.IDLE
            }
          }
        },
        enabled = previewBitmap != null && !isSaving,
        colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
        modifier = Modifier
          .heightIn(min = MioSpacing.minTouchTarget)
          .testTag("confirm_add_moment_button"),
      ) {
        Text(
          text = stageLabel ?: MioCopy.ADD_MOMENT_CTA,
          color = MioColors.PureBlack,
          fontWeight = FontWeight.Bold,
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
      ) {
        Text("Cancel", color = MioColors.MutedText)
      }
    },
  )
}

@Composable
fun MomentViewerDialog(
  moment: MomentItem,
  onDismiss: () -> Unit,
  isReadOnly: Boolean = false,
  onDelete: (() -> Unit)? = null,
) {
  val bitmap = remember(moment.localImagePath) {
    if (moment.localImagePath.isNotBlank()) {
      runCatching {
        val file = File(moment.localImagePath)
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
      }.getOrNull()
    } else null
  }
  val formattedDate = remember(moment.createdAtMs) {
    SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(moment.createdAtMs))
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = MioColors.CardSurface,
    title = {
      Text(
        text = formattedDate,
        style = MaterialTheme.typography.titleMedium,
        color = MioColors.MutedText,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
      ) {
        Surface(
          shape = RoundedCornerShape(MioRadii.md),
          color = MioColors.PureBlack,
          border = BorderStroke(1.dp, MioColors.SubtleBorder),
          modifier = Modifier
            .fillMaxWidth()
            .height(280.dp),
        ) {
          if (bitmap != null) {
            Image(
              bitmap = bitmap.asImageBitmap(),
              contentDescription = moment.caption.ifBlank { "Moment" },
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else if (moment.imageUrl.isNotBlank()) {
            AsyncImage(
              model = moment.imageUrl,
              contentDescription = moment.caption.ifBlank { "Moment" },
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "Photo unavailable",
                style = MaterialTheme.typography.bodySmall,
                color = MioColors.MutedText,
              )
            }
          }
        }

        if (moment.caption.isNotBlank()) {
          Text(
            text = moment.caption,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.PrimaryText,
          )
        }
      }
    },
    confirmButton = {
      if (!isReadOnly && onDelete != null) {
        TextButton(
          onClick = {
            onDelete()
            onDismiss()
          },
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("delete_moment_button"),
        ) {
          Text(
            text = MioCopy.DELETE_MOMENT_CTA,
            color = MioColors.DangerEmber,
            fontWeight = FontWeight.SemiBold,
          )
        }
      } else {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Close", color = MioColors.PrimaryText)
        }
      }
    },
    dismissButton = if (!isReadOnly && onDelete != null) {
      {
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Close", color = MioColors.PrimaryText)
        }
      }
    } else null,
  )
}
