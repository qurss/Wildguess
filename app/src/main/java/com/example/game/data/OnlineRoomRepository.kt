package com.example.game.data

import android.content.Context
import com.example.R
import com.example.game.core.AnimalAction
import com.example.game.core.AnimalSpecies
import com.example.game.core.OnlineRole
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.abs
import kotlin.random.Random

/**
 * Spark-quota-efficient real-time 1v1 room repository.
 * - Uses named Firestore database via R.string.firestore_database_id.
 * - Throttles positional sync to ~2.5 Hz (400ms) and skips unchanged frames.
 * - Flushes immediately on action change, shot fired, or match completion.
 */
class OnlineRoomRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private val auth = Firebase.auth

  private var lastPushMs = 0L
  private var lastHostX = Float.NaN
  private var lastHostZ = Float.NaN
  private var lastHostYaw = Float.NaN
  private var lastHostAction = ""

  private var lastGuestX = Float.NaN
  private var lastGuestZ = Float.NaN
  private var lastGuestYaw = Float.NaN
  private var lastGuestPitch = Float.NaN
  private var lastGuestScoping = false
  private var lastGuestShotSeq = -1

  private fun requireUid(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("Çevrim içi oynamak için Google ile giriş yapmalısın.")

  private fun sanitizeName(raw: String?): String {
    val clean = raw
      ?.trim()
      ?.substringBefore("@")
      ?.take(24)
      ?.trim()
      .orEmpty()
    return if (clean.isNotEmpty()) clean else "Oyuncu"
  }

  private fun generateRoomCode(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return buildString(5) {
      repeat(5) { append(alphabet[Random.nextInt(alphabet.length)]) }
    }
  }

  fun resetSyncCache() {
    lastPushMs = 0L
    lastHostX = Float.NaN
    lastHostZ = Float.NaN
    lastHostYaw = Float.NaN
    lastHostAction = ""
    lastGuestX = Float.NaN
    lastGuestZ = Float.NaN
    lastGuestYaw = Float.NaN
    lastGuestPitch = Float.NaN
    lastGuestScoping = false
    lastGuestShotSeq = -1
  }

  suspend fun createRoom(species: AnimalSpecies): OnlineRoom {
    val uid = requireUid()
    val hostName = sanitizeName(auth.currentUser?.displayName)
    resetSyncCache()

    val code = generateRoomCode()
    val seed = (Random.nextInt(1, Int.MAX_VALUE)).toLong()
    val payload = hashMapOf(
      "roomId" to code,
      "status" to RoomStatus.WAITING.name,
      "species" to species.name,
      "mapSeed" to seed,
      "hostUid" to uid,
      "hostName" to hostName,
      "guestUid" to "",
      "guestName" to "",
      "hostX" to 0.0,
      "hostY" to 0.0,
      "hostZ" to 0.0,
      "hostYaw" to 0.0,
      "hostAction" to AnimalAction.IDLE.name,
      "guestX" to 16.0,
      "guestY" to 0.0,
      "guestZ" to 0.0,
      "guestYaw" to 0.0,
      "guestPitch" to 0.0,
      "guestScoping" to false,
      "guestShotSeq" to 0L,
      "guestShotDirX" to 0.0,
      "guestShotDirY" to 0.0,
      "guestShotDirZ" to -1.0,
      "winnerRole" to "",
      "createdAt" to FieldValue.serverTimestamp(),
      "updatedAt" to FieldValue.serverTimestamp(),
    )
    db.collection("rooms").document(code).set(payload).await()
    return OnlineRoom(
      roomId = code,
      status = RoomStatus.WAITING.name,
      species = species.name,
      mapSeed = seed,
      hostUid = uid,
      hostName = hostName,
    )
  }

  suspend fun joinRoom(rawCode: String): OnlineRoom {
    val uid = requireUid()
    val code = rawCode.trim().uppercase()
    if (!Regex("^[A-Z0-9]{5}$").matches(code)) {
      throw IllegalArgumentException("Oda kodu 5 karakter olmalı.")
    }
    val ref = db.collection("rooms").document(code)
    val snap = ref.get().await()
    if (!snap.exists()) {
      throw IllegalStateException("Oda bulunamadı.")
    }
    val room = snap.toObject(OnlineRoom::class.java)
      ?: throw IllegalStateException("Oda okunamadı.")
    if (room.hostUid == uid) {
      throw IllegalStateException("Kendi odana katılamazsın.")
    }
    if (room.status != RoomStatus.WAITING.name || room.guestUid.isNotEmpty()) {
      throw IllegalStateException("Bu oda dolu veya sona ermiş.")
    }
    resetSyncCache()
    val guestName = sanitizeName(auth.currentUser?.displayName)
    ref.update(
      mapOf(
        "guestUid" to uid,
        "guestName" to guestName,
        "status" to RoomStatus.PLAYING.name,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    ).await()
    return room.copy(guestUid = uid, guestName = guestName, status = RoomStatus.PLAYING.name)
  }

  fun observeRoom(roomId: String): Flow<OnlineRoom?> = flow {
    val uid = requireUid()
    emitAll(
      db.collection("rooms").document(roomId)
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) null else snapshot.toObject(OnlineRoom::class.java)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val toLog = firestoreError ?: (error as? Exception)
          if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, OperationType.GET, "rooms/$roomId")
          }
          throw error
        }
    )
  }

  suspend fun pushHostState(
    roomId: String,
    x: Float,
    y: Float,
    z: Float,
    yaw: Float,
    action: AnimalAction,
    force: Boolean = false,
  ) {
    val now = System.currentTimeMillis()
    val actionChanged = action.name != lastHostAction
    val moved = lastHostX.isNaN() || abs(x - lastHostX) > 0.14f || abs(z - lastHostZ) > 0.14f || abs(yaw - lastHostYaw) > 0.12f
    if (!force && !actionChanged) {
      if (!moved || now - lastPushMs < SYNC_INTERVAL_MS) return
    }
    lastPushMs = now
    lastHostX = x; lastHostZ = z; lastHostYaw = yaw; lastHostAction = action.name
    runCatching {
      db.collection("rooms").document(roomId).update(
        mapOf(
          "hostX" to x.toDouble().coerceIn(-75.0, 75.0),
          "hostY" to y.toDouble().coerceIn(-20.0, 40.0),
          "hostZ" to z.toDouble().coerceIn(-75.0, 75.0),
          "hostYaw" to wrapYaw(yaw).toDouble(),
          "hostAction" to action.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  suspend fun pushGuestState(
    roomId: String,
    x: Float,
    y: Float,
    z: Float,
    yaw: Float,
    pitch: Float,
    isScoping: Boolean,
    shotSeq: Int,
    shotDirX: Float,
    shotDirY: Float,
    shotDirZ: Float,
    force: Boolean = false,
  ) {
    val now = System.currentTimeMillis()
    val shotFired = shotSeq > lastGuestShotSeq && lastGuestShotSeq >= 0
    val scopeChanged = isScoping != lastGuestScoping
    val moved = lastGuestX.isNaN() ||
      abs(x - lastGuestX) > 0.14f ||
      abs(z - lastGuestZ) > 0.14f ||
      abs(yaw - lastGuestYaw) > 0.10f ||
      abs(pitch - lastGuestPitch) > 0.08f
    if (!force && !shotFired && !scopeChanged) {
      if (!moved || now - lastPushMs < SYNC_INTERVAL_MS) return
    }
    lastPushMs = now
    lastGuestX = x; lastGuestZ = z; lastGuestYaw = yaw; lastGuestPitch = pitch
    lastGuestScoping = isScoping; lastGuestShotSeq = shotSeq
    runCatching {
      db.collection("rooms").document(roomId).update(
        mapOf(
          "guestX" to x.toDouble().coerceIn(-75.0, 75.0),
          "guestY" to y.toDouble().coerceIn(-20.0, 40.0),
          "guestZ" to z.toDouble().coerceIn(-75.0, 75.0),
          "guestYaw" to wrapYaw(yaw).toDouble(),
          "guestPitch" to pitch.toDouble().coerceIn(-6.0, 6.0),
          "guestScoping" to isScoping,
          "guestShotSeq" to shotSeq.toLong().coerceIn(0L, 1000L),
          "guestShotDirX" to shotDirX.toDouble().coerceIn(-1.5, 1.5),
          "guestShotDirY" to shotDirY.toDouble().coerceIn(-1.5, 1.5),
          "guestShotDirZ" to shotDirZ.toDouble().coerceIn(-1.5, 1.5),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  suspend fun finishRoom(roomId: String, winnerRole: OnlineRole) {
    runCatching {
      db.collection("rooms").document(roomId).update(
        mapOf(
          "status" to RoomStatus.FINISHED.name,
          "winnerRole" to winnerRole.name,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }
  }

  suspend fun deleteRoom(roomId: String) {
    runCatching {
      db.collection("rooms").document(roomId).delete().await()
    }
  }

  private fun wrapYaw(raw: Float): Float {
    var a = raw
    val twoPi = (Math.PI * 2.0).toFloat()
    while (a > Math.PI) a -= twoPi
    while (a < -Math.PI) a += twoPi
    return a.coerceIn(-15f, 15f)
  }

  companion object {
    const val SYNC_INTERVAL_MS = 400L // ~2.5 Hz keeps 100 monthly players comfortably inside Spark free tier
  }
}
