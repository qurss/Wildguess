package com.example.game

import androidx.lifecycle.ViewModel
import com.example.game.audio.AudioEngine
import com.example.game.core.AnimalAction
import com.example.game.core.AnimalSpecies
import com.example.game.core.GameMode
import com.example.game.core.GamePhase
import com.example.game.core.GameSimulation
import com.example.game.core.HudSnapshot
import com.example.game.core.OnlineRole
import com.example.game.world.HabitatCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GameViewModel : ViewModel() {
  val audioEngine = AudioEngine()

  val simulation = GameSimulation(
    onSfx = { sfx -> audioEngine.playSfx(sfx) },
    onBiomeChanged = { species ->
      val cfg = HabitatCatalog.forSpecies(species)
      audioEngine.setBiome(species, cfg.audioProfile)
    },
  )

  private val _hudState = MutableStateFlow(simulation.toHudSnapshot())
  val hudState: StateFlow<HudSnapshot> = _hudState.asStateFlow()

  init {
    audioEngine.start()
  }

  fun onHudUpdate(snapshot: HudSnapshot) {
    _hudState.value = snapshot
  }

  fun startNewRound(mode: GameMode = simulation.mode) {
    simulation.startNewRound(mode)
    audioEngine.setPaused(false)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun startOnlineRound(species: AnimalSpecies, seed: Long, role: OnlineRole) {
    simulation.setupOnlineRound(species, seed, role, startImmediately = true)
    audioEngine.setPaused(false)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun pauseGame() {
    simulation.setPaused(true)
    audioEngine.setPaused(true)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun resumeGame() {
    simulation.setPaused(false)
    audioEngine.setPaused(false)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun returnToTitle() {
    simulation.returnToTitle()
    audioEngine.setPaused(false)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun toggleMute() {
    val muted = audioEngine.toggleMute()
    simulation.setMuted(muted)
    _hudState.value = simulation.toHudSnapshot()
  }

  fun setMoveInput(x: Float, y: Float) {
    simulation.moveInputX = x
    simulation.moveInputY = y
  }

  fun setRunHeld(held: Boolean) {
    simulation.runHeld = held
  }

  fun setScopeHeld(held: Boolean) {
    simulation.setScope(held)
  }

  fun fireHunterShot() {
    simulation.triggerHunterFire()
  }

  fun triggerAction(action: AnimalAction) {
    simulation.triggerManualAction(action)
  }

  fun orbitCamera(deltaYaw: Float, deltaPitch: Float) {
    simulation.addCameraOrbit(deltaYaw, deltaPitch)
  }

  fun onActivityPause() {
    audioEngine.setPaused(true)
  }

  fun onActivityResume() {
    if (simulation.phase != GamePhase.PAUSED) {
      audioEngine.setPaused(false)
    }
  }

  override fun onCleared() {
    audioEngine.release()
    super.onCleared()
  }
}
