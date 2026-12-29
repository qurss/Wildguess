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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.game.auth.onGoogleSignInClicked
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.DeepForest
import com.example.ui.theme.MeadowGreen
import com.example.ui.theme.ScrimDark
import com.example.ui.theme.WaterTeal
import com.example.ui.theme.SoftBark
import com.example.ui.theme.SunGold
import com.example.ui.theme.WarmCream

@Composable
fun OnlineLobbyOverlay(
  currentUserId: String?,
  waitingRoomCode: String?,
  isBusy: Boolean,
  errorMessage: String?,
  onSignInSuccess: () -> Unit,
  onCreateRoom: () -> Unit,
  onJoinRoom: (String) -> Unit,
  onCancelWaiting: () -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  var joinCode by remember { mutableStateOf("") }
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
      border = BorderStroke(3.dp, WaterTeal.copy(alpha = 0.78f)),
      modifier = Modifier
        .widthIn(min = 380.dp, max = 520.dp)
        .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Groups, contentDescription = null, tint = WaterTeal, modifier = Modifier.size(30.dp))
            Text(
              text = stringResource(R.string.online_title),
              style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
              color = DeepForest,
            )
          }
          IconButton(
            onClick = {
              if (waitingRoomCode != null) onCancelWaiting()
              onClose()
            },
            modifier = Modifier.testTag("online_close_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = DeepForest)
          }
        }

        when {
          currentUserId == null -> {
            Text(
              text = stringResource(R.string.online_sign_in_prompt),
              style = MaterialTheme.typography.bodyLarge,
              color = SoftBark,
              textAlign = TextAlign.Center,
            )
            if (authError != null) {
              Text(text = authError!!, style = MaterialTheme.typography.bodyMedium, color = DangerCoral)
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
                )
              },
              enabled = !isSigningIn,
              shape = RoundedCornerShape(18.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MeadowGreen, contentColor = WarmCream),
              modifier = Modifier
                .height(52.dp)
                .fillMaxWidth()
                .testTag("online_sign_in_button"),
            ) {
              if (isSigningIn) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = WarmCream, strokeWidth = 2.5.dp)
              } else {
                Text(stringResource(R.string.action_google_sign_in), fontWeight = FontWeight.Bold)
              }
            }
          }

          waitingRoomCode != null -> {
            Text(
              text = stringResource(R.string.online_waiting),
              style = MaterialTheme.typography.titleMedium,
              color = SoftBark,
            )
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = SunGold.copy(alpha = 0.24f),
              border = BorderStroke(2.dp, SunGold),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = waitingRoomCode,
                style = MaterialTheme.typography.displaySmall.copy(
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 6.sp,
                ),
                color = DeepForest,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 14.dp),
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), color = WaterTeal, strokeWidth = 2.5.dp)
              Text(
                text = stringResource(R.string.online_host_role_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = SoftBark,
              )
            }
            Button(
              onClick = onCancelWaiting,
              shape = RoundedCornerShape(18.dp),
              colors = ButtonDefaults.buttonColors(containerColor = DangerCoral, contentColor = WarmCream),
              modifier = Modifier
                .height(48.dp)
                .testTag("online_cancel_button"),
            ) {
              Text(stringResource(R.string.online_cancel), fontWeight = FontWeight.Bold)
            }
          }

          else -> {
            Text(
              text = stringResource(R.string.online_role_summary),
              style = MaterialTheme.typography.bodyMedium,
              color = SoftBark,
              textAlign = TextAlign.Center,
            )
            if (errorMessage != null) {
              Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = DangerCoral,
                textAlign = TextAlign.Center,
              )
            }
            Button(
              onClick = onCreateRoom,
              enabled = !isBusy,
              shape = RoundedCornerShape(20.dp),
              colors = ButtonDefaults.buttonColors(containerColor = MeadowGreen, contentColor = WarmCream),
              modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("online_create_room_button"),
            ) {
              Icon(Icons.Rounded.AddCircle, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text(stringResource(R.string.online_create_room), fontWeight = FontWeight.Bold)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedTextField(
                value = joinCode,
                onValueChange = { raw ->
                  joinCode = raw.uppercase().filter { it.isLetterOrDigit() }.take(5)
                },
                label = { Text(stringResource(R.string.online_room_code)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = WaterTeal,
                  unfocusedBorderColor = SoftBark.copy(alpha = 0.4f),
                  focusedTextColor = DeepForest,
                  unfocusedTextColor = DeepForest,
                ),
                modifier = Modifier
                  .weight(1f)
                  .testTag("online_code_input"),
              )
              Button(
                onClick = { onJoinRoom(joinCode) },
                enabled = !isBusy && joinCode.length == 5,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = WaterTeal, contentColor = Color.White),
                modifier = Modifier
                  .height(54.dp)
                  .testTag("online_join_room_button"),
              ) {
                if (isBusy) {
                  CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.5.dp)
                } else {
                  Icon(Icons.Rounded.Login, contentDescription = null)
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.online_join_room), fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }
  }
}
