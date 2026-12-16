package com.example.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.PreparedImageUpload
import com.example.core.media.WebpImageCompressor
import com.example.data.model.UserProfile
import com.example.ui.components.ProfileCardBannerBackground
import com.example.ui.components.ProfileCardCircularAvatar
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun EditProfileScreen(
  profile: UserProfile,
  initialBio: String,
  profilePhotoPath: String?,
  profileBannerPath: String?,
  isSubmitting: Boolean,
  actionError: String?,
  onBack: () -> Unit,
  onOpenCategoryPicker: () -> Unit,
  onUploadProfilePhoto: suspend (PreparedImageUpload) -> Result<String>,
  onUploadProfileBanner: suspend (PreparedImageUpload) -> Result<String>,
  onSetProfilePhotoPath: (String?) -> Unit,
  onSetProfileBannerPath: (String?) -> Unit,
  onSave: (displayName: String, bio: String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var displayName by rememberSaveable(profile.uid) { mutableStateOf(profile.displayName) }
  var bio by rememberSaveable(profile.uid) {
    mutableStateOf(if (profile.bio.isNotBlank()) profile.bio else initialBio)
  }

  var avatarUploadStage by remember { mutableStateOf(ImageUploadStage.IDLE) }
  var bannerUploadStage by remember { mutableStateOf(ImageUploadStage.IDLE) }
  var uploadError by rememberSaveable { mutableStateOf<String?>(null) }

  val isUploadingPhoto = avatarUploadStage != ImageUploadStage.IDLE
  val isUploadingBanner = bannerUploadStage != ImageUploadStage.IDLE
  val isUploadingAny = isUploadingPhoto || isUploadingBanner
  val activeStage = if (isUploadingPhoto) avatarUploadStage else bannerUploadStage
  val stageLabel = when (activeStage) {
    ImageUploadStage.COMPRESSING -> MioCopy.IMAGE_STATUS_COMPRESSING
    ImageUploadStage.UPLOADING -> MioCopy.IMAGE_STATUS_UPLOADING
    ImageUploadStage.IDLE -> null
  }

  val profilePhotoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri: Uri? ->
    if (uri != null && avatarUploadStage == ImageUploadStage.IDLE) {
      scope.launch {
        uploadError = null
        avatarUploadStage = ImageUploadStage.COMPRESSING
        val prepResult = WebpImageCompressor.prepareForUpload(
          context = context,
          uri = uri,
          baseFileName = "avatar_${profile.uid}",
          maxEdgePx = MioConstants.AVATAR_IMAGE_MAX_DIM,
        )
        if (prepResult.isFailure) {
          avatarUploadStage = ImageUploadStage.IDLE
          uploadError = MioCopy.IMAGE_COMPRESS_ERROR
          return@launch
        }

        val prepared = prepResult.getOrThrow()
        try {
          avatarUploadStage = ImageUploadStage.UPLOADING
          onUploadProfilePhoto(prepared)
            .onSuccess {
              val savedLocalPath = withContext(Dispatchers.IO) {
                runCatching {
                  context.filesDir.listFiles()?.forEach { existing ->
                    if (existing.name.startsWith("profile_photo")) existing.delete()
                  }
                  val ext = prepared.file.extension.ifBlank { "webp" }
                  val file = File(context.filesDir, "profile_photo_${System.currentTimeMillis()}.$ext")
                  prepared.file.copyTo(file, overwrite = true)
                  file.absolutePath
                }.getOrNull()
              }
              if (savedLocalPath != null) {
                onSetProfilePhotoPath(savedLocalPath)
              }
            }
            .onFailure { err ->
              uploadError = err.message
                ?.takeIf { it.isNotBlank() && !it.contains("Exception") }
                ?: MioCopy.PROFILE_PHOTO_UPLOAD_ERROR
            }
        } finally {
          withContext(Dispatchers.IO) { prepared.cleanup() }
          avatarUploadStage = ImageUploadStage.IDLE
        }
      }
    }
  }

  val profileBannerPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri: Uri? ->
    if (uri != null && bannerUploadStage == ImageUploadStage.IDLE) {
      scope.launch {
        uploadError = null
        bannerUploadStage = ImageUploadStage.COMPRESSING
        val prepResult = WebpImageCompressor.prepareForUpload(
          context = context,
          uri = uri,
          baseFileName = "banner_${profile.uid}",
          maxEdgePx = MioConstants.MOMENT_IMAGE_MAX_DIM,
        )
        if (prepResult.isFailure) {
          bannerUploadStage = ImageUploadStage.IDLE
          uploadError = MioCopy.IMAGE_COMPRESS_ERROR
          return@launch
        }

        val prepared = prepResult.getOrThrow()
        try {
          bannerUploadStage = ImageUploadStage.UPLOADING
          onUploadProfileBanner(prepared)
            .onSuccess {
              val savedLocalPath = withContext(Dispatchers.IO) {
                runCatching {
                  context.filesDir.listFiles()?.forEach { existing ->
                    if (existing.name.startsWith("profile_banner")) existing.delete()
                  }
                  val ext = prepared.file.extension.ifBlank { "webp" }
                  val file = File(context.filesDir, "profile_banner_${System.currentTimeMillis()}.$ext")
                  prepared.file.copyTo(file, overwrite = true)
                  file.absolutePath
                }.getOrNull()
              }
              if (savedLocalPath != null) {
                onSetProfileBannerPath(savedLocalPath)
              }
            }
            .onFailure { err ->
              uploadError = err.message
                ?.takeIf { it.isNotBlank() && !it.contains("Exception") }
                ?: MioCopy.PROFILE_BANNER_UPLOAD_ERROR
            }
        } finally {
          withContext(Dispatchers.IO) { prepared.cleanup() }
          bannerUploadStage = ImageUploadStage.IDLE
        }
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .imePadding(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Top bar
    Surface(
      color = MioColors.PureBlack,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .statusBarsPadding()
          .widthIn(max = 600.dp)
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.sm, vertical = MioSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
        ) {
          IconButton(
            onClick = onBack,
            enabled = !isUploadingAny && !isSubmitting,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("edit_profile_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = "Back",
              tint = MioColors.PrimaryText,
            )
          }
          Text(
            text = MioCopy.EDIT_PROFILE_TITLE,
            style = MaterialTheme.typography.titleLarge,
            color = MioColors.PrimaryText,
            fontWeight = FontWeight.Bold,
          )
        }

        if (isSubmitting) {
          Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(
              color = MioColors.RoseAccent,
              strokeWidth = 2.dp,
              modifier = Modifier.size(20.dp),
            )
          }
        } else {
          TextButton(
            onClick = { onSave(displayName, bio) },
            enabled = displayName.isNotBlank() && !isUploadingAny,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("save_profile_button"),
          ) {
            Text(
              text = "Save",
              color = if (displayName.isNotBlank() && !isUploadingAny) {
                MioColors.RoseAccent
              } else {
                MioColors.MutedText.copy(alpha = 0.4f)
              },
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .widthIn(max = 600.dp)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
      verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
    ) {
      val combinedError = uploadError ?: actionError
      if (!combinedError.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(MioRadii.md),
          color = MioColors.DangerEmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = combinedError,
            color = MioColors.DangerEmber,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(MioSpacing.sm),
          )
        }
      }

      // Layered cover + avatar preview
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(140.dp)
          .clip(RoundedCornerShape(MioRadii.lg))
          .background(MioColors.CardSurface)
          .border(1.dp, MioColors.SubtleBorder, RoundedCornerShape(MioRadii.lg)),
      ) {
        ProfileCardBannerBackground(
          localBannerPath = profileBannerPath,
          remoteBannerUrl = profile.bannerUrl,
          contentDescription = "Card Background",
          bannerHeight = 140.dp,
          modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isUploadingAny) {
              profileBannerPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
        )

        Box(
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = MioSpacing.md, bottom = MioSpacing.sm),
        ) {
          ProfileCardCircularAvatar(
            localAvatarPath = profilePhotoPath,
            remoteAvatarUrl = profile.resolvedAvatarUrl(),
            contentDescription = "Profile Photo",
            size = 76.dp,
            onClick = if (!isUploadingAny) {
              {
                profilePhotoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              }
            } else null,
          )

          if (isUploadingAny) {
            Box(
              modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(MioColors.PureBlack.copy(alpha = 0.65f)),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(
                color = MioColors.RoseAccent,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(24.dp),
              )
            }
          }
        }
      }

      if (stageLabel != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          CircularProgressIndicator(
            color = MioColors.RoseAccent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.size(MioSpacing.xs))
          Text(
            text = stageLabel,
            color = MioColors.RoseAccent,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("avatar_upload_progress_label"),
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          TextButton(
            onClick = {
              profilePhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("edit_profile_photo_button"),
          ) {
            Text("Edit photo", color = MioColors.RoseAccent, fontWeight = FontWeight.SemiBold)
          }
          TextButton(
            onClick = {
              profileBannerPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("edit_profile_banner_button"),
          ) {
            Text("Edit card background", color = MioColors.RoseAccent, fontWeight = FontWeight.SemiBold)
          }
        }
      }

      // Profile details fields
      Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Name",
          color = MioColors.MutedText,
          style = MaterialTheme.typography.labelMedium,
        )
        OutlinedTextField(
          value = displayName,
          onValueChange = { displayName = it.take(MioConstants.MAX_DISPLAY_NAME_LENGTH) },
          singleLine = true,
          textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MioColors.RoseAccent,
            unfocusedBorderColor = MioColors.SubtleBorder,
            focusedContainerColor = MioColors.CardSurface,
            unfocusedContainerColor = MioColors.CardSurface,
            focusedTextColor = MioColors.PrimaryText,
            unfocusedTextColor = MioColors.PrimaryText,
          ),
          shape = RoundedCornerShape(MioRadii.md),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_display_name_input"),
        )
      }

      Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Bio",
          color = MioColors.MutedText,
          style = MaterialTheme.typography.labelMedium,
        )
        OutlinedTextField(
          value = bio,
          onValueChange = { bio = it.take(200) },
          minLines = 3,
          maxLines = 4,
          textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
          placeholder = { Text("Add a warm note about yourself...", color = MioColors.MutedText) },
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MioColors.RoseAccent,
            unfocusedBorderColor = MioColors.SubtleBorder,
            focusedContainerColor = MioColors.CardSurface,
            unfocusedContainerColor = MioColors.CardSurface,
            focusedTextColor = MioColors.PrimaryText,
            unfocusedTextColor = MioColors.PrimaryText,
          ),
          shape = RoundedCornerShape(MioRadii.md),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("edit_bio_input"),
        )
        Text(
          text = "${bio.length}/200",
          style = MaterialTheme.typography.labelSmall,
          color = MioColors.MutedText,
          modifier = Modifier.align(Alignment.End),
        )
      }

      // Profile detail rows (matching Image 4 row style)
      HorizontalDivider(color = MioColors.SubtleBorder.copy(alpha = 0.6f))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 56.dp)
          .clip(RoundedCornerShape(MioRadii.sm))
          .clickable(enabled = !isUploadingAny, onClick = onOpenCategoryPicker)
          .padding(horizontal = MioSpacing.xxs, vertical = MioSpacing.sm)
          .testTag("edit_profile_category_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = MioCopy.EDIT_PROFILE_CATEGORY_LABEL,
          style = MaterialTheme.typography.bodyLarge,
          color = MioColors.PrimaryText,
          modifier = Modifier.weight(1f),
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
        ) {
          Text(
            text = profile.category.ifBlank { MioCopy.EDIT_PROFILE_CATEGORY_EMPTY },
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .widthIn(max = 180.dp)
              .testTag("edit_profile_category_value"),
          )
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = "Choose category",
            tint = MioColors.MutedText,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      HorizontalDivider(color = MioColors.SubtleBorder.copy(alpha = 0.6f))
      Spacer(Modifier.height(MioSpacing.md))
    }
  }
}
