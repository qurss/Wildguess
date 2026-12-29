package com.example.game.data

import android.content.Context
import com.example.R
import com.example.game.core.GameMode
import com.example.game.core.RoundStats
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LeaderboardRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private val auth = Firebase.auth

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("Skor kaydetmek için Google ile giriş yapmalısın.")

  private fun sanitizeDisplayName(raw: String?): String {
    val clean = raw
      ?.trim()
      ?.substringBefore("@")
      ?.take(28)
      ?.trim()
      .orEmpty()
    return if (clean.isNotEmpty()) clean else "Oyuncu"
  }

  /**
   * Real-time global Top 25 leaderboard stream aligned 1:1 with firestore.rules.
   * Caller must be authenticated with Google before collecting.
   */
  fun observeTopScores(): Flow<List<LeaderboardEntry>> = flow {
    val uid = requireUserId()
    val path = "leaderboard"
    emitAll(
      db.collection(path)
        .whereGreaterThanOrEqualTo("bestScore", 0L)
        .orderBy("bestScore", Query.Direction.DESCENDING)
        .limit(25)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            LeaderboardEntry::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val toLog = firestoreError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  /**
   * Monotonically creates or updates the signed-in player's leaderboard record.
   * Returns true if a brand-new personal high score was achieved!
   */
  suspend fun submitRoundResult(stats: RoundStats): Result<Boolean> {
    var docPath = "leaderboard"
    return try {
      val uid = requireUserId()
      val user = auth.currentUser
      val displayName = sanitizeDisplayName(user?.displayName ?: user?.email)
      val docRef = db.collection("leaderboard").document(uid)
      docPath = docRef.path

      val roundScore = stats.score.coerceIn(0, 100000).toLong()
      val grazeAdd = stats.grazePoints.coerceIn(0, 10000).toLong()
      val winAdd = if (stats.playerWon) 1L else 0L

      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload = mapOf(
          "userId" to uid,
          "displayName" to displayName,
          "bestScore" to roundScore,
          "bestAnimalScore" to if (stats.mode == GameMode.ANIMAL) roundScore else 0L,
          "bestHunterScore" to if (stats.mode == GameMode.HUNTER) roundScore else 0L,
          "totalWins" to winAdd,
          "totalGrazePoints" to grazeAdd,
          "lastSpecies" to stats.species.name,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).await()
        Result.success(roundScore > 0L)
      } else {
        val raw = snap.data.orEmpty()
        val prevBest = (raw["bestScore"] as? Number)?.toLong() ?: 0L
        val prevAnimal = (raw["bestAnimalScore"] as? Number)?.toLong() ?: 0L
        val prevHunter = (raw["bestHunterScore"] as? Number)?.toLong() ?: 0L
        val prevWins = (raw["totalWins"] as? Number)?.toLong() ?: 0L
        val prevGraze = (raw["totalGrazePoints"] as? Number)?.toLong() ?: 0L

        val newBest = maxOf(prevBest, roundScore)
        val newAnimal = if (stats.mode == GameMode.ANIMAL) maxOf(prevAnimal, roundScore) else prevAnimal
        val newHunter = if (stats.mode == GameMode.HUNTER) maxOf(prevHunter, roundScore) else prevHunter

        val updateMap = mapOf(
          "displayName" to displayName,
          "bestScore" to newBest.coerceIn(0L, 100000L),
          "bestAnimalScore" to newAnimal.coerceIn(0L, 100000L),
          "bestHunterScore" to newHunter.coerceIn(0L, 100000L),
          "totalWins" to (prevWins + winAdd).coerceIn(0L, 100000L),
          "totalGrazePoints" to (prevGraze + grazeAdd).coerceIn(0L, 100000L),
          "lastSpecies" to stats.species.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.update(updateMap).await()
        Result.success(roundScore > prevBest)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }
}
