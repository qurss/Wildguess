package com.example.game.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.core.RoundStats
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LeaderboardUiState {
  data object Loading : LeaderboardUiState
  data class Success(val entries: List<LeaderboardEntry>) : LeaderboardUiState
  data class Error(val message: String) : LeaderboardUiState
}

/**
 * Auth-scoped ViewModel created inside `key(uid)` ONLY after Google Sign-In.
 */
class LeaderboardViewModel(
  private val repository: LeaderboardRepository,
) : ViewModel() {

  val entriesState: StateFlow<LeaderboardUiState> = repository.observeTopScores()
    .map<List<LeaderboardEntry>, LeaderboardUiState> { LeaderboardUiState.Success(it) }
    .catch { error ->
      val firestoreError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
      if (firestoreError == null && error is CancellationException) throw error
      val root = firestoreError ?: error
      emit(LeaderboardUiState.Error(root.message ?: "Liderlik tablosu yüklenemedi."))
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = LeaderboardUiState.Loading,
    )

  private val _isNewRecord = MutableStateFlow(false)
  val isNewRecord: StateFlow<Boolean> = _isNewRecord.asStateFlow()

  private val _submitError = MutableStateFlow<String?>(null)
  val submitError: StateFlow<String?> = _submitError.asStateFlow()

  fun submitScore(stats: RoundStats) {
    _submitError.value = null
    viewModelScope.launch {
      val result = repository.submitRoundResult(stats)
      result.onSuccess { isRecord ->
        _isNewRecord.value = isRecord
      }.onFailure { err ->
        _submitError.value = err.localizedMessage ?: "Skor kaydedilemedi."
      }
    }
  }

  fun clearRoundBanner() {
    _isNewRecord.value = false
    _submitError.value = null
  }
}
