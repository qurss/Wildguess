package com.example.game.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

enum class RoomStatus {
  WAITING,
  PLAYING,
  FINISHED,
}

@Keep
@IgnoreExtraProperties
data class OnlineRoom(
  val roomId: String = "",
  val status: String = RoomStatus.WAITING.name,
  val species: String = "SHEEP",
  val mapSeed: Long = 1L,
  val hostUid: String = "",
  val hostName: String = "",
  val guestUid: String = "",
  val guestName: String = "",
  val hostX: Double = 0.0,
  val hostY: Double = 0.0,
  val hostZ: Double = 0.0,
  val hostYaw: Double = 0.0,
  val hostAction: String = "IDLE",
  val guestX: Double = 16.0,
  val guestY: Double = 0.0,
  val guestZ: Double = 0.0,
  val guestYaw: Double = 0.0,
  val guestPitch: Double = 0.0,
  val guestScoping: Boolean = false,
  val guestShotSeq: Long = 0L,
  val guestShotDirX: Double = 0.0,
  val guestShotDirY: Double = 0.0,
  val guestShotDirZ: Double = -1.0,
  val winnerRole: String = "",
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
)
