package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.game.GameViewModel
import com.example.game.auth.attemptAutoSignIn
import com.example.game.auth.signOutGoogle
import com.example.game.core.AnimalAction
import com.example.game.core.AnimalSpecies
import com.example.game.core.GamePhase
import com.example.game.core.OnlineRole
import com.example.game.data.LeaderboardRepository
import com.example.game.data.LeaderboardUiState
import com.example.game.data.LeaderboardViewModel
import com.example.game.data.OnlineRoomRepository
import com.example.game.data.RoomStatus
import com.example.game.engine.GameRenderer
import com.example.ui.screens.GameHud
import com.example.ui.screens.LeaderboardOverlay
import com.example.ui.screens.OnlineLobbyOverlay
import com.example.ui.screens.PauseOverlay
import com.example.ui.screens.RoundResultOverlay
import com.example.ui.screens.TitleScreen
import com.example.ui.theme.WildguiseTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val viewModel: GameViewModel by viewModels()
  private var glView: GLSurfaceView? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    hideSystemBars()

    setContent {
      WildguiseTheme {
        WildguiseApp(
          viewModel = viewModel,
          onGlViewCreated = { glView = it },
        )
      }
    }
  }

  override fun onResume() {
    super.onResume()
    hideSystemBars()
    glView?.onResume()
    viewModel.onActivityResume()
  }

  override fun onPause() {
    glView?.onPause()
    viewModel.onActivityPause()
    super.onPause()
  }

  private fun hideSystemBars() {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    controller.hide(WindowInsetsCompat.Type.systemBars())
  }
}

@Composable
private fun WildguiseApp(
  viewModel: GameViewModel,
  onGlViewCreated: (GLSurfaceView) -> Unit,
) {
  val hud by viewModel.hudState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  // Auth state driven strictly by FirebaseAuth listener
  val auth = remember { Firebase.auth }
  var currentUser by remember { mutableStateOf(auth.currentUser) }
  var showLeaderboard by remember { mutableStateOf(false) }
  var showOnlineLobby by remember { mutableStateOf(false) }
  var activeRoomId by remember { mutableStateOf<String?>(null) }
  var activeOnlineRole by remember { mutableStateOf<OnlineRole?>(null) }
  var onlineStartedRoomId by remember { mutableStateOf<String?>(null) }
  var onlineBusy by remember { mutableStateOf(false) }
  var onlineError by remember { mutableStateOf<String?>(null) }
  var lastSubmittedRound by remember { mutableIntStateOf(-1) }

  DisposableEffect(auth) {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
      currentUser = firebaseAuth.currentUser
    }
    auth.addAuthStateListener(listener)
    onDispose { auth.removeAuthStateListener(listener) }
  }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      scope = scope,
      onAuthSuccess = { currentUser = auth.currentUser },
      onUnauthenticated = { currentUser = null },
    )
  }

  val glSurfaceView = remember {
    GLSurfaceView(context).apply {
      setEGLContextClientVersion(3)
      preserveEGLContextOnPause = true
      setEGLConfigChooser(8, 8, 8, 8, 16, 0)
      setRenderer(GameRenderer(viewModel.simulation) { snapshot ->
        viewModel.onHudUpdate(snapshot)
      })
      renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }.also(onGlViewCreated)
  }

  DisposableEffect(Unit) {
    onDispose { glSurfaceView.onPause() }
  }

  BackHandler(enabled = showLeaderboard || showOnlineLobby || hud.phase != GamePhase.TITLE) {
    when {
      showLeaderboard -> showLeaderboard = false
      showOnlineLobby -> showOnlineLobby = false
      hud.phase == GamePhase.PLAYING -> viewModel.pauseGame()
      hud.phase == GamePhase.PAUSED -> viewModel.resumeGame()
      hud.phase == GamePhase.VICTORY || hud.phase == GamePhase.DEFEAT -> viewModel.returnToTitle()
      else -> Unit
    }
  }

  val uid = currentUser?.uid
  val renderContent: @Composable (
    leaderboardUiState: LeaderboardUiState?,
    isNewRecord: Boolean,
    submitError: String?,
    onClearBanner: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: (String) -> Unit,
    onLeaveOnlineRoom: () -> Unit,
  ) -> Unit = { leaderboardUiState, isNewRecord, submitError, onClearBanner, onCreateRoom, onJoinRoom, onLeaveOnlineRoom ->
    Box(modifier = Modifier.fillMaxSize()) {
      AndroidView(
        factory = { glSurfaceView },
        modifier = Modifier.fillMaxSize(),
      )

      when (hud.phase) {
        GamePhase.TITLE -> {
          TitleScreen(
            isMuted = hud.isMuted,
            isSignedIn = uid != null,
            onStartMode = { mode ->
              onClearBanner()
              viewModel.startNewRound(mode)
            },
            onOnlineClick = {
              onlineError = null
              showOnlineLobby = true
            },
            onLeaderboardClick = { showLeaderboard = true },
            onToggleMute = { viewModel.toggleMute() },
          )
        }
        GamePhase.PLAYING -> {
          GameHud(
            hud = hud,
            onMoveInput = viewModel::setMoveInput,
            onRunHeldChange = viewModel::setRunHeld,
            onActionClick = viewModel::triggerAction,
            onScopeHeldChange = viewModel::setScopeHeld,
            onFireClick = viewModel::fireHunterShot,
            onOrbitCamera = viewModel::orbitCamera,
            onPauseClick = viewModel::pauseGame,
            onToggleMute = viewModel::toggleMute,
          )
        }
        GamePhase.PAUSED -> {
          GameHud(
            hud = hud,
            onMoveInput = { _, _ -> },
            onRunHeldChange = {},
            onActionClick = {},
            onScopeHeldChange = {},
            onFireClick = {},
            onOrbitCamera = { _, _ -> },
            onPauseClick = viewModel::resumeGame,
            onToggleMute = viewModel::toggleMute,
          )
          PauseOverlay(
            onResume = viewModel::resumeGame,
            onNewRound = {
              onClearBanner()
              viewModel.startNewRound()
            },
            onMainMenu = {
              onClearBanner()
              onLeaveOnlineRoom()
              viewModel.returnToTitle()
            },
          )
        }
        GamePhase.VICTORY, GamePhase.DEFEAT -> {
          hud.roundStats?.let { stats ->
            RoundResultOverlay(
              stats = stats,
              isNewRecord = isNewRecord,
              submitError = submitError,
              onLeaderboardClick = { showLeaderboard = true },
              onPlayAgain = {
                onClearBanner()
                onLeaveOnlineRoom()
                viewModel.startNewRound()
              },
              onMainMenu = {
                onClearBanner()
                onLeaveOnlineRoom()
                viewModel.returnToTitle()
              },
            )
          }
        }
      }

      if (showOnlineLobby) {
        OnlineLobbyOverlay(
          currentUserId = uid,
          waitingRoomCode = if (activeOnlineRole == OnlineRole.ANIMAL && onlineStartedRoomId != activeRoomId) activeRoomId else null,
          isBusy = onlineBusy,
          errorMessage = onlineError,
          onSignInSuccess = { currentUser = auth.currentUser },
          onCreateRoom = onCreateRoom,
          onJoinRoom = onJoinRoom,
          onCancelWaiting = onLeaveOnlineRoom,
          onClose = {
            if (onlineStartedRoomId != activeRoomId) onLeaveOnlineRoom()
            showOnlineLobby = false
          },
        )
      }

      if (showLeaderboard) {
        LeaderboardOverlay(
          currentUserId = uid,
          uiState = leaderboardUiState,
          onSignInSuccess = { currentUser = auth.currentUser },
          onSignOut = {
            signOutGoogle(credentialManager, scope) {
              onLeaveOnlineRoom()
              currentUser = null
              showLeaderboard = false
              showOnlineLobby = false
            }
          },
          onClose = { showLeaderboard = false },
        )
      }
    }
  }

  // Strictly gate authenticated Firestore ViewModel & Online 1v1 sync behind key(uid)
  if (uid != null && uid.isNotBlank()) {
    key(uid) {
      val leaderboardVm: LeaderboardViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
          initializer { LeaderboardViewModel(LeaderboardRepository(context.applicationContext)) }
        },
      )
      val roomRepo = remember(uid) { OnlineRoomRepository(context.applicationContext) }
      val uiState by leaderboardVm.entriesState.collectAsStateWithLifecycle()
      val isNewRecord by leaderboardVm.isNewRecord.collectAsStateWithLifecycle()
      val submitError by leaderboardVm.submitError.collectAsStateWithLifecycle()

      val leaveRoom: () -> Unit = {
        val code = activeRoomId
        activeRoomId = null
        activeOnlineRole = null
        onlineStartedRoomId = null
        onlineBusy = false
        onlineError = null
        if (code != null) {
          scope.launch { roomRepo.deleteRoom(code) }
        }
      }

      val createRoom: () -> Unit = {
        scope.launch {
          onlineBusy = true
          onlineError = null
          runCatching {
            val sp = viewModel.simulation.roundSelector.nextSpecies()
            roomRepo.createRoom(sp)
          }.onSuccess { room ->
            activeRoomId = room.roomId
            activeOnlineRole = OnlineRole.ANIMAL
            onlineStartedRoomId = null
            onlineBusy = false
          }.onFailure { err ->
            onlineBusy = false
            onlineError = err.localizedMessage ?: "Oda oluşturulamadı."
          }
        }
      }

      val joinRoom: (String) -> Unit = { rawCode ->
        scope.launch {
          onlineBusy = true
          onlineError = null
          runCatching {
            roomRepo.joinRoom(rawCode)
          }.onSuccess { room ->
            val sp = runCatching { AnimalSpecies.valueOf(room.species) }.getOrDefault(AnimalSpecies.SHEEP)
            activeRoomId = room.roomId
            activeOnlineRole = OnlineRole.HUNTER
            onlineStartedRoomId = room.roomId
            showOnlineLobby = false
            onlineBusy = false
            viewModel.startOnlineRound(sp, room.mapSeed, OnlineRole.HUNTER)
          }.onFailure { err ->
            onlineBusy = false
            onlineError = err.localizedMessage ?: "Odaya katılınamadı."
          }
        }
      }

      // Real-time listener for active online 1v1 room
      LaunchedEffect(activeRoomId, activeOnlineRole, uid) {
        val roomId = activeRoomId ?: return@LaunchedEffect
        val role = activeOnlineRole ?: return@LaunchedEffect
        runCatching {
          roomRepo.observeRoom(roomId).collect { room ->
            if (room == null) return@collect
            if (role == OnlineRole.ANIMAL && room.status == RoomStatus.PLAYING.name && onlineStartedRoomId != room.roomId) {
              val sp = runCatching { AnimalSpecies.valueOf(room.species) }.getOrDefault(AnimalSpecies.SHEEP)
              onlineStartedRoomId = room.roomId
              showOnlineLobby = false
              viewModel.startOnlineRound(sp, room.mapSeed, OnlineRole.ANIMAL)
            }
            if (room.status == RoomStatus.PLAYING.name) {
              if (role == OnlineRole.ANIMAL) {
                viewModel.simulation.applyRemoteHunterState(
                  x = room.guestX.toFloat(),
                  y = room.guestY.toFloat(),
                  z = room.guestZ.toFloat(),
                  yaw = room.guestYaw.toFloat(),
                  pitch = room.guestPitch.toFloat(),
                  isScoping = room.guestScoping,
                  shotSeq = room.guestShotSeq.toInt(),
                  shotDirX = room.guestShotDirX.toFloat(),
                  shotDirY = room.guestShotDirY.toFloat(),
                  shotDirZ = room.guestShotDirZ.toFloat(),
                )
              } else {
                val act = runCatching { AnimalAction.valueOf(room.hostAction) }.getOrDefault(AnimalAction.IDLE)
                viewModel.simulation.applyRemoteAnimalState(
                  x = room.hostX.toFloat(),
                  y = room.hostY.toFloat(),
                  z = room.hostZ.toFloat(),
                  yaw = room.hostYaw.toFloat(),
                  action = act,
                )
              }
            } else if (room.status == RoomStatus.FINISHED.name && room.winnerRole.isNotEmpty()) {
              val winRole = runCatching { OnlineRole.valueOf(room.winnerRole) }.getOrNull()
              if (winRole != null) {
                viewModel.simulation.applyRemoteMatchResult(winRole)
              }
            }
          }
        }.onFailure { err ->
          onlineError = err.localizedMessage ?: "Bağlantı kesildi."
        }
      }

      // Throttled Spark-friendly local state publisher (~2.5 Hz, instant on shot/action/finish)
      LaunchedEffect(activeRoomId, activeOnlineRole, hud.phase, uid) {
        val roomId = activeRoomId ?: return@LaunchedEffect
        val role = activeOnlineRole ?: return@LaunchedEffect
        if (hud.phase == GamePhase.VICTORY || hud.phase == GamePhase.DEFEAT) {
          val winner = viewModel.simulation.getPendingWinnerRole()
          if (winner != null) {
            roomRepo.finishRoom(roomId, winner)
          }
          return@LaunchedEffect
        }
        if (hud.phase != GamePhase.PLAYING) return@LaunchedEffect
        while (isActive) {
          val sim = viewModel.simulation
          if (role == OnlineRole.ANIMAL) {
            sim.getPlayerAnimal()?.let { p ->
              roomRepo.pushHostState(roomId, p.x, p.y, p.z, p.yaw, p.action)
            }
          } else {
            val h = sim.hunter
            roomRepo.pushGuestState(
              roomId = roomId,
              x = h.x,
              y = h.y,
              z = h.z,
              yaw = h.yaw,
              pitch = h.aimPitch,
              isScoping = sim.scopeHeld,
              shotSeq = sim.localShotSeq,
              shotDirX = sim.lastLocalShotDirX,
              shotDirY = sim.lastLocalShotDirY,
              shotDirZ = sim.lastLocalShotDirZ,
            )
          }
          delay(120L)
        }
      }

      LaunchedEffect(hud.phase, hud.roundNumber, hud.roundStats, uid) {
        val stats = hud.roundStats
        if ((hud.phase == GamePhase.VICTORY || hud.phase == GamePhase.DEFEAT) &&
          stats != null &&
          hud.roundNumber != lastSubmittedRound
        ) {
          lastSubmittedRound = hud.roundNumber
          leaderboardVm.submitScore(stats)
        }
      }

      renderContent(uiState, isNewRecord, submitError, { leaderboardVm.clearRoundBanner() }, createRoom, joinRoom, leaveRoom)
    }
  } else {
    renderContent(null, false, null, {}, {}, {}, {})
  }
}
