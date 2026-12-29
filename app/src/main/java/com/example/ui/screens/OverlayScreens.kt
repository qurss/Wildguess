package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.core.GameMode
import com.example.game.core.RoundStats
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.DeepForest
import com.example.ui.theme.MeadowGreen
import com.example.ui.theme.MeadowGreenDark
import com.example.ui.theme.ScrimDark
import com.example.ui.theme.SoftBark
import com.example.ui.theme.SunGold
import com.example.ui.theme.WarmCream

@Composable
fun PauseOverlay(
  onResume: () -> Unit,
  onNewRound: () -> Unit,
  onMainMenu: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(ScrimDark),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(30.dp),
      color = WarmCream,
      shadowElevation = 14.dp,
      border = androidx.compose.foundation.BorderStroke(2.5.dp, Color(0xFFE7DAC0)),
      modifier = Modifier
        .widthIn(min = 280.dp, max = 360.dp)
        .padding(24.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 26.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = stringResource(R.string.paused_title),
          style = MaterialTheme.typography.displaySmall,
          color = DeepForest,
        )

        Button(
          onClick = onResume,
          shape = RoundedCornerShape(20.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MeadowGreen, contentColor = WarmCream),
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("resume_button"),
        ) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.action_resume), style = MaterialTheme.typography.titleLarge)
        }

        OutlinedButton(
          onClick = onNewRound,
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("pause_new_round_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = DeepForest)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.action_new_round), style = MaterialTheme.typography.titleMedium, color = DeepForest)
        }

        OutlinedButton(
          onClick = onMainMenu,
          shape = RoundedCornerShape(20.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("pause_menu_button"),
        ) {
          Icon(Icons.Rounded.Home, contentDescription = null, tint = SoftBark)
          Spacer(Modifier.width(8.dp))
          Text(stringResource(R.string.action_main_menu), style = MaterialTheme.typography.titleMedium, color = SoftBark)
        }
      }
    }
  }
}

@Composable
fun RoundResultOverlay(
  stats: RoundStats,
  isNewRecord: Boolean = false,
  submitError: String? = null,
  onLeaderboardClick: () -> Unit,
  onPlayAgain: () -> Unit,
  onMainMenu: () -> Unit,
) {
  val accent = if (stats.playerWon) MeadowGreen else DangerCoral
  val survivedSec = stats.survivedSeconds.toInt().coerceAtLeast(0)
  val timeText = "%d:%02d".format(survivedSec / 60, survivedSec % 60)
  val titleRes = when {
    stats.playerWon -> R.string.victory_title
    stats.mode == GameMode.HUNTER -> R.string.hunter_defeat_title
    else -> R.string.defeat_title
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(ScrimDark),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(30.dp),
      color = WarmCream,
      shadowElevation = 14.dp,
      modifier = Modifier
        .widthIn(min = 380.dp, max = 560.dp)
        .padding(20.dp)
        .border(2.5.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(30.dp)),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = if (stats.playerWon) Icons.Rounded.EmojiEvents else Icons.Rounded.Visibility,
            contentDescription = null,
            tint = if (stats.playerWon) SunGold else DangerCoral,
            modifier = Modifier.size(34.dp),
          )
          Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.displaySmall,
            color = if (stats.playerWon) MeadowGreenDark else DangerCoral,
          )
          if (isNewRecord) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = SunGold,
            ) {
              Text(
                text = stringResource(R.string.new_record),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = DeepForest,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }

        // Clean compact stats strip
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFF3EBD6), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          StatPill(stringResource(R.string.stat_species), stats.species.displayName)
          StatPill(stringResource(R.string.stat_score), "${stats.score}")
          StatPill(stringResource(R.string.stat_graze), "+${stats.grazePoints}")
          StatPill(stringResource(R.string.stat_time), timeText)
          StatPill(stringResource(R.string.stat_shots), "${stats.hunterShotsFired}")
        }

        if (!submitError.isNullOrBlank()) {
          Text(
            text = submitError,
            style = MaterialTheme.typography.labelMedium,
            color = DangerCoral,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onMainMenu,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
              .weight(0.95f)
              .height(52.dp)
              .testTag("result_menu_button"),
          ) {
            Icon(Icons.Rounded.Home, contentDescription = null, tint = SoftBark)
            Spacer(Modifier.width(5.dp))
            Text(stringResource(R.string.action_main_menu), style = MaterialTheme.typography.titleMedium, color = SoftBark)
          }

          OutlinedButton(
            onClick = onLeaderboardClick,
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(2.dp, SunGold),
            modifier = Modifier
              .weight(1.1f)
              .height(52.dp)
              .testTag("result_leaderboard_button"),
          ) {
            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = DeepForest)
            Spacer(Modifier.width(5.dp))
            Text(stringResource(R.string.leaderboard_title), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepForest)
          }

          Button(
            onClick = onPlayAgain,
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SunGold, contentColor = DeepForest),
            modifier = Modifier
              .weight(1.2f)
              .height(52.dp)
              .testTag("play_again_button"),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null)
            Spacer(Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.action_play_again),
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun StatPill(label: String, value: String) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(text = label, style = MaterialTheme.typography.labelMedium, color = SoftBark)
    Text(text = value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepForest)
  }
}
