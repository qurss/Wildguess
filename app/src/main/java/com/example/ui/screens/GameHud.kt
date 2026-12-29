package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Waves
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.core.AnimalAction
import com.example.game.core.GameConfig
import com.example.game.core.GameMode
import com.example.game.core.HudSnapshot
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.DeepForest
import com.example.ui.theme.MeadowGreen
import com.example.ui.theme.MeadowGreenDark
import com.example.ui.theme.SoftBark
import com.example.ui.theme.SunGold
import com.example.ui.theme.SunGoldDark
import com.example.ui.theme.WarmCream
import com.example.ui.theme.WaterTeal
import kotlin.math.hypot

@Composable
fun GameHud(
  hud: HudSnapshot,
  onMoveInput: (Float, Float) -> Unit,
  onRunHeldChange: (Boolean) -> Unit,
  onActionClick: (AnimalAction) -> Unit,
  onScopeHeldChange: (Boolean) -> Unit,
  onFireClick: () -> Unit,
  onOrbitCamera: (Float, Float) -> Unit,
  onPauseClick: () -> Unit,
  onToggleMute: () -> Unit,
) {
  val totalSec = hud.timeRemainingSeconds.toInt().coerceAtLeast(0)
  val timerStr = "%d:%02d".format(totalSec / 60, totalSec % 60)
  val isUrgent = totalSec <= 25
  val showThreatGlow = hud.mode == GameMode.ANIMAL && hud.hunterAlertLevel > 0.72f

  // Subtle floating +1 golden pop when scorePulseId advances
  val popAnim = remember { Animatable(0f) }
  var showPop by remember { mutableStateOf(false) }
  LaunchedEffect(hud.scorePulseId) {
    if (hud.scorePulseId > 0) {
      showPop = true
      popAnim.snapTo(0f)
      popAnim.animateTo(1f, animationSpec = tween(durationMillis = 850))
      showPop = false
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "threat_pulse")
  val threatPulse by infiniteTransition.animateFloat(
    initialValue = 0.65f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
    label = "threat_alpha",
  )

  Box(modifier = Modifier.fillMaxSize()) {
    // Subtle pulsing coral edge glow when hunter is actively aiming/suspicious
    if (showThreatGlow) {
      val intensity = ((hud.hunterAlertLevel - 0.72f) / 0.28f).coerceIn(0f, 1f) * threatPulse
      Canvas(modifier = Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.maxDimension * 0.72f
        drawRect(
          brush = Brush.radialGradient(
            0.0f to Color.Transparent,
            0.60f to Color.Transparent,
            1.0f to DangerCoral.copy(alpha = 0.42f * intensity),
            center = c,
            radius = r,
          )
        )
      }
    }

    // Sleek Scope / Crosshair overlay in Hunter Mode
    if (hud.mode == GameMode.HUNTER) {
      if (hud.isScoping) {
        ScopeOverlay(modifier = Modifier.fillMaxSize())
      } else {
        // Subtle clean center reticle
        Canvas(modifier = Modifier.fillMaxSize()) {
          val c = Offset(size.width / 2f, size.height / 2f)
          drawCircle(color = WarmCream.copy(alpha = 0.85f), radius = 14.dp.toPx(), center = c, style = Stroke(2.dp.toPx()))
          drawCircle(color = SunGold, radius = 3.2.dp.toPx(), center = c)
        }
      }
    }

    // Smooth right-half camera drag pad
    Box(
      modifier = Modifier
        .fillMaxHeight()
        .fillMaxWidth(0.58f)
        .align(Alignment.CenterEnd)
        .pointerInput(Unit) {
          detectDragGestures { change, dragAmount ->
            change.consume()
            onOrbitCamera(-dragAmount.x * 0.0052f, dragAmount.y * 0.0036f)
          }
        }
        .testTag("camera_drag_area")
    )

    // Minimal clean HUD chrome
    Box(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
      // Top-left compact herd/ammo + score pills
      Row(
        modifier = Modifier.align(Alignment.TopStart),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = WarmCream.copy(alpha = 0.90f),
          shadowElevation = 5.dp,
          border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE7DAC0)),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
          ) {
            if (hud.mode == GameMode.HUNTER) {
              // 3 plump dart ammo pips
              repeat(GameConfig.HUNTER_MODE_AMMO) { idx ->
                Box(
                  modifier = Modifier
                    .size(16.dp)
                    .background(
                      if (idx < hud.hunterAmmoLeft) DangerCoral else Color(0xFFD5C8AE),
                      CircleShape,
                    )
                    .border(1.5.dp, if (idx < hud.hunterAmmoLeft) WarmCream else Color.Transparent, CircleShape)
                )
                if (idx < GameConfig.HUNTER_MODE_AMMO - 1) Spacer(Modifier.width(6.dp))
              }
            } else {
              Icon(
                imageVector = if (hud.isPlayerInWater) Icons.Rounded.Waves else Icons.Rounded.Groups,
                contentDescription = null,
                tint = if (hud.isPlayerInWater) WaterTeal else MeadowGreen,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "${hud.remainingAnimals}",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = DeepForest,
              )
            }
          }
        }

        // Live Score Pill with floating golden +1 pop
        Box {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = WarmCream.copy(alpha = 0.92f),
            shadowElevation = 5.dp,
            border = androidx.compose.foundation.BorderStroke(2.dp, SunGold.copy(alpha = 0.85f)),
            modifier = Modifier.testTag("score_badge"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = stringResource(R.string.stat_score),
                tint = SunGoldDark,
                modifier = Modifier.size(20.dp),
              )
              Spacer(Modifier.width(5.dp))
              Text(
                text = "${hud.score}",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = DeepForest,
              )
            }
          }

          if (showPop) {
            val t = popAnim.value
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = SunGold,
              shadowElevation = 4.dp,
              modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 12.dp, y = (16f - 44f * t).dp)
                .alpha((1f - t * t).coerceIn(0f, 1f))
                .scale(0.95f + 0.2f * (1f - t)),
            ) {
              Text(
                text = "+1",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = DeepForest,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
      }

      // Top-center plump timer pill
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isUrgent) DangerCoral else DeepForest.copy(alpha = 0.84f),
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(2.dp, WarmCream.copy(alpha = 0.45f)),
        modifier = Modifier
          .align(Alignment.TopCenter)
          .testTag("timer_badge"),
      ) {
        Text(
          text = timerStr,
          style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
          color = WarmCream,
          modifier = Modifier.padding(horizontal = 22.dp, vertical = 7.dp),
        )
      }

      // Top-right plump mute + pause circles
      Row(
        modifier = Modifier.align(Alignment.TopEnd),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = CircleShape,
          color = WarmCream.copy(alpha = 0.90f),
          shadowElevation = 5.dp,
          border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE7DAC0)),
        ) {
          IconButton(onClick = onToggleMute, modifier = Modifier.testTag("hud_mute_button")) {
            Icon(
              imageVector = if (hud.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
              contentDescription = stringResource(if (hud.isMuted) R.string.action_unmute else R.string.action_mute),
              tint = DeepForest,
            )
          }
        }
        Surface(
          shape = CircleShape,
          color = WarmCream.copy(alpha = 0.90f),
          shadowElevation = 5.dp,
          border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE7DAC0)),
        ) {
          IconButton(onClick = onPauseClick, modifier = Modifier.testTag("hud_pause_button")) {
            Icon(
              imageVector = Icons.Rounded.Pause,
              contentDescription = stringResource(R.string.action_pause),
              tint = DeepForest,
            )
          }
        }
      }

      // Bottom-left extra-plump Virtual Joystick
      VirtualJoystick(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(start = 6.dp, bottom = 4.dp)
          .testTag("virtual_joystick"),
        onInput = onMoveInput,
      )

      // Bottom-right plump tactile controls matching active mode!
      if (hud.mode == GameMode.ANIMAL) {
        Column(
          modifier = Modifier.align(Alignment.BottomEnd),
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlumpActionPill(
              label = hud.species.grazeLabel,
              icon = Icons.Rounded.Grass,
              active = hud.playerAction == AnimalAction.GRAZE,
              activeColor = MeadowGreen,
              activeLip = MeadowGreenDark,
              progress = hud.grazeProgress.coerceIn(0f, 1f),
              tag = "action_graze",
              onClick = { onActionClick(AnimalAction.GRAZE) },
            )
            PlumpActionPill(
              label = stringResource(R.string.action_rest),
              icon = Icons.Rounded.SelfImprovement,
              active = hud.playerAction == AnimalAction.REST,
              activeColor = WaterTeal,
              activeLip = Color(0xFF2B7D82),
              tag = "action_rest",
              onClick = { onActionClick(AnimalAction.REST) },
            )
            PlumpActionPill(
              label = stringResource(R.string.action_sleep),
              icon = Icons.Rounded.Bedtime,
              active = hud.playerAction == AnimalAction.SLEEP,
              activeColor = Color(0xFF6B6CA8),
              activeLip = Color(0xFF474878),
              tag = "action_sleep",
              onClick = { onActionClick(AnimalAction.SLEEP) },
            )
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom,
          ) {
            PlumpActionPill(
              label = hud.species.specialActionLabel,
              icon = Icons.Rounded.AutoAwesome,
              active = hud.playerAction == AnimalAction.SPECIAL,
              activeColor = SunGold,
              activeLip = SunGoldDark,
              activeContent = DeepForest,
              tag = "action_special",
              onClick = { onActionClick(AnimalAction.SPECIAL) },
            )
            PlumpHoldCircle(
              label = stringResource(R.string.action_run),
              icon = Icons.AutoMirrored.Rounded.DirectionsRun,
              active = hud.isRunning,
              topColor = if (hud.isRunning) SunGold else WarmCream,
              lipColor = if (hud.isRunning) SunGoldDark else Color(0xFFCBBFA5),
              contentColor = DeepForest,
              sizeDp = 82,
              tag = "run_button",
              onHeldChange = onRunHeldChange,
            )
          }
        }
      } else {
        // HUNTER MODE controls: Scope hold + Run hold + Big Juicy Fire button!
        Row(
          modifier = Modifier.align(Alignment.BottomEnd),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          PlumpHoldCircle(
            label = stringResource(R.string.action_run),
            icon = Icons.AutoMirrored.Rounded.DirectionsRun,
            active = hud.isRunning,
            topColor = if (hud.isRunning) SunGold else WarmCream,
            lipColor = if (hud.isRunning) SunGoldDark else Color(0xFFCBBFA5),
            contentColor = DeepForest,
            sizeDp = 72,
            tag = "run_button",
            onHeldChange = onRunHeldChange,
          )
          PlumpHoldCircle(
            label = stringResource(R.string.action_scope),
            icon = Icons.Rounded.CenterFocusStrong,
            active = hud.isScoping,
            topColor = if (hud.isScoping) WaterTeal else WarmCream,
            lipColor = if (hud.isScoping) Color(0xFF2B7D82) else Color(0xFFCBBFA5),
            contentColor = if (hud.isScoping) WarmCream else DeepForest,
            sizeDp = 78,
            tag = "scope_button",
            onHeldChange = onScopeHeldChange,
          )
          PlumpFireButton(
            label = stringResource(R.string.action_fire),
            enabled = hud.hunterAmmoLeft > 0,
            onClick = onFireClick,
          )
        }
      }
    }
  }
}

@Composable
private fun ScopeOverlay(modifier: Modifier = Modifier) {
  Box(modifier = modifier) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val c = Offset(size.width / 2f, size.height / 2f)
      val r = size.minDimension * 0.42f
      drawRect(
        brush = Brush.radialGradient(
          0.0f to Color.Transparent,
          0.62f to Color.Transparent,
          0.74f to Color(0xDD131C13),
          1.0f to Color(0xFA0E140E),
          center = c,
          radius = r * 1.45f,
        )
      )
      drawCircle(color = Color(0xFFD6AD4B), radius = r, center = c, style = Stroke(4.dp.toPx()))
      drawLine(Color(0xBB1A241A), Offset(c.x - r, c.y), Offset(c.x - 16.dp.toPx(), c.y), 2.dp.toPx())
      drawLine(Color(0xBB1A241A), Offset(c.x + 16.dp.toPx(), c.y), Offset(c.x + r, c.y), 2.dp.toPx())
      drawLine(Color(0xBB1A241A), Offset(c.x, c.y - r), Offset(c.x, c.y - 16.dp.toPx()), 2.dp.toPx())
      drawLine(Color(0xBB1A241A), Offset(c.x, c.y + 16.dp.toPx()), Offset(c.x, c.y + r), 2.dp.toPx())
      drawCircle(color = DangerCoral, radius = 4.dp.toPx(), center = c)
    }
  }
}

@Composable
private fun PlumpActionPill(
  label: String,
  icon: ImageVector,
  active: Boolean,
  activeColor: Color,
  activeLip: Color,
  activeContent: Color = WarmCream,
  progress: Float = 0f,
  tag: String,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed) 0.92f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
    label = "pill_scale",
  )
  val face = if (active) activeColor else WarmCream.copy(alpha = 0.94f)
  val lip = if (active) activeLip else Color(0xFFCBBFA5)
  val fg = if (active) activeContent else DeepForest

  Box(
    modifier = Modifier
      .scale(scale)
      .height(58.dp),
  ) {
    Box(
      modifier = Modifier
        .matchParentSize()
        .padding(top = 5.dp)
        .background(lip, RoundedCornerShape(20.dp))
    )
    Surface(
      onClick = onClick,
      interactionSource = interaction,
      shape = RoundedCornerShape(20.dp),
      color = face,
      modifier = Modifier
        .height(53.dp)
        .offset(y = if (pressed) 4.dp else 0.dp)
        .border(2.dp, WarmCream.copy(alpha = if (active) 0.85f else 0.65f), RoundedCornerShape(20.dp))
        .testTag(tag),
    ) {
      Box(
        modifier = Modifier
          .fillMaxHeight()
          .clip(RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
      ) {
        if (progress > 0.01f) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .fillMaxWidth(progress)
              .height(5.dp)
              .background(SunGold)
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(horizontal = 16.dp),
        ) {
          Icon(imageVector = icon, contentDescription = label, tint = fg, modifier = Modifier.size(21.dp))
          Spacer(Modifier.width(7.dp))
          Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = fg,
          )
        }
      }
    }
  }
}

@Composable
private fun PlumpHoldCircle(
  label: String,
  icon: ImageVector,
  active: Boolean,
  topColor: Color,
  lipColor: Color,
  contentColor: Color,
  sizeDp: Int,
  tag: String,
  onHeldChange: (Boolean) -> Unit,
) {
  val scale by animateFloatAsState(
    targetValue = if (active) 0.93f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
    label = "circle_scale",
  )

  Box(
    modifier = Modifier
      .scale(scale)
      .size(sizeDp.dp),
  ) {
    Box(
      modifier = Modifier
        .size((sizeDp - 6).dp)
        .align(Alignment.BottomCenter)
        .background(lipColor, CircleShape)
    )
    Surface(
      shape = CircleShape,
      color = topColor.copy(alpha = 0.96f),
      border = androidx.compose.foundation.BorderStroke(2.5.dp, WarmCream.copy(alpha = 0.82f)),
      modifier = Modifier
        .size((sizeDp - 6).dp)
        .align(Alignment.TopCenter)
        .offset(y = if (active) 5.dp else 0.dp)
        .pointerInput(Unit) {
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            onHeldChange(true)
            do {
              val event = awaitPointerEvent()
            } while (event.changes.any { it.pressed })
            onHeldChange(false)
          }
        }
        .testTag(tag),
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(imageVector = icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(28.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          color = contentColor,
        )
      }
    }
  }
}

@Composable
private fun PlumpFireButton(
  label: String,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled) 0.90f else 1f,
    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
    label = "fire_scale",
  )
  val top = if (enabled) DangerCoral else Color(0xFFB5ACA0)
  val lip = if (enabled) Color(0xFFAE3F32) else Color(0xFF8C847A)

  Box(
    modifier = Modifier
      .scale(scale)
      .size(92.dp),
  ) {
    Box(
      modifier = Modifier
        .size(85.dp)
        .align(Alignment.BottomCenter)
        .background(lip, CircleShape)
    )
    Surface(
      onClick = onClick,
      enabled = enabled,
      interactionSource = interaction,
      shape = CircleShape,
      color = top,
      border = androidx.compose.foundation.BorderStroke(3.dp, WarmCream.copy(alpha = 0.85f)),
      modifier = Modifier
        .size(85.dp)
        .align(Alignment.TopCenter)
        .offset(y = if (pressed) 6.dp else 0.dp)
        .testTag("fire_button"),
    ) {
      Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.GpsFixed,
          contentDescription = label,
          tint = WarmCream,
          modifier = Modifier.size(34.dp),
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = WarmCream,
        )
      }
    }
  }
}

@Composable
private fun VirtualJoystick(
  modifier: Modifier = Modifier,
  onInput: (Float, Float) -> Unit,
) {
  val density = LocalDensity.current
  val outerRadiusPx = with(density) { 68.dp.toPx() }
  val maxKnobPx = with(density) { 44.dp.toPx() }
  var knobOffset by remember { mutableStateOf(Offset.Zero) }

  Box(
    modifier = modifier
      .size(144.dp)
      .pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          val center = Offset(size.width / 2f, size.height / 2f)
          fun emit(pos: Offset) {
            val raw = pos - center
            val d = hypot(raw.x, raw.y)
            val clamped = if (d > maxKnobPx) raw * (maxKnobPx / d) else raw
            knobOffset = clamped
            onInput(clamped.x / maxKnobPx, clamped.y / maxKnobPx)
          }
          emit(down.position)
          do {
            val ev = awaitPointerEvent()
            val pointer = ev.changes.firstOrNull { it.id == down.id }
            if (pointer != null && pointer.pressed) {
              emit(pointer.position)
              pointer.consume()
            } else break
          } while (true)
          knobOffset = Offset.Zero
          onInput(0f, 0f)
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val c = Offset(size.width / 2f, size.height / 2f)
      drawCircle(color = WarmCream.copy(alpha = 0.28f), radius = outerRadiusPx, center = c)
      drawCircle(color = WarmCream.copy(alpha = 0.68f), radius = outerRadiusPx, center = c, style = Stroke(4.dp.toPx()))
      val kPos = c + knobOffset
      // Plump 3D knob lip + cream face + green thumb dimple
      drawCircle(color = Color(0xFFCBBFA5), radius = 30.dp.toPx(), center = kPos + Offset(0f, 5.dp.toPx()))
      drawCircle(color = WarmCream.copy(alpha = 0.96f), radius = 30.dp.toPx(), center = kPos)
      drawCircle(color = MeadowGreen, radius = 13.dp.toPx(), center = kPos)
    }
  }
}
