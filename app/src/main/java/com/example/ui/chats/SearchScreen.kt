package com.example.ui.chats

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadPreview
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.example.ui.components.MioEmptyState
import com.example.ui.components.WaxSealEmblem
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing
import java.io.File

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
  existingChats: List<ChatThreadPreview> = emptyList(),
) {
  var query by rememberSaveable { mutableStateOf("") }

  // Filter existing chats matching query (by partner display name, username, or request status)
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
      .background(MioColors.PureBlack)
      .padding(bottom = contentPadding.calculateBottomPadding()),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .padding(horizontal = 20.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = "Find & Add Contacts",
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
        color = Color.White,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Search existing chats or query exact @username to connect.",
        style = MaterialTheme.typography.bodyMedium,
        color = MioColors.MutedRose,
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Search Bar Input
      Surface(
        shape = RoundedCornerShape(MioRadii.pill),
        color = MioColors.CardSurface,
        border = BorderStroke(1.dp, MioColors.SubtleBorder),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 560.dp)
          .heightIn(min = 52.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = "Search",
            tint = MioColors.MutedText,
            modifier = Modifier.size(22.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
          ) {
            if (query.isEmpty()) {
              Text(
                text = "Search name or @username...",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                color = MioColors.MutedText,
              )
            }
            BasicTextField(
              value = query,
              onValueChange = { newQuery ->
                query = newQuery
                val trimmed = newQuery.trim().removePrefix("@").lowercase()
                if (trimmed.length >= 3 && MioConstants.USERNAME_REGEX.matches(trimmed)) {
                  onSearchExactUsername(trimmed)
                } else {
                  onClearSearch()
                }
              },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                color = MioColors.PrimaryText,
              ),
              cursorBrush = SolidColor(MioColors.RoseAccent),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("search_tab_input"),
            )
          }
          if (query.isNotEmpty()) {
            Surface(
              onClick = {
                query = ""
                onClearSearch()
              },
              shape = CircleShape,
              color = Color.Transparent,
              modifier = Modifier.size(28.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Outlined.Close,
                  contentDescription = "Clear",
                  tint = MioColors.MutedText,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      // Results / Existing Contacts list container
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 560.dp)
          .weight(1f),
      ) {
        if (query.isNotBlank()) {
          // If searching an exact username, check searchResult or searchError
          if (isSearching) {
            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = MioColors.RoseAccent)
            }
          } else if (searchResult != null) {
            Text(
              text = "Exact Username Match",
              style = MaterialTheme.typography.labelMedium,
              color = MioColors.MutedRose,
              modifier = Modifier.padding(bottom = 8.dp),
            )
            Surface(
              shape = RoundedCornerShape(MioRadii.md),
              color = MioColors.CardSurface,
              border = BorderStroke(1.dp, MioColors.SubtleBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Surface(
                    shape = CircleShape,
                    color = MioColors.RoseAccent.copy(alpha = 0.2f),
                    modifier = Modifier.size(44.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = searchResult.username.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MioColors.RoseAccent,
                        fontWeight = FontWeight.Bold,
                      )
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
                  modifier = Modifier.testTag("send_chat_request_button"),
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
            Text(
              text = searchError,
              style = MaterialTheme.typography.bodyMedium,
              color = MioColors.MutedText,
              modifier = Modifier.padding(vertical = 12.dp),
            )
          }
        }

        // Existing matching chats / contacts
        if (matchedExistingChats.isNotEmpty()) {
          Text(
            text = if (query.isBlank()) "Your Conversations" else "Matching Contacts",
            style = MaterialTheme.typography.labelMedium,
            color = MioColors.MutedRose,
            modifier = Modifier.padding(bottom = 8.dp),
          )
          LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            items(matchedExistingChats, key = { it.chatId }) { chat ->
              Surface(
                onClick = { onOpenChat(chat.chatId) },
                shape = RoundedCornerShape(MioRadii.md),
                color = MioColors.CardSurface,
                border = BorderStroke(1.dp, MioColors.SubtleBorder),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("search_chat_item_${chat.chatId}"),
              ) {
                Row(
                  modifier = Modifier.padding(14.dp),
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
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MioColors.ReceivedBubble),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = chat.partnerDisplayName.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MioColors.RoseAccent,
                        fontWeight = FontWeight.Bold,
                      )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = chat.partnerDisplayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MioColors.PrimaryText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "@${chat.partnerUsername}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MioColors.MutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }

                  Icon(
                    imageVector = Icons.Outlined.ArrowForward,
                    contentDescription = "Open chat",
                    tint = MioColors.MutedText,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        } else if (query.isBlank()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
            contentAlignment = Alignment.Center,
          ) {
            MioEmptyState(
              title = "Search contacts",
              body = "Type a partner's name or exact @username to find conversations and add new connections.",
            )
          }
        }
      }
    }
  }
}
