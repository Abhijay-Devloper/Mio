package com.example.ui.settings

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.ui.theme.MioColors
import com.example.ui.theme.MioRadii
import com.example.ui.theme.MioSpacing

@Composable
fun CategoryPickerScreen(
  currentCategory: String,
  isSubmitting: Boolean,
  actionError: String?,
  onBack: () -> Unit,
  onSaveCategory: (String) -> Unit,
  onClearError: () -> Unit = {},
) {
  var selectedCategory by rememberSaveable(currentCategory) { mutableStateOf(currentCategory) }
  var searchQuery by rememberSaveable { mutableStateOf("") }

  val filteredCategories = remember(searchQuery) {
    val q = searchQuery.trim()
    if (q.isEmpty()) {
      MioConstants.PROFILE_CATEGORIES
    } else {
      MioConstants.PROFILE_CATEGORIES.filter { it.contains(q, ignoreCase = true) }
    }
  }

  val canSave = selectedCategory.isNotBlank() && !isSubmitting

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MioColors.PureBlack)
      .imePadding(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Top bar: <- Category  ✓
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
            enabled = !isSubmitting,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("category_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = "Back",
              tint = MioColors.PrimaryText,
            )
          }
          Text(
            text = MioCopy.CATEGORY_PICKER_TITLE,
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
          IconButton(
            onClick = { onSaveCategory(selectedCategory) },
            enabled = canSave,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("category_save_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Check,
              contentDescription = "Save category",
              tint = if (canSave) {
                MioColors.RoseAccent
              } else {
                MioColors.MutedText.copy(alpha = 0.35f)
              },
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
        .padding(horizontal = MioSpacing.md),
    ) {
      if (!actionError.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(MioRadii.md),
          color = MioColors.DangerEmber.copy(alpha = 0.14f),
          border = BorderStroke(1.dp, MioColors.DangerEmber.copy(alpha = 0.5f)),
          modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = MioSpacing.sm)
            .clickable(onClick = onClearError),
        ) {
          Text(
            text = actionError,
            color = MioColors.DangerEmber,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(MioSpacing.sm),
          )
        }
      }

      Spacer(Modifier.height(MioSpacing.sm))

      // Heading & Subtitle
      Text(
        text = MioCopy.CATEGORY_PICKER_HEADING,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = MioColors.PrimaryText,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )

      Spacer(Modifier.height(MioSpacing.xs))

      Text(
        text = MioCopy.CATEGORY_PICKER_SUBTITLE,
        style = MaterialTheme.typography.bodyMedium,
        color = MioColors.MutedText,
        textAlign = TextAlign.Center,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = MioSpacing.sm),
      )

      Spacer(Modifier.height(MioSpacing.md))

      // Rounded Dark Search Bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clip(RoundedCornerShape(MioRadii.md))
          .background(MioColors.CardSurface)
          .border(1.dp, MioColors.SubtleBorder, RoundedCornerShape(MioRadii.md))
          .padding(horizontal = MioSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MioSpacing.xs),
      ) {
        Icon(
          imageVector = Icons.Outlined.Search,
          contentDescription = null,
          tint = MioColors.MutedText,
          modifier = Modifier.size(20.dp),
        )

        Box(
          modifier = Modifier.weight(1f),
          contentAlignment = Alignment.CenterStart,
        ) {
          if (searchQuery.isEmpty()) {
            Text(
              text = MioCopy.CATEGORY_PICKER_SEARCH_HINT,
              style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
              color = MioColors.MutedText,
            )
          }
          BasicTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(
              fontSize = 16.sp,
              color = MioColors.PrimaryText,
            ),
            cursorBrush = SolidColor(MioColors.RoseAccent),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("category_search_input"),
          )
        }

        if (searchQuery.isNotEmpty()) {
          IconButton(
            onClick = { searchQuery = "" },
            modifier = Modifier.size(36.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Close,
              contentDescription = "Clear search",
              tint = MioColors.MutedText,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      Spacer(Modifier.height(MioSpacing.md))

      // Section label: "Suggested"
      Text(
        text = MioCopy.CATEGORY_PICKER_SUGGESTED_LABEL,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MioColors.PrimaryText,
        modifier = Modifier.padding(bottom = MioSpacing.xs),
      )

      if (filteredCategories.isEmpty()) {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = MioCopy.CATEGORY_PICKER_EMPTY_SEARCH,
            style = MaterialTheme.typography.bodyMedium,
            color = MioColors.MutedText,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .navigationBarsPadding(),
          contentPadding = PaddingValues(bottom = MioSpacing.lg),
        ) {
          items(filteredCategories, key = { it }) { category ->
            val isSelected = selectedCategory.equals(category, ignoreCase = true)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(MioRadii.sm))
                .clickable(
                  enabled = !isSubmitting,
                  role = Role.RadioButton,
                ) {
                  selectedCategory = category
                }
                .semantics { selected = isSelected }
                .padding(vertical = 4.dp)
                .testTag("category_option_$category"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = category,
                style = MaterialTheme.typography.bodyLarge,
                color = MioColors.PrimaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                  .weight(1f)
                  .padding(end = MioSpacing.md),
              )
              RadioButton(
                selected = isSelected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                  selectedColor = MioColors.RoseAccent,
                  unselectedColor = MioColors.MutedText,
                ),
              )
            }
          }
        }
      }
    }
  }
}
