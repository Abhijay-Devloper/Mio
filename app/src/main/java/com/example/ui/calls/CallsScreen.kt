package com.example.ui.calls

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.automirrored.outlined.CallReceived
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AddIcCall
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.config.MioCopy
import com.example.data.local.LocalCallLogEntity
import com.example.data.model.CallErrorNotice
import com.example.data.model.CallType
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.OwnerStoryGroup
import com.example.data.model.UiState
import com.example.ui.components.MioErrorState
import com.example.ui.components.MioLoadingState
import com.example.ui.components.WaxSealEmblem
import com.example.ui.components.rememberCachedAvatarRequest
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class CallHistoryFilter {
  ALL,
  MISSED,
}

private data class CallLogGroup(
  val key: String,
  val ids: List<String>,
  val latest: LocalCallLogEntity,
  val count: Int,
  val isOutgoing: Boolean,
  val isVideo: Boolean,
  val isMissed: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsScreen(
  callLogs: List<LocalCallLogEntity>,
  chatsState: UiState<List<ChatThreadPreview>>,
  storyGroups: List<OwnerStoryGroup>,
  partnerAvatarUrls: Map<String, String>,
  contentPadding: PaddingValues,
  onStartCall: (chat: ChatThreadPreview, isVideo: Boolean) -> Unit,
  onOpenChat: (chatId: String) -> Unit,
  onOpenUserProfile: (uid: String, username: String, displayName: String) -> Unit,
  onDeleteCallLogIds: (List<String>) -> Unit,
  onClearAllCallLogs: () -> Unit,
  onRetryChats: () -> Unit,
  isPageActive: Boolean = true,
) {
  var isSearchActive by rememberSaveable { mutableStateOf(false) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var activeFilter by rememberSaveable { mutableStateOf(CallHistoryFilter.ALL) }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var showClearConfirm by rememberSaveable { mutableStateOf(false) }
  var showNewCallSheet by rememberSaveable { mutableStateOf(false) }
  var selectedGroup by remember { mutableStateOf<CallLogGroup?>(null) }
  var unavailableNotice by remember { mutableStateOf<CallErrorNotice?>(null) }

  if (isPageActive && isSearchActive) {
    BackHandler {
      searchQuery = ""
      isSearchActive = false
    }
  }

  val allChats = remember(chatsState) { (chatsState as? UiState.Success)?.data.orEmpty() }
  val chatsByPartnerUid = remember(allChats) {
    allChats.associateBy { it.partnerUid }
  }
  val callableContacts = remember(allChats) {
    allChats
      .filter { it.status == ChatRequestStatus.ACCEPTED && !it.isBlockedAny }
      .sortedBy { it.partnerDisplayName.lowercase(Locale.getDefault()) }
  }

  val storyAvatarByUid = remember(storyGroups) {
    storyGroups.associate { it.ownerUid to it.ownerAvatarUrl }
  }

  val groupedCalls = remember(callLogs, activeFilter, searchQuery) {
    val filtered = callLogs.filter { entry ->
      val isMissedEntry = !entry.isOutgoing && !entry.wasConnected
      val matchesFilter = when (activeFilter) {
        CallHistoryFilter.ALL -> true
        CallHistoryFilter.MISSED -> isMissedEntry
      }
      val q = searchQuery.trim()
      val matchesQuery = q.isEmpty() ||
        entry.peerName.contains(q, ignoreCase = true) ||
        entry.peerUsername.contains(q, ignoreCase = true)
      matchesFilter && matchesQuery
    }
    groupConsecutiveCalls(filtered)
  }

  fun initiateCallForEntry(peerUid: String, isVideo: Boolean) {
    val chat = chatsByPartnerUid[peerUid]
    if (chat != null && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
      onStartCall(chat, isVideo)
    } else {
      val callType = if (isVideo) CallType.VIDEO else CallType.AUDIO
      val message = if (chat != null && chat.isBlockedAny) {
        if (isVideo) MioCopy.CALL_VIDEO_CONNECTION_FAILED else MioCopy.CALL_VOICE_CONNECTION_FAILED
      } else {
        if (isVideo) MioCopy.CALLS_UNAVAILABLE_VIDEO_PARTNER else MioCopy.CALLS_UNAVAILABLE_VOICE_PARTNER
      }
      unavailableNotice = CallErrorNotice(callType = callType, message = message)
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .testTag("calls_screen"),
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .widthIn(max = 680.dp)
          .fillMaxWidth()
          .statusBarsPadding(),
      ) {
        // Top Header Bar ("Calls" + Search + Overflow Menu)
        CallsHeaderBar(
          isSearchActive = isSearchActive,
          searchQuery = searchQuery,
          activeFilter = activeFilter,
          hasLogs = callLogs.isNotEmpty(),
          showOverflowMenu = showOverflowMenu,
          onOpenSearch = { isSearchActive = true },
          onCloseSearch = {
            searchQuery = ""
            isSearchActive = false
          },
          onSearchQueryChange = { searchQuery = it },
          onToggleOverflowMenu = { showOverflowMenu = it },
          onSelectFilter = { filter ->
            activeFilter = filter
            showOverflowMenu = false
          },
          onRequestClearLog = {
            showOverflowMenu = false
            showClearConfirm = true
          },
        )

        if (groupedCalls.isEmpty()) {
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth()
              .padding(bottom = contentPadding.calculateBottomPadding() + 72.dp),
            contentAlignment = Alignment.Center,
          ) {
            CallsEmptyState(
              isFilteredMissed = activeFilter == CallHistoryFilter.MISSED && callLogs.isNotEmpty(),
              isSearching = searchQuery.isNotBlank(),
              onStartCallClick = { showNewCallSheet = true },
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 92.dp),
          ) {
            item(key = "calls_recent_header") {
              Text(
                text = if (activeFilter == CallHistoryFilter.MISSED) {
                  MioCopy.CALLS_FILTER_MISSED
                } else {
                  MioCopy.CALLS_RECENT_HEADER
                },
                style = MaterialTheme.typography.titleMedium.copy(
                  fontSize = 17.sp,
                  fontWeight = FontWeight.Medium,
                ),
                color = MioColors.PrimaryText,
                modifier = Modifier.padding(
                  start = MioSpacing.md,
                  end = MioSpacing.md,
                  top = MioSpacing.xs,
                  bottom = MioSpacing.xs,
                ),
              )
            }

            items(groupedCalls, key = { it.key }) { group ->
              val chat = chatsByPartnerUid[group.latest.peerUid]
              val displayName = chat?.partnerDisplayName?.ifBlank { group.latest.peerName }
                ?: group.latest.peerName
              val avatarUrl = partnerAvatarUrls[group.latest.peerUid].orEmpty()
                .ifBlank { storyAvatarByUid[group.latest.peerUid].orEmpty() }
                .ifBlank { group.latest.peerAvatarUrl }

              CallLogRow(
                group = group,
                displayName = displayName,
                avatarUrl = avatarUrl,
                isMipActive = chat?.isMipActive == true,
                onRowClick = { initiateCallForEntry(group.latest.peerUid, group.isVideo) },
                onRowLongClick = { selectedGroup = group },
                onAvatarClick = {
                  onOpenUserProfile(
                    group.latest.peerUid,
                    chat?.partnerUsername ?: group.latest.peerUsername,
                    displayName,
                  )
                },
                onCallActionClick = { initiateCallForEntry(group.latest.peerUid, group.isVideo) },
              )
            }
          }
        }
      }
    }

    // Green rounded-square FAB above floating bottom navigation bar
    FloatingActionButton(
      onClick = { showNewCallSheet = true },
      shape = RoundedCornerShape(MioRadii.md),
      containerColor = MioColors.CallIconGreen,
      contentColor = MioColors.PureBlack,
      elevation = FloatingActionButtonDefaults.elevation(
        defaultElevation = 6.dp,
        pressedElevation = 10.dp,
      ),
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(
          end = MioSpacing.md,
          bottom = contentPadding.calculateBottomPadding() + MioSpacing.md,
        )
        .size(56.dp)
        .testTag("calls_new_call_fab"),
    ) {
      Icon(
        imageVector = Icons.Outlined.AddIcCall,
        contentDescription = MioCopy.CALLS_NEW_CALL_TITLE,
        modifier = Modifier.size(24.dp),
      )
    }
  }

  // Row long-press actions sheet
  val groupForSheet = selectedGroup
  if (groupForSheet != null) {
    val chat = chatsByPartnerUid[groupForSheet.latest.peerUid]
    val displayName = chat?.partnerDisplayName?.ifBlank { groupForSheet.latest.peerName }
      ?: groupForSheet.latest.peerName
    val username = chat?.partnerUsername ?: groupForSheet.latest.peerUsername

    ModalBottomSheet(
      onDismissRequest = { selectedGroup = null },
      containerColor = MioColors.CardSurface,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.md)
          .padding(bottom = MioSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(MioSpacing.xs),
      ) {
        Column(modifier = Modifier.padding(bottom = MioSpacing.xs)) {
          Text(
            text = displayName,
            style = MaterialTheme.typography.titleMedium,
            color = MioColors.PrimaryText,
          )
          if (username.isNotBlank()) {
            Text(
              text = "@$username",
              style = MaterialTheme.typography.labelMedium,
              color = MioColors.MutedText,
            )
          }
        }

        CallSheetActionRow(
          icon = Icons.Outlined.Call,
          iconTint = MioColors.CallIconGreen,
          label = MioCopy.CALL_TYPE_VOICE,
          labelColor = MioColors.PrimaryText,
          testTag = "call_sheet_voice",
          onClick = {
            selectedGroup = null
            initiateCallForEntry(groupForSheet.latest.peerUid, isVideo = false)
          },
        )
        CallSheetActionRow(
          icon = Icons.Outlined.Videocam,
          iconTint = MioColors.PrimaryText,
          label = MioCopy.CALL_TYPE_VIDEO,
          labelColor = MioColors.PrimaryText,
          testTag = "call_sheet_video",
          onClick = {
            selectedGroup = null
            initiateCallForEntry(groupForSheet.latest.peerUid, isVideo = true)
          },
        )
        if (chat != null) {
          CallSheetActionRow(
            icon = Icons.AutoMirrored.Outlined.Chat,
            iconTint = MioColors.PrimaryText,
            label = MioCopy.OTHER_PROFILE_OPEN_CHAT,
            labelColor = MioColors.PrimaryText,
            testTag = "call_sheet_open_chat",
            onClick = {
              selectedGroup = null
              onOpenChat(chat.chatId)
            },
          )
        }
        CallSheetActionRow(
          icon = Icons.Outlined.Person,
          iconTint = MioColors.PrimaryText,
          label = MioCopy.OTHER_PROFILE_TITLE,
          labelColor = MioColors.PrimaryText,
          testTag = "call_sheet_profile",
          onClick = {
            selectedGroup = null
            onOpenUserProfile(groupForSheet.latest.peerUid, username, displayName)
          },
        )
        CallSheetActionRow(
          icon = Icons.Outlined.DeleteOutline,
          iconTint = MioColors.DangerEmber,
          label = MioCopy.CALLS_REMOVE_ENTRY,
          labelColor = MioColors.DangerEmber,
          testTag = "call_sheet_remove",
          onClick = {
            selectedGroup = null
            onDeleteCallLogIds(groupForSheet.ids)
          },
        )
      }
    }
  }

  // New Call contact picker sheet
  if (showNewCallSheet) {
    NewCallContactSheet(
      chatsState = chatsState,
      contacts = callableContacts,
      partnerAvatarUrls = partnerAvatarUrls,
      storyAvatarByUid = storyAvatarByUid,
      onDismiss = { showNewCallSheet = false },
      onStartCall = { chat, isVideo ->
        showNewCallSheet = false
        onStartCall(chat, isVideo)
      },
      onRetryChats = onRetryChats,
    )
  }

  // Clear call log confirmation dialog
  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = MioCopy.CALLS_CLEAR_LOG_TITLE,
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = MioCopy.CALLS_CLEAR_LOG_BODY,
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearConfirm = false
            onClearAllCallLogs()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MioColors.DangerEmber),
          modifier = Modifier
            .heightIn(min = MioSpacing.minTouchTarget)
            .testTag("confirm_clear_call_log_button"),
        ) {
          Text(
            text = MioCopy.CALLS_CLEAR_LOG_CONFIRM,
            color = MioColors.PureBlack,
            fontWeight = FontWeight.Bold,
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showClearConfirm = false },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("Cancel", color = MioColors.MutedText)
        }
      },
    )
  }

  // Unavailable partner notice
  unavailableNotice?.let { notice ->
    AlertDialog(
      onDismissRequest = { unavailableNotice = null },
      containerColor = MioColors.CardSurface,
      title = {
        Text(
          text = if (notice.callType == CallType.VIDEO) MioCopy.CALL_TYPE_VIDEO else MioCopy.CALL_TYPE_VOICE,
          color = MioColors.PrimaryText,
        )
      },
      text = {
        Text(
          text = notice.message,
          color = MioColors.MutedText,
        )
      },
      confirmButton = {
        TextButton(
          onClick = { unavailableNotice = null },
          modifier = Modifier.heightIn(min = MioSpacing.minTouchTarget),
        ) {
          Text("OK", color = MioColors.CallIconGreen)
        }
      },
    )
  }
}

@Composable
private fun CallsHeaderBar(
  isSearchActive: Boolean,
  searchQuery: String,
  activeFilter: CallHistoryFilter,
  hasLogs: Boolean,
  showOverflowMenu: Boolean,
  onOpenSearch: () -> Unit,
  onCloseSearch: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onToggleOverflowMenu: (Boolean) -> Unit,
  onSelectFilter: (CallHistoryFilter) -> Unit,
  onRequestClearLog: () -> Unit,
) {
  if (isSearchActive) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = MioSpacing.xs, vertical = MioSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(MioRadii.pill),
        color = MioColors.CardSurface,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = MioSpacing.minTouchTarget)
          .pointerInput(Unit) {
            awaitPointerEventScope {
              var downPos = Offset.Zero
              var active = false
              var lockedHorizontal = false
              val thresholdPx = minOf(viewConfiguration.touchSlop * 0.35f, 8f)
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                when {
                  change.pressed && !active -> {
                    active = true
                    lockedHorizontal = false
                    downPos = change.position
                  }
                  change.pressed && active -> {
                    if (!lockedHorizontal && kotlin.math.abs(change.position.x - downPos.x) > thresholdPx) {
                      lockedHorizontal = true
                    }
                    if (lockedHorizontal) {
                      change.consume()
                    }
                  }
                  !change.pressed && active -> {
                    if (lockedHorizontal) {
                      change.consume()
                    }
                    active = false
                    lockedHorizontal = false
                  }
                }
              }
            }
          },
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MioSpacing.xxs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onCloseSearch,
            modifier = Modifier
              .size(MioSpacing.minTouchTarget)
              .testTag("calls_search_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = "Back",
              tint = MioColors.PrimaryText,
            )
          }
          Box(
            modifier = Modifier
              .weight(1f)
              .padding(vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (searchQuery.isEmpty()) {
              Text(
                text = MioCopy.CALLS_SEARCH_HINT,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                color = MioColors.MutedText,
              )
            }
            BasicTextField(
              value = searchQuery,
              onValueChange = onSearchQueryChange,
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp,
                color = MioColors.PrimaryText,
              ),
              cursorBrush = SolidColor(MioColors.CallIconGreen),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("calls_search_input"),
            )
          }
          if (searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { onSearchQueryChange("") },
              modifier = Modifier
                .size(MioSpacing.minTouchTarget)
                .testTag("calls_search_clear_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Clear search",
                tint = MioColors.MutedText,
              )
            }
          }
        }
      }
    }
  } else {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = MioSpacing.md, end = MioSpacing.xxs, top = MioSpacing.sm, bottom = MioSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = MioCopy.CALLS_TITLE,
        style = MaterialTheme.typography.headlineMedium.copy(
          fontSize = 24.sp,
          fontWeight = FontWeight.Normal,
        ),
        color = MioColors.PrimaryText,
      )

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onOpenSearch,
          modifier = Modifier
            .size(MioSpacing.minTouchTarget)
            .testTag("calls_search_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = "Search calls",
            tint = MioColors.PrimaryText,
            modifier = Modifier.size(24.dp),
          )
        }

        Box {
          IconButton(
            onClick = { onToggleOverflowMenu(true) },
            modifier = Modifier
              .size(MioSpacing.minTouchTarget)
              .testTag("calls_overflow_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.MoreVert,
              contentDescription = "Call options",
              tint = MioColors.PrimaryText,
              modifier = Modifier.size(24.dp),
            )
          }

          DropdownMenu(
            expanded = showOverflowMenu,
            onDismissRequest = { onToggleOverflowMenu(false) },
            containerColor = MioColors.CardSurface,
          ) {
            DropdownMenuItem(
              text = {
                Text(
                  text = MioCopy.CALLS_FILTER_ALL,
                  color = MioColors.PrimaryText,
                )
              },
              trailingIcon = if (activeFilter == CallHistoryFilter.ALL) {
                {
                  Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MioColors.CallIconGreen,
                  )
                }
              } else null,
              onClick = { onSelectFilter(CallHistoryFilter.ALL) },
              modifier = Modifier.testTag("calls_filter_all"),
            )
            DropdownMenuItem(
              text = {
                Text(
                  text = MioCopy.CALLS_FILTER_MISSED,
                  color = MioColors.PrimaryText,
                )
              },
              trailingIcon = if (activeFilter == CallHistoryFilter.MISSED) {
                {
                  Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MioColors.CallIconGreen,
                  )
                }
              } else null,
              onClick = { onSelectFilter(CallHistoryFilter.MISSED) },
              modifier = Modifier.testTag("calls_filter_missed"),
            )
            if (hasLogs) {
              DropdownMenuItem(
                text = {
                  Text(
                    text = MioCopy.CALLS_CLEAR_LOG,
                    color = MioColors.DangerEmber,
                  )
                },
                onClick = onRequestClearLog,
                modifier = Modifier.testTag("calls_clear_log_option"),
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallLogRow(
  group: CallLogGroup,
  displayName: String,
  avatarUrl: String,
  isMipActive: Boolean,
  onRowClick: () -> Unit,
  onRowLongClick: () -> Unit,
  onAvatarClick: () -> Unit,
  onCallActionClick: () -> Unit,
) {
  val nameColor = if (group.isMissed) MioColors.CallMissedRed else MioColors.PrimaryText
  val arrowColor = if (group.isMissed) MioColors.CallMissedRed else MioColors.CallIconGreen
  val directionIcon = if (group.isOutgoing) {
    Icons.AutoMirrored.Outlined.CallMade
  } else {
    Icons.AutoMirrored.Outlined.CallReceived
  }
  val titleText = if (group.count > 1) "$displayName (${group.count})" else displayName

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 68.dp)
      .background(MioColors.PureBlack)
      .combinedClickable(
        onClick = onRowClick,
        onLongClick = onRowLongClick,
      )
      .padding(start = MioSpacing.md, end = MioSpacing.xxs, top = 10.dp, bottom = 10.dp)
      .testTag("call_log_row_${group.latest.id}"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CallContactAvatar(
      avatarUrl = avatarUrl,
      isMipActive = isMipActive,
      contentDescription = displayName,
      modifier = Modifier
        .clip(CircleShape)
        .clickable(onClick = onAvatarClick)
        .testTag("call_log_avatar_${group.latest.peerUid}"),
    )

    Spacer(Modifier.width(MioSpacing.md))

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = titleText,
        style = MaterialTheme.typography.bodyLarge.copy(
          fontSize = 16.sp,
          fontWeight = FontWeight.Normal,
        ),
        color = nameColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(Modifier.height(3.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = directionIcon,
          contentDescription = if (group.isOutgoing) {
            "Outgoing call"
          } else if (group.isMissed) {
            "Missed call"
          } else {
            "Incoming call"
          },
          tint = arrowColor,
          modifier = Modifier.size(16.dp),
        )
        val formattedTimestamp = remember(group.latest.timestampMs) {
          formatCallTimestamp(group.latest.timestampMs)
        }
        Text(
          text = formattedTimestamp,
          style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Normal,
          ),
          color = MioColors.MutedText,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    IconButton(
      onClick = onCallActionClick,
      modifier = Modifier
        .size(MioSpacing.minTouchTarget)
        .testTag("call_log_action_${group.latest.id}"),
    ) {
      Icon(
        imageVector = if (group.isVideo) Icons.Outlined.Videocam else Icons.Outlined.Call,
        contentDescription = if (group.isVideo) MioCopy.CALL_TYPE_VIDEO else MioCopy.CALL_TYPE_VOICE,
        tint = MioColors.PrimaryText,
        modifier = Modifier.size(23.dp),
      )
    }
  }
}

@Composable
private fun CallContactAvatar(
  avatarUrl: String,
  isMipActive: Boolean,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .size(48.dp)
      .clip(CircleShape)
      .background(MioColors.ReceivedBubble),
    contentAlignment = Alignment.Center,
  ) {
    if (avatarUrl.isNotBlank()) {
      val avatarRequest = rememberCachedAvatarRequest(url = avatarUrl, sizeDp = 48.dp)
      Icon(
        painter = painterResource(id = R.drawable.ic_chat_avatar),
        contentDescription = null,
        tint = MioColors.PrimaryText,
        modifier = Modifier.size(24.dp),
      )
      AsyncImage(
        model = avatarRequest,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else if (isMipActive) {
      WaxSealEmblem(size = 36.dp)
    } else {
      Icon(
        painter = painterResource(id = R.drawable.ic_chat_avatar),
        contentDescription = contentDescription,
        tint = MioColors.PrimaryText,
        modifier = Modifier.size(24.dp),
      )
    }
  }
}

@Composable
private fun CallsEmptyState(
  isFilteredMissed: Boolean,
  isSearching: Boolean,
  onStartCallClick: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = MioSpacing.xl),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(MioSpacing.sm),
  ) {
    Surface(
      shape = CircleShape,
      color = MioColors.CallIconGreen.copy(alpha = 0.14f),
      modifier = Modifier.size(64.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.Call,
          contentDescription = null,
          tint = MioColors.CallIconGreen,
          modifier = Modifier.size(28.dp),
        )
      }
    }

    Spacer(Modifier.height(MioSpacing.xxs))

    Text(
      text = when {
        isFilteredMissed -> MioCopy.CALLS_EMPTY_MISSED_TITLE
        else -> MioCopy.CALLS_EMPTY_TITLE
      },
      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
      color = MioColors.PrimaryText,
      textAlign = TextAlign.Center,
    )

    Text(
      text = when {
        isSearching -> MioCopy.CALLS_EMPTY_SEARCH_BODY
        isFilteredMissed -> MioCopy.CALLS_EMPTY_MISSED_BODY
        else -> MioCopy.CALLS_EMPTY_BODY
      },
      style = MaterialTheme.typography.bodyMedium,
      color = MioColors.MutedText,
      textAlign = TextAlign.Center,
    )

    if (!isSearching && !isFilteredMissed) {
      Spacer(Modifier.height(MioSpacing.xs))
      Button(
        onClick = onStartCallClick,
        shape = RoundedCornerShape(MioRadii.pill),
        colors = ButtonDefaults.buttonColors(
          containerColor = MioColors.CallIconGreen,
          contentColor = MioColors.PureBlack,
        ),
        modifier = Modifier
          .heightIn(min = MioSpacing.minTouchTarget)
          .testTag("calls_empty_start_button"),
      ) {
        Text(
          text = MioCopy.CALLS_START_CTA,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewCallContactSheet(
  chatsState: UiState<List<ChatThreadPreview>>,
  contacts: List<ChatThreadPreview>,
  partnerAvatarUrls: Map<String, String>,
  storyAvatarByUid: Map<String, String>,
  onDismiss: () -> Unit,
  onStartCall: (chat: ChatThreadPreview, isVideo: Boolean) -> Unit,
  onRetryChats: () -> Unit,
) {
  var filterQuery by rememberSaveable { mutableStateOf("") }
  val filteredContacts = remember(contacts, filterQuery) {
    val q = filterQuery.trim()
    if (q.isEmpty()) contacts
    else contacts.filter {
      it.partnerDisplayName.contains(q, ignoreCase = true) ||
        it.partnerUsername.contains(q, ignoreCase = true)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MioColors.CardSurface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = MioSpacing.md)
        .padding(bottom = MioSpacing.xl),
    ) {
      Text(
        text = MioCopy.CALLS_NEW_CALL_TITLE,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MioColors.PrimaryText,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = MioCopy.CALLS_NEW_CALL_SUBTITLE,
        style = MaterialTheme.typography.bodyMedium,
        color = MioColors.MutedText,
      )

      Spacer(Modifier.height(MioSpacing.sm))

      when (chatsState) {
        is UiState.Loading -> {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(180.dp),
            contentAlignment = Alignment.Center,
          ) {
            MioLoadingState("Loading contacts...")
          }
        }
        is UiState.Error -> {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(200.dp),
            contentAlignment = Alignment.Center,
          ) {
            MioErrorState(chatsState.message, onRetry = onRetryChats)
          }
        }
        is UiState.Success -> {
          if (contacts.isEmpty()) {
            Text(
              text = MioCopy.CALLS_NO_CONTACTS_BODY,
              style = MaterialTheme.typography.bodyMedium,
              color = MioColors.MutedText,
              modifier = Modifier.padding(vertical = MioSpacing.lg),
            )
          } else {
            Surface(
              shape = RoundedCornerShape(MioRadii.pill),
              color = MioColors.PureBlack,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = MioSpacing.sm, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Search,
                  contentDescription = null,
                  tint = MioColors.MutedText,
                  modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                  if (filterQuery.isEmpty()) {
                    Text(
                      text = "Filter contacts...",
                      style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                      color = MioColors.MutedText,
                    )
                  }
                  BasicTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                      fontSize = 15.sp,
                      color = MioColors.PrimaryText,
                    ),
                    cursorBrush = SolidColor(MioColors.CallIconGreen),
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }
            }

            Spacer(Modifier.height(MioSpacing.sm))

            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp),
            ) {
              items(filteredContacts, key = { it.chatId }) { contact ->
                val avatarUrl = partnerAvatarUrls[contact.partnerUid].orEmpty()
                  .ifBlank { storyAvatarByUid[contact.partnerUid].orEmpty() }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clip(RoundedCornerShape(MioRadii.md))
                    .clickable { onStartCall(contact, false) }
                    .padding(vertical = 8.dp, horizontal = MioSpacing.xxs)
                    .testTag("new_call_contact_${contact.partnerUid}"),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  CallContactAvatar(
                    avatarUrl = avatarUrl,
                    isMipActive = contact.isMipActive,
                    contentDescription = contact.partnerDisplayName,
                  )
                  Spacer(Modifier.width(MioSpacing.sm))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = contact.partnerDisplayName,
                      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                      color = MioColors.PrimaryText,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "@${contact.partnerUsername}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MioColors.MutedText,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  IconButton(
                    onClick = { onStartCall(contact, false) },
                    modifier = Modifier
                      .size(MioSpacing.minTouchTarget)
                      .testTag("new_call_voice_${contact.partnerUid}"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Call,
                      contentDescription = MioCopy.CALL_TYPE_VOICE,
                      tint = MioColors.CallIconGreen,
                    )
                  }
                  IconButton(
                    onClick = { onStartCall(contact, true) },
                    modifier = Modifier
                      .size(MioSpacing.minTouchTarget)
                      .testTag("new_call_video_${contact.partnerUid}"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Videocam,
                      contentDescription = MioCopy.CALL_TYPE_VIDEO,
                      tint = MioColors.PrimaryText,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CallSheetActionRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  iconTint: androidx.compose.ui.graphics.Color,
  label: String,
  labelColor: androidx.compose.ui.graphics.Color,
  testTag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = MioSpacing.minTouchTarget)
      .clip(RoundedCornerShape(MioRadii.md))
      .clickable(onClick = onClick)
      .padding(horizontal = MioSpacing.sm, vertical = 12.dp)
      .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(MioSpacing.md),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = iconTint,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = labelColor,
      fontWeight = FontWeight.Medium,
    )
  }
}

private fun groupConsecutiveCalls(logs: List<LocalCallLogEntity>): List<CallLogGroup> {
  if (logs.isEmpty()) return emptyList()
  val groups = mutableListOf<CallLogGroup>()
  var currentCluster = mutableListOf<LocalCallLogEntity>()

  fun flushCluster() {
    if (currentCluster.isEmpty()) return
    val latest = currentCluster.first()
    val isMissed = !latest.isOutgoing && !latest.wasConnected
    groups.add(
      CallLogGroup(
        key = latest.id,
        ids = currentCluster.map { it.id },
        latest = latest,
        count = currentCluster.size,
        isOutgoing = latest.isOutgoing,
        isVideo = latest.callType == CallType.VIDEO.wire,
        isMissed = isMissed,
      ),
    )
    currentCluster = mutableListOf()
  }

  for (entry in logs) {
    val prev = currentCluster.lastOrNull()
    if (prev == null) {
      currentCluster.add(entry)
    } else {
      val prevMissed = !prev.isOutgoing && !prev.wasConnected
      val entryMissed = !entry.isOutgoing && !entry.wasConnected
      val sameGroup = prev.peerUid == entry.peerUid &&
        prev.isOutgoing == entry.isOutgoing &&
        prev.callType == entry.callType &&
        prevMissed == entryMissed &&
        isSameDay(prev.timestampMs, entry.timestampMs)
      if (sameGroup) {
        currentCluster.add(entry)
      } else {
        flushCluster()
        currentCluster.add(entry)
      }
    }
  }
  flushCluster()
  return groups
}

private fun isSameDay(aMs: Long, bMs: Long): Boolean {
  val calA = Calendar.getInstance().apply { timeInMillis = aMs }
  val calB = Calendar.getInstance().apply { timeInMillis = bMs }
  return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
    calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

private fun formatCallTimestamp(timestampMs: Long): String {
  if (timestampMs <= 0L) return ""
  val nowMs = System.currentTimeMillis()
  val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
  val diffMinutes = diffMs / 60_000L
  if (diffMinutes < 1L) return "Just now"
  if (diffMinutes == 1L) return "1 minute ago"
  if (diffMinutes < 60L) return "$diffMinutes minutes ago"

  val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
  val formattedTime = timeFmt.format(Date(timestampMs)).lowercase(Locale.getDefault())

  val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
  val targetCal = Calendar.getInstance().apply { timeInMillis = timestampMs }
  if (
    nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
    nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
  ) {
    return "Today, $formattedTime"
  }

  nowCal.add(Calendar.DAY_OF_YEAR, -1)
  if (
    nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
    nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
  ) {
    return "Yesterday, $formattedTime"
  }

  val dateFmt = SimpleDateFormat("d MMMM", Locale.getDefault())
  return "${dateFmt.format(Date(timestampMs))}, $formattedTime"
}
