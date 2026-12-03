package com.example.ui.settings

import android.content.Context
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
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.data.local.LocalMomentEntity
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun AddMomentDialog(
  ownerUid: String,
  imageUri: Uri,
  onDismiss: () -> Unit,
  onSaveMoment: (imagePath: String, caption: String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var caption by rememberSaveable { mutableStateOf("") }
  var isSaving by remember { mutableStateOf(false) }
  var saveError by remember { mutableStateOf<String?>(null) }

  val previewBitmap = remember(imageUri) {
    decodeSampledBitmapFromUri(context, imageUri, 900)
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
              bitmap = previewBitmap.asImageBitmap(),
              contentDescription = MioCopy.ADD_MOMENT_TITLE,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            CircularProgressIndicator(color = MioColors.RoseAccent)
          }
        }

        OutlinedTextField(
          value = caption,
          onValueChange = { caption = it.take(MioConstants.MAX_MOMENT_CAPTION_LENGTH) },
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
          isSaving = true
          saveError = null
          scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
              saveMomentImageLocally(context, ownerUid, imageUri)
            }
            if (savedPath != null) {
              onSaveMoment(savedPath, caption.trim())
              onDismiss()
            } else {
              isSaving = false
              saveError = "Could not save this photo locally. Please try another image."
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
          text = if (isSaving) "Saving..." else MioCopy.ADD_MOMENT_CTA,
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
  moment: LocalMomentEntity,
  onDismiss: () -> Unit,
  onDelete: () -> Unit,
) {
  val bitmap = remember(moment.imagePath) {
    runCatching {
      val file = File(moment.imagePath)
      if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }.getOrNull()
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
          } else {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "Photo unavailable on device",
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
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
      ) {
        Text("Close", color = MioColors.PrimaryText)
      }
    },
  )
}

private fun decodeSampledBitmapFromUri(
  context: Context,
  uri: Uri,
  maxDimension: Int,
): Bitmap? {
  return runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, bounds)
    }
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
      sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    context.contentResolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, decodeOpts)
    }
  }.getOrNull()
}

private fun saveMomentImageLocally(
  context: Context,
  ownerUid: String,
  uri: Uri,
): String? {
  return runCatching {
    val bitmap = decodeSampledBitmapFromUri(context, uri, MioConstants.MOMENT_IMAGE_MAX_DIM)
      ?: return@runCatching null
    val dir = File(context.filesDir, "moments/$ownerUid")
    if (!dir.exists()) {
      dir.mkdirs()
    }
    val file = File(dir, "moment_${UUID.randomUUID()}.jpg")
    FileOutputStream(file).use { output ->
      bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)
      output.flush()
    }
    file.absolutePath
  }.getOrNull()
}
