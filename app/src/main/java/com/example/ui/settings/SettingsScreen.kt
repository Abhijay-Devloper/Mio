package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.media.ImageUploadStage
import com.example.core.media.PreparedImageUpload
import com.example.core.media.WebpImageCompressor
import com.example.data.local.MioUserSettings
import com.example.data.model.BlockRecord
import com.example.data.model.MomentItem
import com.example.data.model.UserProfile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.CircularProgressIndicator
import com.example.ui.components.ImageCardData
import com.example.ui.components.LiquidGlassPillSurface
import com.example.ui.components.LocalMomentOverlayController
import com.example.ui.components.ProfileCardBannerBackground
import com.example.ui.components.ProfileCardCircularAvatar
import com.example.ui.components.WigglingCards
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  profile: UserProfile,
  keyFingerprint: String,
  settings: MioUserSettings,
  blockedUsers: List<BlockRecord> = emptyList(),
  activeMipPartnerName: String? = null,
  connectionsCount: Int = 0,
  moments: List<MomentItem> = emptyList(),
  isSubmitting: Boolean,
  actionError: String?,
  contentPadding: PaddingValues,
  onAddMoment: suspend (
    momentId: String,
    localPath: String,
    preparedUpload: PreparedImageUpload,
    caption: String,
  ) -> Result<Unit> = { _, _, _, _ -> Result.success(Unit) },
  onDeleteMoment: (MomentItem) -> Unit = {},
  onUploadProfilePhoto: suspend (PreparedImageUpload) -> Result<String> = { Result.success("") },
  onUploadProfileBanner: suspend (PreparedImageUpload) -> Result<String> = { Result.success("") },
  onUpdateDisplayName: (String) -> Unit,
  onUpdateProfile: (displayName: String, bio: String, photoUrl: String) -> Unit = { _, _, _ -> },
  onChangeUsername: (oldName: String, newName: String, onSuccess: () -> Unit) -> Unit = { _, _, _ -> },
  onCheckUsername: (String, (Boolean) -> Unit) -> Unit = { _, cb -> cb(true) },
  onUnblockUser: (String) -> Unit = {},
  onUnlinkMip: () -> Unit = {},
  onToggleHaptics: (Boolean) -> Unit,
  onToggleSounds: (Boolean) -> Unit,
  onToggleShowOnlineStatus: (Boolean) -> Unit,
  onSetWallpaperPath: (String?) -> Unit,
  onSetBio: (String) -> Unit = {},
  onSetProfilePhotoPath: (String?) -> Unit = {},
  onSetProfileBannerPath: (String?) -> Unit = {},
  onSetLastActiveEnabled: (Boolean) -> Unit = {},
  onSetActiveNowEnabled: (Boolean) -> Unit = {},
  onSetReadReceiptsEnabled: (Boolean) -> Unit = {},
  onSetTypingIndicatorEnabled: (Boolean) -> Unit = {},
  onSetWhoCanMessageMe: (String) -> Unit = {},
  onToggleRestrictedUsername: (String) -> Unit = {},
  onSetDisappearingTimer: (String) -> Unit = {},
  onSetScheduledMessagesEnabled: (Boolean) -> Unit = {},
  onSetMediaAutoDownload: (String) -> Unit = {},
  onSetWhoCanCallMe: (String) -> Unit = {},
  onSetCallDataSaverEnabled: (Boolean) -> Unit = {},
  onSetCallRingtone: (String) -> Unit = {},
  onSetNotificationsEnabled: (Boolean) -> Unit = {},
  onSetCallNotificationsEnabled: (Boolean) -> Unit = {},
  onSetMipNotificationSounds: (Boolean) -> Unit = {},
  onSetMipRingtoneSounds: (Boolean) -> Unit = {},
  onSetMipHelloTune: (Boolean) -> Unit = {},
  onSetAppLockEnabled: (Boolean) -> Unit = {},
  onSetAppLockType: (String) -> Unit = {},
  onSetAppLockPin: (String) -> Unit = {},
  onOpenPrivacy: () -> Unit,
  onOpenTerms: () -> Unit,
  onSignOut: () -> Unit,
  onDeleteAccount: () -> Unit,
  onToggleIsPrivate: (Boolean) -> Unit = {},
  onSetSaveToGalleryDefault: (Boolean) -> Unit = {},
  onOpenEditProfile: () -> Unit = {},
  onOpenCategoryPicker: () -> Unit = {},
  isPageActive: Boolean = true,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  // Navigation mode within settings: null = Profile page; false = Settings list; true = Subcategory
  var inSettingsMode by rememberSaveable { mutableStateOf(false) }
  var activeCategory by rememberSaveable { mutableStateOf<SettingsSectionKey?>(null) }

  // Dialog states
  var showChangeUsernameDialog by rememberSaveable { mutableStateOf(false) }
  var pendingUnblockTarget by remember { mutableStateOf<BlockRecord?>(null) }
  var showAppLockDialog by rememberSaveable { mutableStateOf(false) }
  var showDeleteStepOne by rememberSaveable { mutableStateOf(false) }
  var showDeleteStepTwo by rememberSaveable { mutableStateOf(false) }
  var deleteConfirmText by rememberSaveable { mutableStateOf("") }
  var pendingWallpaperUri by remember { mutableStateOf<Uri?>(null) }
  var pendingMomentUri by remember { mutableStateOf<Uri?>(null) }
  var selectedMoment by remember { mutableStateOf<MomentItem?>(null) }
  var avatarUploadStage by remember { mutableStateOf(ImageUploadStage.IDLE) }
  var avatarUploadError by rememberSaveable { mutableStateOf<String?>(null) }
  var momentLimitNotice by rememberSaveable { mutableStateOf<String?>(null) }

  val wallpaperPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      pendingWallpaperUri = uri
    }
  }

  val momentPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      pendingMomentUri = uri
    }
  }

  val profilePhotoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null && avatarUploadStage == ImageUploadStage.IDLE) {
      scope.launch {
        avatarUploadError = null
        avatarUploadStage = ImageUploadStage.COMPRESSING
        val prepResult = WebpImageCompressor.prepareForUpload(
          context = context,
          uri = uri,
          baseFileName = "avatar_${profile.uid}",
          maxEdgePx = MioConstants.AVATAR_IMAGE_MAX_DIM,
        )
        if (prepResult.isFailure) {
          avatarUploadStage = ImageUploadStage.IDLE
          avatarUploadError = MioCopy.IMAGE_COMPRESS_ERROR
          return@launch
        }

        val prepared = prepResult.getOrThrow()
        try {
          avatarUploadStage = ImageUploadStage.UPLOADING
          val uploadResult = onUploadProfilePhoto(prepared)
          uploadResult.onSuccess {
            val savedLocalPath = withContext(Dispatchers.IO) {
              runCatching {
                context.filesDir.listFiles()?.forEach { existing ->
                  if (existing.name.startsWith("profile_photo")) {
                    existing.delete()
                  }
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
          }.onFailure { err ->
            avatarUploadError = err.message
              ?.takeIf { it.isNotBlank() && !it.contains("Exception") }
              ?: MioCopy.PROFILE_PHOTO_UPLOAD_ERROR
          }
        } finally {
          withContext(Dispatchers.IO) {
            prepared.cleanup()
          }
          avatarUploadStage = ImageUploadStage.IDLE
        }
      }
    }
  }

  // Handle system back navigation inside Settings
  BackHandler(enabled = isPageActive && inSettingsMode) {
    if (activeCategory != null) {
      activeCategory = null
    } else {
      inSettingsMode = false
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Top App Bar
    Surface(
      color = MioColors.PureBlack,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        if (inSettingsMode && activeCategory == null) {
          Box(
            modifier = Modifier
              .statusBarsPadding()
              .widthIn(max = 600.dp)
              .fillMaxWidth()
              .padding(horizontal = MioSpacing.sm, vertical = MioSpacing.xs),
          ) {
            IconButton(
              onClick = { inSettingsMode = false },
              modifier = Modifier
                .align(Alignment.CenterStart)
                .testTag("settings_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                tint = MioColors.PrimaryText,
              )
            }
            Text(
              text = "Settings",
              style = MaterialTheme.typography.titleLarge,
              color = MioColors.PrimaryText,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.align(Alignment.Center),
            )
          }
          HorizontalDivider(
            thickness = 0.75.dp,
            color = MioColors.SubtleBorder.copy(alpha = 0.45f),
          )
        } else {
          Row(
            modifier = Modifier
              .statusBarsPadding()
              .widthIn(max = 600.dp)
              .fillMaxWidth()
              .padding(horizontal = MioSpacing.md, vertical = MioSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            if (inSettingsMode) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
              ) {
                IconButton(
                  onClick = {
                    if (activeCategory != null) activeCategory = null
                    else inSettingsMode = false
                  },
                  modifier = Modifier.testTag("settings_back_button"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = MioColors.PrimaryText,
                  )
                }
                Text(
                  text = activeCategory?.title ?: "Settings",
                  style = MaterialTheme.typography.titleLarge,
                  color = MioColors.PrimaryText,
                  fontWeight = FontWeight.Bold,
                )
              }
            } else {
              Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineMedium,
                color = MioColors.PrimaryText,
                fontWeight = FontWeight.Bold,
              )

              // Top Right Settings Button on Profile Page with Liquid Glass rim
              IconButton(
                onClick = { inSettingsMode = true },
                modifier = Modifier
                  .size(44.dp)
                  .clip(CircleShape)
                  .background(
                    Brush.verticalGradient(
                      colors = listOf(MioColors.GlassSurfaceElevated, MioColors.GlassBarDeep)
                    )
                  )
                  .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                      colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
                    ),
                    shape = CircleShape,
                  )
                  .testTag("profile_top_right_settings_button"),
              ) {
                Icon(
                  painter = painterResource(id = R.drawable.ic_settings_sliders),
                  contentDescription = "Settings",
                  tint = MioColors.PrimaryText,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
          }
        }
      }
    }

    val combinedError = avatarUploadError ?: momentLimitNotice ?: actionError
    val activeUploadStage = avatarUploadStage
    if (activeUploadStage != ImageUploadStage.IDLE) {
      val stageLabel = when (activeUploadStage) {
        ImageUploadStage.COMPRESSING -> MioCopy.IMAGE_STATUS_COMPRESSING
        ImageUploadStage.UPLOADING -> MioCopy.IMAGE_STATUS_UPLOADING
        ImageUploadStage.IDLE -> ""
      }
      Surface(
        shape = RoundedCornerShape(MioRadii.md),
        color = MioColors.CardSurface,
        border = BorderStroke(1.dp, MioColors.RoseAccent.copy(alpha = 0.45f)),
        modifier = Modifier
          .widthIn(max = 600.dp)
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md, vertical = 4.dp),
      ) {
        Row(
          modifier = Modifier.padding(MioSpacing.sm),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(MioSpacing.sm),
        ) {
          CircularProgressIndicator(
            color = MioColors.RoseAccent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = stageLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.PrimaryText,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }

    if (combinedError != null) {
      Surface(
        shape = RoundedCornerShape(MioRadii.md),
        color = MioColors.DangerEmber.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.5f)),
        modifier = Modifier
          .widthIn(max = 600.dp)
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md, vertical = 4.dp),
      ) {
        Text(
          text = combinedError,
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.DangerEmber,
          modifier = Modifier.padding(MioSpacing.sm),
        )
      }
    }

    // Main Content: Profile Page vs Settings Hub
    AnimatedContent(
      targetState = inSettingsMode to activeCategory,
      transitionSpec = {
        slideInHorizontally { width -> width } togetherWith slideOutHorizontally { width -> -width }
      },
      modifier = Modifier
        .weight(1f)
        .widthIn(max = 600.dp)
        .fillMaxWidth(),
      label = "SettingsNavAnimation",
    ) { (isSettings, currentCategory) ->
      if (!isSettings) {
        // PROFILE PAGE
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
              start = MioSpacing.md,
              end = MioSpacing.md,
              top = MioSpacing.md,
              bottom = contentPadding.calculateBottomPadding() + MioSpacing.lg,
            ),
          verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
        ) {
          // Profile Header Card with avatar, details, edit button, real stats & local moments
          ProfileHeaderCard(
            profile = profile,
            bio = profile.bio.ifBlank { settings.bio },
            profilePhotoPath = settings.profilePhotoPath,
            profileBannerPath = settings.profileBannerPath,
            activeMipPartnerName = activeMipPartnerName,
            connectionsCount = connectionsCount,
            isActiveStatusOn = settings.showOnlineStatus && settings.activeNowEnabled,
            moments = moments,
            onChangePhotoClick = {
              profilePhotoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            onEditClick = onOpenEditProfile,
            onCategoryClick = onOpenCategoryPicker,
            onAddMomentClick = {
              if (moments.size >= 10) {
                momentLimitNotice = MioCopy.MOMENTS_LIMIT_NOTICE
              } else {
                momentLimitNotice = null
                momentPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              }
            },
            onMomentClick = { moment -> selectedMoment = moment },
          )
        }
      } else if (currentCategory == null) {
        // SETTINGS CATEGORIES LIST (Grouped Layout)
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
              start = MioSpacing.md,
              end = MioSpacing.md,
              top = MioSpacing.md,
              bottom = contentPadding.calculateBottomPadding() + MioSpacing.lg,
            ),
          verticalArrangement = Arrangement.spacedBy(MioSpacing.lg),
        ) {
          SettingsProfileSummaryCard(
            profile = profile,
            profilePhotoPath = settings.profilePhotoPath,
            onClick = { activeCategory = SettingsSectionKey.ACCOUNT },
          )

          SettingsGroupKey.entries.forEach { group ->
            SettingsGroupSection(
              header = group.header,
              sections = group.sections,
              valueForSection = { section ->
                when (section) {
                  SettingsSectionKey.NOTIFICATIONS -> if (settings.notificationsEnabled) "On" else "Off"
                  SettingsSectionKey.SECURITY -> if (settings.appLockEnabled) "Locked" else null
                  SettingsSectionKey.BLOCKED -> blockedUsers.size.takeIf { it > 0 }?.toString()
                  SettingsSectionKey.MIP -> activeMipPartnerName?.takeIf { it.isNotBlank() }
                  else -> null
                }
              },
              onSectionClick = { activeCategory = it },
            )
          }

          SettingsSignOutCard(onSignOut = onSignOut)
        }
      } else {
        // SPECIFIC CATEGORY VIEW
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
              start = MioSpacing.md,
              end = MioSpacing.md,
              top = MioSpacing.md,
              bottom = contentPadding.calculateBottomPadding() + MioSpacing.lg,
            ),
          verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
        ) {
          when (currentCategory) {
            SettingsSectionKey.ACCOUNT -> {
              AccountSectionContent(
                profile = profile,
                keyFingerprint = keyFingerprint,
                onOpenEditProfile = onOpenEditProfile,
                onOpenChangeUsername = { showChangeUsernameDialog = true },
                onOpenWallpaperPicker = { wallpaperPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onDeactivateAccount = {
                  onToggleShowOnlineStatus(false)
                  onSignOut()
                },
                onDeleteAccount = { showDeleteStepOne = true },
                onToggleIsPrivate = onToggleIsPrivate,
              )
            }
            SettingsSectionKey.PRIVACY -> {
              PrivacySectionContent(
                settings = settings,
                restrictedCount = settings.restrictedUsernames.size,
                blockedCount = blockedUsers.size,
                onToggleLastActive = { onSetLastActiveEnabled(it) },
                onToggleActiveNow = {
                  onSetActiveNowEnabled(it)
                  onToggleShowOnlineStatus(it)
                },
                onToggleReadReceipts = { onSetReadReceiptsEnabled(it) },
                onToggleTypingIndicator = { onSetTypingIndicatorEnabled(it) },
                onSetWhoCanMessageMe = { onSetWhoCanMessageMe(it) },
                onOpenBlockedUsers = { activeCategory = SettingsSectionKey.BLOCKED },
              )
            }
            SettingsSectionKey.BLOCKED -> {
              BlockedUsersSectionContent(
                blockedUsers = blockedUsers,
                onUnblockClick = { pendingUnblockTarget = it },
              )
            }
            SettingsSectionKey.CHATS -> {
              ChatsSectionContent(
                settings = settings,
                onSetDisappearingTimer = { onSetDisappearingTimer(it) },
                onToggleScheduledMessages = { onSetScheduledMessagesEnabled(it) },
                onSetMediaAutoDownload = { onSetMediaAutoDownload(it) },
                onOpenWallpaperPicker = { wallpaperPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onRemoveWallpaper = { onSetWallpaperPath(null) },
                onToggleSounds = onToggleSounds,
                onToggleHaptics = onToggleHaptics,
              )
            }
            SettingsSectionKey.CALLS -> {
              CallsSectionContent(
                settings = settings,
                onSetWhoCanCallMe = { onSetWhoCanCallMe(it) },
                onToggleDataSaver = { onSetCallDataSaverEnabled(it) },
                onSetCallRingtone = { onSetCallRingtone(it) },
              )
            }
            SettingsSectionKey.NOTIFICATIONS -> {
              NotificationsSectionContent(
                profile = profile,
                settings = settings,
                onToggleNotificationsEnabled = onSetNotificationsEnabled,
                onToggleCallNotificationsEnabled = onSetCallNotificationsEnabled,
              )
            }
            SettingsSectionKey.MIP -> {
              MipSectionContent(
                settings = settings,
                activeMipPartnerName = activeMipPartnerName,
                onUnlinkMip = onUnlinkMip,
                onToggleNotifSounds = { onSetMipNotificationSounds(it) },
                onToggleRingtone = { onSetMipRingtoneSounds(it) },
                onToggleHelloTune = {
                  onSetMipHelloTune(it)
                  onToggleHaptics(it)
                },
              )
            }
            SettingsSectionKey.SECURITY -> {
              SecuritySectionContent(
                keyFingerprint = keyFingerprint,
                settings = settings,
                onOpenAppLockDialog = { showAppLockDialog = true },
                onToggleAppLock = { onSetAppLockEnabled(it) },
              )
            }
            SettingsSectionKey.HELP -> {
              HelpAboutSectionContent(
                currentUsername = profile.username,
                onOpenPrivacy = onOpenPrivacy,
                onOpenTerms = onOpenTerms,
              )
            }
            SettingsSectionKey.STORIES -> {
              StoriesSectionContent(
                settings = settings,
                onToggleSaveToGallery = onSetSaveToGalleryDefault,
              )
            }
          }
        }
      }
    }
  }

  // Dialogs
  if (showChangeUsernameDialog) {
    ChangeUsernameDialog(
      currentUsername = profile.username,
      onDismiss = { showChangeUsernameDialog = false },
      onCheckAvailability = onCheckUsername,
      onChange = { oldName, newName ->
        onChangeUsername(oldName, newName) {
          showChangeUsernameDialog = false
        }
      },
    )
  }

  pendingUnblockTarget?.let { target ->
    UnblockConfirmDialog(
      username = target.blockedUsername,
      onDismiss = { pendingUnblockTarget = null },
      onConfirm = {
        onUnblockUser(target.blockedUid)
        pendingUnblockTarget = null
      },
    )
  }

  if (showAppLockDialog) {
    AppLockSetupDialog(
      initialType = settings.appLockType,
      onDismiss = { showAppLockDialog = false },
      onApply = { type, pin ->
        onSetAppLockType(type)
        onSetAppLockPin(pin)
        onSetAppLockEnabled(true)
      },
    )
  }

  pendingWallpaperUri?.let { uri ->
    WallpaperCropDialog(
      imageUri = uri,
      onDismiss = { pendingWallpaperUri = null },
      onApply = { path ->
        onSetWallpaperPath(path)
        pendingWallpaperUri = null
      },
    )
  }

  pendingMomentUri?.let { uri ->
    AddMomentDialog(
      ownerUid = profile.uid,
      imageUri = uri,
      onDismiss = { pendingMomentUri = null },
      onSaveMoment = { momentId, localPath, preparedUpload, caption ->
        onAddMoment(momentId, localPath, preparedUpload, caption)
      },
    )
  }

  selectedMoment?.let { moment ->
    MomentViewerDialog(
      moment = moment,
      isReadOnly = false,
      onDismiss = { selectedMoment = null },
      onDelete = {
        onDeleteMoment(moment)
        selectedMoment = null
      },
    )
  }

  if (showDeleteStepOne) {
    AlertDialog(
      onDismissRequest = { showDeleteStepOne = false },
      containerColor = MioColors.CardSurface,
      title = { Text("Delete Account?", color = MioColors.DangerEmber) },
      text = {
        Text(
          text = "This will permanently delete your account profile, release your username, and remove all your data. This action cannot be undone.",
          style = MaterialTheme.typography.bodyMedium,
          color = MioColors.PrimaryText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteStepOne = false
            showDeleteStepTwo = true
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier.testTag("confirm_delete_step_one"),
        ) {
          Text("Continue", color = MioColors.PureBlack)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteStepOne = false }) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  if (showDeleteStepTwo) {
    AlertDialog(
      onDismissRequest = {
        showDeleteStepTwo = false
        deleteConfirmText = ""
      },
      containerColor = MioColors.CardSurface,
      title = { Text("Final Confirmation", color = MioColors.DangerEmber) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(MioSpacing.sm)) {
          Text(
            text = "Type your username (${profile.username}) to confirm final account deletion:",
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.PrimaryText,
          )
          OutlinedTextField(
            value = deleteConfirmText,
            onValueChange = { deleteConfirmText = it },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MioColors.DangerEmber,
              unfocusedBorderColor = MioColors.SubtleBorder,
              focusedTextColor = MioColors.PrimaryText,
              unfocusedTextColor = MioColors.PrimaryText,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("delete_confirm_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (deleteConfirmText.trim().lowercase() == profile.username.lowercase()) {
              showDeleteStepTwo = false
              deleteConfirmText = ""
              onDeleteAccount()
            }
          },
          enabled = deleteConfirmText.trim().lowercase() == profile.username.lowercase() && !isSubmitting,
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier.testTag("confirm_delete_final_button"),
        ) {
          Text("Delete Permanently", color = MioColors.PureBlack)
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showDeleteStepTwo = false
            deleteConfirmText = ""
          },
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }
}

@Composable
private fun ProfileHeaderCard(
  profile: UserProfile,
  bio: String,
  profilePhotoPath: String?,
  profileBannerPath: String? = null,
  activeMipPartnerName: String?,
  connectionsCount: Int,
  isActiveStatusOn: Boolean,
  moments: List<MomentItem>,
  onChangePhotoClick: () -> Unit,
  onEditClick: () -> Unit,
  onCategoryClick: () -> Unit,
  onAddMomentClick: () -> Unit,
  onMomentClick: (MomentItem) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = MioSpacing.md),
    verticalArrangement = Arrangement.spacedBy(MioSpacing.md),
  ) {
    // 1. Layered Profile Card: Card Cover/Banner fading into dark surface + Circular Profile Avatar overlay
    Surface(
      shape = RoundedCornerShape(MioRadii.profileCard),
      color = MioColors.CardSurface,
      border = BorderStroke(
        1.dp,
        Brush.linearGradient(
          colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
        ),
      ),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 390.dp),
    ) {
      Box(modifier = Modifier.fillMaxWidth()) {
        // Card cover/banner photo filling top/upper-middle portion and fading smoothly into dark card surface
        ProfileCardBannerBackground(
          localBannerPath = profileBannerPath,
          remoteBannerUrl = profile.bannerUrl,
          contentDescription = null,
          bannerHeight = 250.dp,
          modifier = Modifier.align(Alignment.TopCenter),
        )

        // Foreground layout: circular avatar on left in upper-middle area + profile identity & actions below
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(
              start = MioSpacing.lg,
              end = MioSpacing.lg,
              top = 120.dp,
              bottom = MioSpacing.lg,
            ),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ProfileCardCircularAvatar(
            localAvatarPath = profilePhotoPath,
            remoteAvatarUrl = profile.resolvedAvatarUrl(),
            contentDescription = profile.displayName.ifBlank { profile.username.ifBlank { MioCopy.APP_NAME } },
            size = 96.dp,
            onClick = onChangePhotoClick,
            modifier = Modifier.testTag("profile_circular_avatar"),
          )

          Spacer(Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.weight(1f),
            ) {
              Text(
                text = profile.displayName.ifBlank { profile.username.ifBlank { MioCopy.APP_NAME } },
                style = MaterialTheme.typography.headlineSmall.copy(
                  fontWeight = FontWeight.Bold,
                  color = MioColors.PrimaryText,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (profile.username.isNotBlank()) {
                Icon(
                  imageVector = Icons.Outlined.CheckCircle,
                  contentDescription = "Verified",
                  tint = MioColors.RoseAccent,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }

          val privacyLabel = if (profile.isPrivate) "🔒 Private" else "🌐 Public"
          val handleLine = if (profile.username.isNotBlank()) {
            "@${profile.username} • $privacyLabel • End-to-End Encrypted"
          } else {
            "$privacyLabel • End-to-End Encrypted"
          }
          Text(
            text = handleLine,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )


          if (bio.isNotBlank()) {
            Text(
              text = bio,
              style = MaterialTheme.typography.bodySmall,
              color = MioColors.PrimaryText.copy(alpha = 0.9f),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Spacer(Modifier.height(4.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            val hasCategory = profile.category.isNotBlank()
            Box(
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(MioRadii.sm))
                .clickable(onClick = onCategoryClick)
                .padding(end = MioSpacing.sm),
              contentAlignment = Alignment.CenterStart,
            ) {
              Text(
                text = if (hasCategory) profile.category else MioCopy.PROFILE_CATEGORY_PLACEHOLDER,
                style = MaterialTheme.typography.labelMedium,
                color = if (hasCategory) MioColors.PrimaryText else MioColors.MutedText,
                fontWeight = if (hasCategory) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("profile_category_label"),
              )
            }

            Button(
              onClick = onEditClick,
              colors = ButtonDefaults.buttonColors(containerColor = MioColors.PrimaryText),
              shape = RoundedCornerShape(MioRadii.pill),
              modifier = Modifier
                .heightIn(min = 40.dp)
                .testTag("profile_edit_button"),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Edit,
                  contentDescription = null,
                  tint = MioColors.PureBlack,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = "Edit Profile",
                  color = MioColors.PureBlack,
                  fontWeight = FontWeight.Bold,
                  style = MaterialTheme.typography.labelLarge,
                )
              }
            }
          }
        }
      }
    }

    // 2. Real Stats Row Under the Bio (Liquid Glass capsule bar)
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MioColors.GlassSurfaceFill,
      border = BorderStroke(
        1.dp,
        Brush.linearGradient(
          colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
        ),
      ),
      modifier = Modifier
        .fillMaxWidth()
        .height(76.dp)
        .drawBehind {
          drawRoundRect(
            brush = Brush.verticalGradient(
              colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
              startY = 0f,
              endY = size.height * 0.35f,
            ),
            cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
          )
        },
    ) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = MioSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = connectionsCount.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MioColors.PrimaryText,
            modifier = Modifier.testTag("profile_connections_count"),
          )
          Text(
            text = "Connections",
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }

        Box(
          modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MioColors.SubtleBorder)
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = moments.size.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MioColors.PrimaryText,
            modifier = Modifier.testTag("profile_moments_count"),
          )
          Text(
            text = "Moments",
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }

        Box(
          modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MioColors.SubtleBorder)
        )

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Text(
              text = if (isActiveStatusOn) MioCopy.PROFILE_STATUS_ACTIVE else MioCopy.PROFILE_STATUS_PAUSED,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = if (isActiveStatusOn) MioColors.OnlineGreen else MioColors.MutedText,
              modifier = Modifier.testTag("profile_active_status_text"),
            )
            Box(
              modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isActiveStatusOn) MioColors.OnlineGreen else MioColors.MutedText)
            )
          }
          Text(
            text = "Status",
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }
      }
    }

    // 3. Moments Carousel (Stored Locally on This Phone)
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "Moments",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MioColors.PrimaryText,
          )
          Text(
            text = MioCopy.PROFILE_EMPTY_MOMENTS_BODY,
            style = MaterialTheme.typography.labelSmall,
            color = MioColors.MutedText,
          )
        }

        LiquidGlassPillSurface(
          onClick = onAddMomentClick,
          accentHighlight = true,
          minHeight = 36.dp,
          modifier = Modifier.testTag("add_moment_tile"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Add,
              contentDescription = "Add Moment",
              tint = MioColors.RoseAccent,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "Add Moment",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = MioColors.PrimaryText,
            )
          }
        }
      }

      if (moments.isEmpty()) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MioColors.GlassSurfaceFill,
          border = BorderStroke(
            1.dp,
            Brush.linearGradient(
              colors = listOf(MioColors.GlassRimBright, MioColors.GlassRimMid, MioColors.GlassRimSubtle)
            ),
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .clickable(onClick = onAddMomentClick)
            .testTag("empty_moments_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(MioSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(
              text = MioCopy.PROFILE_EMPTY_MOMENTS_TITLE,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = MioColors.PrimaryText,
            )
            Spacer(Modifier.height(4.dp))
            Text(
              text = "Tap Add Moment to post a photo stored on your phone.",
              style = MaterialTheme.typography.bodySmall,
              color = MioColors.MutedText,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        val displayUsername = remember(profile.username, profile.displayName) {
          profile.username.ifBlank { profile.displayName.ifBlank { MioCopy.APP_NAME } }
        }
        val avatarUrl = profile.resolvedAvatarUrl().ifBlank { null }
        val cards = remember(moments, profilePhotoPath, avatarUrl, displayUsername) {
          moments.mapIndexed { index, moment ->
            val dateLabel = SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(moment.createdAtMs))
            ImageCardData(
              id = index,
              avatarRes = 0,
              imagePath = moment.localImagePath.ifBlank { null },
              imageUrl = moment.imageUrl.ifBlank { null },
              avatarPath = profilePhotoPath,
              avatarUrl = avatarUrl,
              username = displayUsername,
              caption = moment.caption.ifBlank { dateLabel },
              contentDescription = moment.caption.ifBlank { "Moment from $dateLabel" },
            )
          }
        }
        val momentOverlay = LocalMomentOverlayController.current
        WigglingCards(
          cards = cards,
          initialIndex = 0,
          hiddenCardId = momentOverlay?.hiddenCardId,
          onCardClick = { card, bounds ->
            if (momentOverlay != null) {
              momentOverlay.openExpanded(card, bounds)
            } else {
              moments.getOrNull(card.id)?.let(onMomentClick)
            }
          },
          onPinchStart = { card, bounds ->
            momentOverlay?.startPeek(card, bounds)
          },
          onPinchTransform = { zoomChange, panChange ->
            momentOverlay?.updatePeekTransform(zoomChange, panChange)
          },
          onPinchEnd = {
            momentOverlay?.endPeek()
          },
          onMoreClick = { card ->
            moments.getOrNull(card.id)?.let(onMomentClick)
          },
        )
      }
    }
  }
}
