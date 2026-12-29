package com.example.game.data

import androidx.annotation.Keep
import com.example.game.core.AnimalSpecies
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "Oyuncu",
  val bestScore: Long = 0L,
  val bestAnimalScore: Long = 0L,
  val bestHunterScore: Long = 0L,
  val totalWins: Long = 0L,
  val totalGrazePoints: Long = 0L,
  val lastSpecies: String = AnimalSpecies.SHEEP.name,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun safeSpecies(): AnimalSpecies =
    AnimalSpecies.entries.firstOrNull { it.name == lastSpecies } ?: AnimalSpecies.SHEEP
}
