package com.example.game.core

import kotlin.math.sqrt

data class Vec3(val x: Float, val y: Float, val z: Float) {
  operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
  operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
  operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
  fun lengthXZ(): Float = sqrt(x * x + z * z)
  fun length(): Float = sqrt(x * x + y * y + z * z)
  fun normalized(): Vec3 {
    val l = length()
    return if (l > 1e-5f) Vec3(x / l, y / l, z / l) else Vec3(0f, 0f, 0f)
  }
}

enum class GameMode {
  ANIMAL, // Player blends in as an animal while AI hunter observes
  HUNTER, // Player plays as the hunter trying to spot & hit the AI impostor animal
}

enum class OnlineRole {
  ANIMAL, // Host plays as the hidden animal
  HUNTER, // Guest plays as the hunter
}

enum class AnimalSpecies(
  val displayName: String,
  val habitatName: String,
  val grazeLabel: String,
  val specialActionLabel: String,
  val baseWalkSpeed: Float,
  val baseRunSpeed: Float,
  val collisionRadius: Float,
  val eyeHeight: Float,
  val cameraDistance: Float,
  val cameraHeight: Float,
  val npcCount: Int,
  val likesWater: Boolean,
  val prefersHighGround: Boolean,
) {
  SHEEP(
    displayName = "Koyun",
    habitatName = "Koyun Çayırı",
    grazeLabel = "Otla",
    specialActionLabel = "Zıpla",
    baseWalkSpeed = 2.4f,
    baseRunSpeed = 5.4f,
    collisionRadius = 0.72f,
    eyeHeight = 1.05f,
    cameraDistance = 6.5f,
    cameraHeight = 2.65f,
    npcCount = 13,
    likesWater = false,
    prefersHighGround = false,
  ),
  GOAT(
    displayName = "Keçi",
    habitatName = "Keçi Yaylası",
    grazeLabel = "Otla",
    specialActionLabel = "Sıçra",
    baseWalkSpeed = 2.7f,
    baseRunSpeed = 6.0f,
    collisionRadius = 0.68f,
    eyeHeight = 1.15f,
    cameraDistance = 6.5f,
    cameraHeight = 2.75f,
    npcCount = 12,
    likesWater = false,
    prefersHighGround = true,
  ),
  COW(
    displayName = "İnek",
    habitatName = "İnek Otlak",
    grazeLabel = "Otla",
    specialActionLabel = "Gerin",
    baseWalkSpeed = 2.1f,
    baseRunSpeed = 4.9f,
    collisionRadius = 1.05f,
    eyeHeight = 1.48f,
    cameraDistance = 8.1f,
    cameraHeight = 3.35f,
    npcCount = 11,
    likesWater = false,
    prefersHighGround = false,
  ),
  CHICKEN(
    displayName = "Tavuk",
    habitatName = "Tavuk Çiftliği",
    grazeLabel = "Eşele",
    specialActionLabel = "Çırp",
    baseWalkSpeed = 2.2f,
    baseRunSpeed = 5.2f,
    collisionRadius = 0.42f,
    eyeHeight = 0.62f,
    cameraDistance = 4.8f,
    cameraHeight = 2.0f,
    npcCount = 14,
    likesWater = false,
    prefersHighGround = false,
  ),
  DUCK(
    displayName = "Ördek",
    habitatName = "Ördek Göleti",
    grazeLabel = "Dal",
    specialActionLabel = "Sıçrat",
    baseWalkSpeed = 2.1f,
    baseRunSpeed = 4.8f,
    collisionRadius = 0.48f,
    eyeHeight = 0.66f,
    cameraDistance = 5.4f,
    cameraHeight = 2.2f,
    npcCount = 13,
    likesWater = true,
    prefersHighGround = false,
  ),
  DEER(
    displayName = "Geyik",
    habitatName = "Geyik Korusu",
    grazeLabel = "Otla",
    specialActionLabel = "Sek",
    baseWalkSpeed = 2.9f,
    baseRunSpeed = 6.6f,
    collisionRadius = 0.78f,
    eyeHeight = 1.52f,
    cameraDistance = 7.3f,
    cameraHeight = 2.95f,
    npcCount = 11,
    likesWater = false,
    prefersHighGround = false,
  ),
}

enum class AnimalAction {
  IDLE,
  WALK,
  RUN,
  GRAZE,
  REST,
  SLEEP,
  SPECIAL,
  SWIM,
}

enum class HunterState {
  PATROL,
  APPROACH_GROUP,
  OBSERVE,
  STALK,
  AIM,
  FIRE,
  COOLDOWN,
}

enum class GamePhase {
  TITLE,
  PLAYING,
  PAUSED,
  VICTORY,
  DEFEAT,
}

data class RoundStats(
  val mode: GameMode,
  val species: AnimalSpecies,
  val survivedSeconds: Float,
  val totalRoundSeconds: Float,
  val hunterShotsFired: Int,
  val npcsHit: Int,
  val initialHerdSize: Int,
  val remainingHerdSize: Int,
  val playerActionsPerformed: Int,
  val playerWon: Boolean,
  val hunterAmmoLeft: Int = 0,
  val score: Int = 0,
  val grazePoints: Int = 0,
)

data class HudSnapshot(
  val mode: GameMode = GameMode.ANIMAL,
  val phase: GamePhase = GamePhase.TITLE,
  val species: AnimalSpecies = AnimalSpecies.SHEEP,
  val timeRemainingSeconds: Float = GameConfig.ROUND_DURATION_SECONDS,
  val remainingAnimals: Int = 14,
  val totalAnimals: Int = 14,
  val playerAction: AnimalAction = AnimalAction.IDLE,
  val isRunning: Boolean = false,
  val isPlayerInWater: Boolean = false,
  val isScoping: Boolean = false,
  val hunterAmmoLeft: Int = GameConfig.HUNTER_MODE_AMMO,
  val hunterShotsFired: Int = 0,
  val shotPulseId: Int = 0,
  val shotHitResult: Int = 0, // 0 none, 1 miss/npc, 2 target hit
  val isMuted: Boolean = false,
  val roundStats: RoundStats? = null,
  val roundNumber: Int = 0,
  val hunterAimWarning: Boolean = false,
  val hunterAlertLevel: Float = 0f, // 0..1 calm..aiming
  val score: Int = 0,
  val grazePoints: Int = 0,
  val grazeProgress: Float = 0f, // 0..1 fill toward next +1 pt every 10s
  val scorePulseId: Int = 0,
  val isOnlineMatch: Boolean = false,
  val onlineRole: OnlineRole? = null,
)
