package com.example.game.core

import com.example.game.ai.AnimalNpcPersonality

data class AnimalEntity(
  val entityKey: Int, // Opaque shuffled key assigned per round — no player correlation!
  val isPlayerControlled: Boolean, // In ANIMAL mode: player. In HUNTER mode: the AI impostor target!
  var x: Float,
  var y: Float,
  var z: Float,
  var yaw: Float,
  var vx: Float = 0f,
  var vz: Float = 0f,
  var action: AnimalAction = AnimalAction.IDLE,
  var actionTime: Float = 0f,
  var specialTimer: Float = 0f,
  var animPhase: Float = 0f,
  var gaitBlend: Float = 0f,    // 0 idle .. 1 full moving stride (prevents snapping legs)
  var runBlend: Float = 0f,     // 0 walk .. 1 bounding gallop
  var headDip: Float = 0f,
  var headDropY: Float = 0f,    // lowers neck pivot smoothly toward the grass
  var bodySit: Float = 0f,
  var bodyPitch: Float = 0f,    // smooth gallop/hop torso pitch
  var eyeClosed: Float = 0f,
  var hopHeight: Float = 0f,
  var turnBank: Float = 0f,     // subtle lean/bank into turns
  var squashY: Float = 1f,      // applied ONLY to torso mesh so legs stay rigid & grounded!
  var prevYaw: Float = 0f,
  var prevHop: Float = 0f,
  var breathPhase: Float = 0f,
  var chewPhase: Float = 0f,
  var earTwitch: Float = 0f,
  var earTwitchTimer: Float = 1.8f,
  var tailPhase: Float = 0f,
  var stepDustTimer: Float = 0f,
  var isInWater: Boolean = false,
  var alive: Boolean = true,
  var hitPopTimer: Float = -1f,
  var npcPersonality: AnimalNpcPersonality? = null,
  var npcStateTimer: Float = 0f,
  var npcTargetX: Float = 0f,
  var npcTargetZ: Float = 0f,
  var npcFollowKey: Int? = null,
  var panicTimer: Float = 0f,
  var blinkTimer: Float = 2f,
  var zzzTimer: Float = 0f,
  var sleepCurl: Float = 0f,
)

data class HunterEntity(
  var x: Float,
  var y: Float,
  var z: Float,
  var yaw: Float,
  var vx: Float = 0f,
  var vz: Float = 0f,
  var state: HunterState = HunterState.PATROL,
  var stateTimer: Float = 0f,
  var walkPhase: Float = 0f,
  var moveBlend: Float = 0f,
  var aimProgress: Float = 0f,
  var aimPitch: Float = 0f,
  var alertLevel: Float = 0f,
  var targetEntityKey: Int? = null,
  var targetWorldX: Float = 0f,
  var targetWorldZ: Float = 0f,
  var patrolX: Float = 0f,
  var patrolZ: Float = 0f,
  var recoilTimer: Float = 0f,
  var lookYawOffset: Float = 0f,
  var lastShotTime: Float = -100f,
  var shotsFired: Int = 0,
  var npcsHit: Int = 0,
  var muzzleFlashTimer: Float = 0f,
  var stepSoundTimer: Float = 0f,
)

data class ProjectileEntity(
  val startX: Float,
  val startY: Float,
  val startZ: Float,
  var x: Float,
  var y: Float,
  var z: Float,
  val vx: Float,
  val vy: Float,
  val vz: Float,
  var distTraveled: Float = 0f,
  var alive: Boolean = true,
)

data class ParticleEntity(
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float,
  var vy: Float,
  var vz: Float,
  var r: Float,
  var g: Float,
  var b: Float,
  var size: Float,
  var age: Float = 0f,
  val maxAge: Float = 0.85f,
  val gravity: Float = 6.5f,
  val isAmbientMote: Boolean = false,
  val isWaterRing: Boolean = false,
  val isScoreSparkle: Boolean = false,
  val isSleepOrb: Boolean = false,
  val isButterfly: Boolean = false,
  val isCalmRing: Boolean = false,
)
