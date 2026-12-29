package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.game.auth.onGoogleSignInClicked
import com.example.game.data.LeaderboardEntry
import com.example.game.data.LeaderboardUiState
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.DeepForest
import com.example.ui.theme.MeadowGreen
import com.example.ui.theme.MeadowGreenDark
import com.example.ui.theme.ScrimDark
import com.example.ui.theme.SoftBark
import com.example.ui.theme.SunGold
import com.example.ui.theme.SunGoldDark
import com.example.ui.theme.WarmCream

@Composable
fun LeaderboardOverlay(
  currentUserId: String?,
  uiState: LeaderboardUiState?,
  onSignInSuccess: () -> Unit,
  onSignOut: () -> Unit,
  onClose: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) } // 0 Genel, 1 Saklan, 2 Avla
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  var isSigningIn by remember { mutableStateOf(false) }
  var authError by remember { mutableStateOf<String?>(null) }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(ScrimDark),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(30.dp),
      color = WarmCream,
      shadowElevation = 16.dp,
      border = BorderStroke(3.dp, SunGold.copy(alpha = 0.72f)),
      modifier = Modifier
        .widthIn(min = 380.dp, max = 560.dp)
        .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Header row
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = SunGoldDark, modifier = Modifier.size(30.dp))
            Text(
              text = stringResource(R.string.leaderboard_title),
              style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
              color = DeepForest,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (currentUserId != null) {
              IconButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("leaderboard_sign_out_button"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = stringResource(R.string.action_sign_out), tint = SoftBark)
              }
            }
            IconButton(
              onClick = onClose,
              modifier = Modifier.testTag("leaderboard_close_button"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = DeepForest)
            }
          }
        }

        if (currentUserId == null) {
          // Clean Google Sign-In prompt
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(Color(0xFFF3EBD6), RoundedCornerShape(22.dp))
              .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.Star, contentDescription = null, tint = SunGold, modifier = Modifier.size(44.dp))
            Text(
              text = stringResource(R.string.leaderboard_sign_in_prompt),
              style = MaterialTheme.typography.titleMedium,
              color = DeepForest,
            )
            authError?.let { msg ->
              Text(text = msg, style = MaterialTheme.typography.bodySmall, color = DangerCoral)
            }
            Button(
              onClick = {
                isSigningIn = true
                authError = null
                onGoogleSignInClicked(
                  context = context,
                  credentialManager = credentialManager,
                  scope = scope,
                  onAuthSuccess = {
                    isSigningIn = false
                    onSignInSuccess()
                  },
                  onAuthError = { msg ->
                    isSigningIn = false
                    authError = msg
                  },
                  onAuthCancelled = { isSigningIn = false },
                )
              },
              enabled = !isSigningIn,
              shape = RoundedCornerShape(20.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MeadowGreen, contentColor = WarmCream),
              modifier = Modifier
                .height(52.dp)
                .testTag("leaderboard_google_signin_button"),
            ) {
              if (isSigningIn) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = WarmCream, strokeWidth = 2.dp)
              } else {
                Text(stringResource(R.string.action_google_sign_in), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
              }
            }
          }
        } else {
          // Filter tabs
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TabChip(
              label = stringResource(R.string.tab_all),
              selected = selectedTab == 0,
              modifier = Modifier.weight(1f),
              onClick = { selectedTab = 0 },
            )
            TabChip(
              label = stringResource(R.string.mode_hide),
              selected = selectedTab == 1,
              modifier = Modifier.weight(1f),
              onClick = { selectedTab = 1 },
            )
            TabChip(
              label = stringResource(R.string.mode_hunt),
              selected = selectedTab == 2,
              modifier = Modifier.weight(1f),
              onClick = { selectedTab = 2 },
            )
          }

          when (uiState) {
            null, LeaderboardUiState.Loading -> {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(170.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(color = MeadowGreen)
              }
            }
            is LeaderboardUiState.Error -> {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(140.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(text = uiState.message, style = MaterialTheme.typography.bodyMedium, color = DangerCoral)
              }
            }
            is LeaderboardUiState.Success -> {
              val sorted = remember(uiState.entries, selectedTab) {
                when (selectedTab) {
                  1 -> uiState.entries.sortedByDescending { it.bestAnimalScore }
                  2 -> uiState.entries.sortedByDescending { it.bestHunterScore }
                  else -> uiState.entries.sortedByDescending { it.bestScore }
                }
              }
              if (sorted.isEmpty()) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = stringResource(R.string.leaderboard_empty),
                    style = MaterialTheme.typography.titleMedium,
                    color = SoftBark,
                  )
                }
              } else {
                LazyColumn(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  itemsIndexed(sorted, key = { _, item -> item.userId.ifBlank { item.id } }) { idx, entry ->
                    LeaderboardRow(
                      rank = idx + 1,
                      entry = entry,
                      score = when (selectedTab) {
                        1 -> entry.bestAnimalScore
                        2 -> entry.bestHunterScore
                        else -> entry.bestScore
                      },
                      isMe = entry.userId == currentUserId,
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
private fun TabChip(
  label: String,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    color = if (selected) MeadowGreen else Color(0xFFF0E6CF),
    modifier = modifier.height(48.dp),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = if (selected) WarmCream else DeepForest,
      )
    }
  }
}

@Composable
private fun LeaderboardRow(
  rank: Int,
  entry: LeaderboardEntry,
  score: Long,
  isMe: Boolean,
) {
  val rankColor = when (rank) {
    1 -> SunGold
    2 -> Color(0xFFC5CDD4)
    3 -> Color(0xFFD59B6A)
    else -> Color(0xFFE7DAC0)
  }
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = if (isMe) Color(0xFFE4F2DC) else Color(0xFFF6EFE0),
    border = if (isMe) BorderStroke(2.dp, MeadowGreenDark) else null,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .size(30.dp)
          .background(rankColor, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "$rank",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = DeepForest,
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.displayName,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = DeepForest,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Grass, contentDescription = null, tint = MeadowGreenDark, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(2.dp))
            Text("${entry.totalGrazePoints}", style = MaterialTheme.typography.labelSmall, color = SoftBark)
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Pets, contentDescription = null, tint = SoftBark, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(2.dp))
            Text(entry.safeSpecies().displayName, style = MaterialTheme.typography.labelSmall, color = SoftBark)
          }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(
          imageVector = if (score > 0L) Icons.Rounded.Star else Icons.Rounded.GpsFixed,
          contentDescription = null,
          tint = SunGoldDark,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "$score",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = DeepForest,
        )
      }
    }
  }
}
