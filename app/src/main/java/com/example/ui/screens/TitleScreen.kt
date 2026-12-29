package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.core.GameMode
import com.example.ui.theme.DeepForest
import com.example.ui.theme.MeadowGreen
import com.example.ui.theme.MeadowGreenDark
import com.example.ui.theme.SunGold
import com.example.ui.theme.SunGoldDark
import com.example.ui.theme.WarmCream
import com.example.ui.theme.WaterTeal
import com.example.ui.theme.WaterTealDark

@Composable
fun TitleScreen(
  isMuted: Boolean,
  isSignedIn: Boolean = false,
  onStartMode: (GameMode) -> Unit,
  onOnlineClick: () -> Unit = {},
  onLeaderboardClick: () -> Unit,
  onToggleMute: () -> Unit,
) {
  var entered by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { entered = true }
  val titleScale by animateFloatAsState(
    targetValue = if (entered) 1f else 0.88f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
    label = "title_scale",
  )

  val previewPainter = if (LocalInspectionMode.current) {
    painterResource(R.drawable.img_wildguise_hero_1798473591995)
  } else null

  Box(modifier = Modifier.fillMaxSize()) {
    AsyncImage(
      model = R.drawable.img_wildguise_hero_1798473591995,
      contentDescription = stringResource(R.string.hero_content_desc),
      placeholder = previewPainter,
      error = previewPainter,
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .fillMaxSize()
        .alpha(0.90f),
    )

    // Warm golden sunlit gradient framing
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(
              Color(0x552E2414),
              Color(0x181B2C1B),
              Color(0x70261E11),
            )
          )
        )
    )

    Box(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
      // Top-left plump golden Leaderboard pill
      Surface(
        onClick = onLeaderboardClick,
        shape = RoundedCornerShape(999.dp),
        color = WarmCream.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(2.dp, SunGold.copy(alpha = 0.85f)),
        modifier = Modifier
          .align(Alignment.TopStart)
          .height(48.dp)
          .testTag("title_leaderboard_button"),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 16.dp),
        ) {
          Box {
            Icon(
              imageVector = Icons.Rounded.EmojiEvents,
              contentDescription = stringResource(R.string.leaderboard_title),
              tint = SunGoldDark,
              modifier = Modifier.size(22.dp),
            )
            if (isSignedIn) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .align(Alignment.TopEnd)
                  .offset(x = 3.dp, y = (-2).dp)
                  .background(MeadowGreen, CircleShape)
                  .border(1.dp, WarmCream, CircleShape)
              )
            }
          }
          Spacer(Modifier.width(7.dp))
          Text(
            text = stringResource(R.string.leaderboard_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = DeepForest,
          )
        }
      }

      // Top-right plump sound toggle
      Surface(
        shape = CircleShape,
        color = WarmCream.copy(alpha = 0.92f),
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE7DAC0)),
        modifier = Modifier.align(Alignment.TopEnd),
      ) {
        IconButton(
          onClick = onToggleMute,
          modifier = Modifier.testTag("title_mute_button"),
        ) {
          Icon(
            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = stringResource(if (isMuted) R.string.action_unmute else R.string.action_mute),
            tint = DeepForest,
          )
        }
      }

      // Clean minimal centered logo + two chunky tactile mode buttons (ZERO clutter text!)
      Column(
        modifier = Modifier
          .align(Alignment.Center)
          .scale(titleScale),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(26.dp),
      ) {
        Text(
          text = "WILDGUISE",
          style = MaterialTheme.typography.displayLarge.copy(
            fontSize = 66.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.5.sp,
          ),
          color = WarmCream,
        )

        Row(
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ChunkyModeButton(
            label = stringResource(R.string.mode_hide),
            icon = Icons.Rounded.Pets,
            topColor = MeadowGreen,
            lipColor = MeadowGreenDark,
            contentColor = WarmCream,
            tag = "mode_animal_button",
            onClick = { onStartMode(GameMode.ANIMAL) },
          )
          ChunkyModeButton(
            label = stringResource(R.string.mode_hunt),
            icon = Icons.Rounded.GpsFixed,
            topColor = SunGold,
            lipColor = SunGoldDark,
            contentColor = DeepForest,
            tag = "mode_hunter_button",
            onClick = { onStartMode(GameMode.HUNTER) },
          )
          ChunkyModeButton(
            label = stringResource(R.string.mode_online),
            icon = Icons.Rounded.Groups,
            topColor = WaterTeal,
            lipColor = WaterTealDark,
            contentColor = WarmCream,
            tag = "mode_online_button",
            onClick = onOnlineClick,
          )
        }
      }
    }
  }
}

@Composable
private fun ChunkyModeButton(
  label: String,
  icon: ImageVector,
  topColor: Color,
  lipColor: Color,
  contentColor: Color,
  tag: String,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed) 0.93f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "btn_scale",
  )

  Box(
    modifier = Modifier
      .scale(scale)
      .height(72.dp)
      .width(176.dp),
  ) {
    // Bottom 3D plump bevel lip
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = 6.dp)
        .background(lipColor, RoundedCornerShape(26.dp))
    )
    Surface(
      onClick = onClick,
      interactionSource = interaction,
      shape = RoundedCornerShape(26.dp),
      color = topColor,
      modifier = Modifier
        .height(66.dp)
        .width(176.dp)
        .offset(y = if (pressed) 5.dp else 0.dp)
        .border(2.5.dp, WarmCream.copy(alpha = 0.72f), RoundedCornerShape(26.dp))
        .testTag(tag),
    ) {
      Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = contentColor,
          modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = contentColor,
        )
      }
    }
  }
}
