package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class MioDiscreteTab(
  val route: String,
  val label: String,
  val iconRes: Int,
  val activeColor: Color,
  val activePillBg: Color,
) {
  CHAT(
    route = "chats",
    label = "Chat",
    iconRes = com.example.R.drawable.ic_nav_chats,
    activeColor = Color(0xFF2A75E6), // Blue
    activePillBg = Color(0xFF2A75E6).copy(alpha = 0.25f),
  ),
  SEARCH(
    route = "search",
    label = "Search",
    iconRes = com.example.R.drawable.ic_nav_search,
    activeColor = Color(0xFFFFFFFF), // White
    activePillBg = Color.White.copy(alpha = 0.25f),
  ),
  CALLS(
    route = "calls",
    label = "Calls",
    iconRes = com.example.R.drawable.ic_nav_calls,
    activeColor = Color(0xFF22C55E), // Green
    activePillBg = Color(0xFF22C55E).copy(alpha = 0.25f),
  ),
  PROFILE(
    route = "settings",
    label = "Profile",
    iconRes = com.example.R.drawable.ic_nav_profile,
    activeColor = Color(0xFF000000), // Black
    activePillBg = Color(0xFFFFFFFF), // White background for Profile so black text is crisp and readable
  ),
}

@Composable
fun MioDiscreteBottomBar(
  currentRoute: String?,
  chatBadgeCount: Int,
  onTabSelected: (MioDiscreteTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 12.dp)
      .navigationBarsPadding(),
    contentAlignment = Alignment.Center,
  ) {
    // Clean Dark Fluid Glass Container (neutral dark palette like in reference video)
    Surface(
      modifier = Modifier
        .clip(RoundedCornerShape(36.dp))
        .border(
          BorderStroke(
            1.dp,
            Brush.linearGradient(
              colors = listOf(
                Color.White.copy(alpha = 0.2f),
                Color.White.copy(alpha = 0.05f),
              )
            )
          ),
          RoundedCornerShape(36.dp)
        ),
      color = Color(0xFF141418).copy(alpha = 0.90f),
      shadowElevation = 20.dp,
      tonalElevation = 20.dp,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        MioDiscreteTab.entries.forEach { tab ->
          val isSelected = when (tab) {
            MioDiscreteTab.CHAT -> currentRoute == "chats"
            MioDiscreteTab.SEARCH -> currentRoute == "search"
            MioDiscreteTab.CALLS -> currentRoute == "calls"
            MioDiscreteTab.PROFILE -> currentRoute == "settings"
          }

          val tintColor by animateColorAsState(
            targetValue = if (isSelected) tab.activeColor else Color(0xFF9CA3AF),
            animationSpec = spring(),
            label = "TabTint",
          )

          val pillColor by animateColorAsState(
            targetValue = if (isSelected) tab.activePillBg else Color.Transparent,
            animationSpec = spring(),
            label = "PillBg",
          )

          Surface(
            modifier = Modifier
              .clip(RoundedCornerShape(24.dp))
              .clickable { onTabSelected(tab) }
              .border(
                BorderStroke(
                  width = if (isSelected) 1.dp else 0.dp,
                  color = if (isSelected) tab.activeColor.copy(alpha = 0.4f) else Color.Transparent,
                ),
                shape = RoundedCornerShape(24.dp)
              )
              .testTag("nav_${tab.route}"),
            color = pillColor,
            shape = RoundedCornerShape(24.dp),
          ) {
            Box(
              modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
              ) {
                if (tab == MioDiscreteTab.CHAT && chatBadgeCount > 0) {
                  BadgedBox(
                    badge = {
                      Badge(
                        containerColor = Color(0xFF2A75E6),
                        contentColor = Color.White,
                      ) {
                        Text(if (chatBadgeCount > 99) "99+" else chatBadgeCount.toString())
                      }
                    },
                  ) {
                    Icon(
                      painter = painterResource(id = tab.iconRes),
                      contentDescription = tab.label,
                      tint = tintColor,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                } else {
                  Icon(
                    painter = painterResource(id = tab.iconRes),
                    contentDescription = tab.label,
                    tint = tintColor,
                    modifier = Modifier.size(20.dp),
                  )
                }

                AnimatedVisibility(
                  visible = isSelected,
                  enter = fadeIn(animationSpec = spring()) + expandHorizontally(animationSpec = spring(), expandFrom = Alignment.Start),
                  exit = fadeOut(animationSpec = spring()) + shrinkHorizontally(animationSpec = spring(), shrinkTowards = Alignment.Start),
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = tab.label,
                      color = tintColor,
                      style = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                      ),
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
