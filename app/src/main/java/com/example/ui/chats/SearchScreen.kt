package com.example.ui.chats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.config.MioConstants
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.ui.components.LiquidGlassPillSurface
import com.example.ui.components.LiquidGlassSearchPill
import com.example.ui.components.MioEmptyState
import com.example.ui.components.WaxSealEmblem
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing

@Composable
fun SearchScreen(
  myProfile: UserProfile,
  searchResult: UsernameClaim?,
  searchError: String?,
  isSearching: Boolean,
  contentPadding: PaddingValues,
  onSearchExactUsername: (String) -> Unit,
  onClearSearch: () -> Unit,
  onSendChatRequest: (UsernameClaim) -> Unit,
  onOpenChat: (String) -> Unit,
  onOpenUserProfile: (uid: String, username: String, displayName: String) -> Unit = { _, _, _ -> },
  existingChats: List<ChatThreadPreview> = emptyList(),
  partnerAvatarUrls: Map<String, String> = emptyMap(),
) {
  var query by rememberSaveable { mutableStateOf("") }

  // Filter existing chats matching query (by partner display name or username)
  val matchedExistingChats = remember(existingChats, query) {
    if (query.isBlank()) {
      existingChats
    } else {
      existingChats.filter {
        it.partnerDisplayName.contains(query, ignoreCase = true) ||
          it.partnerUsername.contains(query, ignoreCase = true)
      }
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(top = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = "Find & Add Contacts",
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
        color = MioColors.PrimaryText,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Search existing chats or query exact @username to connect.",
        style = MaterialTheme.typography.bodyMedium,
        color = MioColors.MutedRose,
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Liquid Glass Search Bar Pill with controlled tap/slide magnification physics
      LiquidGlassSearchPill(
        query = query,
        onQueryChange = { newQuery ->
          query = newQuery
          val trimmed = newQuery.trim().removePrefix("@").lowercase()
          if (trimmed.length >= 3 && MioConstants.USERNAME_REGEX.matches(trimmed)) {
            onSearchExactUsername(trimmed)
          } else {
            onClearSearch()
          }
        },
        onClear = {
          query = ""
          onClearSearch()
        },
        placeholder = "Search name or @username...",
        modifier = Modifier.widthIn(max = 560.dp),
        inputTestTag = "search_tab_input",
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Results / Reshaped Pill-Style Conversations List
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 560.dp)
          .weight(1f),
      ) {
        if (query.isNotBlank()) {
          if (isSearching) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = MioColors.RoseAccent)
            }
          } else if (searchResult != null) {
            LiquidGlassPillSurface(
              minHeight = 34.dp,
              accentHighlight = true,
              modifier = Modifier.padding(bottom = 10.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MioColors.RoseAccent),
                )
                Text(
                  text = "Exact Username Match",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MioColors.PrimaryText,
                )
              }
            }

            LiquidGlassPillSurface(
              minHeight = 72.dp,
              accentHighlight = true,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                  modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(MioRadii.md))
                    .clickable {
                      onOpenUserProfile(
                        searchResult.uid,
                        searchResult.username,
                        searchResult.displayName,
                      )
                    }
                    .padding(vertical = 2.dp)
                    .testTag("search_result_profile_target"),
                ) {
                  val resultAvatarUrl = partnerAvatarUrls[searchResult.uid].orEmpty()
                  Surface(
                    shape = CircleShape,
                    color = MioColors.RoseAccent.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, MioColors.RoseAccent.copy(alpha = 0.4f)),
                    modifier = Modifier.size(46.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      if (resultAvatarUrl.isNotBlank()) {
                        var imageLoaded by remember(resultAvatarUrl) { mutableStateOf(false) }
                        if (!imageLoaded) {
                          Text(
                            text = searchResult.username.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MioColors.RoseAccent,
                            fontWeight = FontWeight.Bold,
                          )
                        }
                        AsyncImage(
                          model = resultAvatarUrl,
                          contentDescription = searchResult.displayName.ifBlank { searchResult.username },
                          contentScale = ContentScale.Crop,
                          onSuccess = { imageLoaded = true },
                          onError = { imageLoaded = false },
                          modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                      } else {
                        Text(
                          text = searchResult.username.take(1).uppercase(),
                          style = MaterialTheme.typography.titleMedium,
                          color = MioColors.RoseAccent,
                          fontWeight = FontWeight.Bold,
                        )
                      }
                    }
                  }
                  Column {
                    Text(
                      text = "@${searchResult.username}",
                      style = MaterialTheme.typography.titleMedium,
                      color = MioColors.PrimaryText,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = "Available to connect",
                      style = MaterialTheme.typography.bodySmall,
                      color = MioColors.OnlineGreen,
                    )
                  }
                }

                Button(
                  onClick = { onSendChatRequest(searchResult) },
                  colors = ButtonDefaults.buttonColors(containerColor = MioColors.RoseAccent),
                  shape = RoundedCornerShape(MioRadii.pill),
                  contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                  modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("send_chat_request_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.PersonAdd,
                    contentDescription = null,
                    tint = MioColors.PureBlack,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text(
                    text = "Connect",
                    color = MioColors.PureBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                  )
                }
              }
            }
            Spacer(modifier = Modifier.height(16.dp))
          } else if (searchError != null && query.length >= 3) {
            LiquidGlassPillSurface(
              minHeight = 46.dp,
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            ) {
              Text(
                text = searchError,
                style = MaterialTheme.typography.bodyMedium,
                color = MioColors.MutedText,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
              )
            }
          }
        }

        // Reshaped "Your Conversations" Pill Header + Pill List Items
        if (matchedExistingChats.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            LiquidGlassPillSurface(
              minHeight = 36.dp,
              focalXFraction = 0.2f,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MioColors.RoseAccent),
                )
                Text(
                  text = if (query.isBlank()) "Your Conversations" else "Matching Contacts",
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.25.sp,
                  ),
                  color = MioColors.PrimaryText,
                )
                Surface(
                  shape = RoundedCornerShape(MioRadii.pill),
                  color = MioColors.RoseAccent.copy(alpha = 0.18f),
                  border = BorderStroke(0.8.dp, MioColors.RoseAccent.copy(alpha = 0.35f)),
                ) {
                  Text(
                    text = matchedExistingChats.size.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MioColors.RoseAccent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  )
                }
              }
            }
          }

          LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(
              top = 2.dp,
              bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            modifier = Modifier.fillMaxWidth(),
          ) {
            items(matchedExistingChats, key = { it.chatId }) { chat ->
              ConversationSearchPillRow(
                chat = chat,
                partnerAvatarUrl = partnerAvatarUrls[chat.partnerUid].orEmpty(),
                onClick = { onOpenChat(chat.chatId) },
                onAvatarClick = {
                  onOpenUserProfile(chat.partnerUid, chat.partnerUsername, chat.partnerDisplayName)
                },
              )
            }
          }
        } else if (query.isBlank()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f)
              .padding(bottom = contentPadding.calculateBottomPadding()),
            contentAlignment = Alignment.Center,
          ) {
            MioEmptyState(
              title = "Search contacts",
              body = "Type a partner's name or exact @username to find conversations and add new connections.",
              iconRes = R.drawable.ic_person_add,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ConversationSearchPillRow(
  chat: ChatThreadPreview,
  partnerAvatarUrl: String = "",
  onClick: () -> Unit,
  onAvatarClick: () -> Unit = {},
) {
  val isUnread = chat.unreadCount > 0
  val isOnline = chat.partnerOnline && chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny

  LiquidGlassPillSurface(
    onClick = onClick,
    accentHighlight = isUnread || chat.isMipActive,
    minHeight = 68.dp,
    focalXFraction = 0.18f,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("search_chat_item_${chat.chatId}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.weight(1f),
      ) {
        Box(
          modifier = Modifier
            .size(46.dp)
            .clickable(onClick = onAvatarClick)
            .testTag("search_avatar_${chat.chatId}"),
        ) {
          Box(
            modifier = Modifier
              .size(46.dp)
              .clip(CircleShape)
              .background(MioColors.PureBlack),
            contentAlignment = Alignment.Center,
          ) {
            if (partnerAvatarUrl.isNotBlank()) {
              var imageLoaded by remember(partnerAvatarUrl) { mutableStateOf(false) }
              if (!imageLoaded) {
                Icon(
                  painter = painterResource(id = R.drawable.ic_chat_avatar),
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(24.dp),
                )
              }
              AsyncImage(
                model = partnerAvatarUrl,
                contentDescription = chat.partnerDisplayName,
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                onError = { imageLoaded = false },
                modifier = Modifier.fillMaxSize(),
              )
            } else if (chat.isMipActive) {
              WaxSealEmblem(size = 34.dp)
            } else {
              Icon(
                painter = painterResource(id = R.drawable.ic_chat_avatar),
                contentDescription = chat.partnerDisplayName,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
              )
            }
          }
          if (partnerAvatarUrl.isNotBlank() && chat.isMipActive) {
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
              WaxSealEmblem(size = 15.dp)
            }
          }
          if (isOnline) {
            Surface(
              shape = CircleShape,
              color = MioColors.OnlineGreen,
              border = BorderStroke(1.5.dp, MioColors.PureBlack),
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(12.dp),
            ) {}
          }
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = chat.partnerDisplayName,
            style = MaterialTheme.typography.titleSmall.copy(
              fontSize = 15.5.sp,
              fontWeight = FontWeight.SemiBold,
            ),
            color = MioColors.PrimaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "@${chat.partnerUsername}",
            style = MaterialTheme.typography.bodySmall,
            color = if (isUnread) MioColors.RoseAccent else MioColors.MutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Spacer(modifier = Modifier.width(MioSpacing.xs))

      // Pill-shaped trailing badge & open action
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (isUnread) {
          Surface(
            shape = RoundedCornerShape(MioRadii.pill),
            color = MioColors.RoseAccent,
          ) {
            Text(
              text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = MioColors.PureBlack,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(MioRadii.pill),
          color = Color.White.copy(alpha = 0.08f),
          border = BorderStroke(0.8.dp, MioColors.GlassRimMid),
          modifier = Modifier.size(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
              contentDescription = "Open chat",
              tint = if (isUnread) MioColors.RoseAccent else MioColors.PrimaryText.copy(alpha = 0.85f),
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
    }
  }
}
