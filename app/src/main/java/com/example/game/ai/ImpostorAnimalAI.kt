package com.example.game.ai

import com.example.game.core.AnimalAction
import com.example.game.core.AnimalEntity
import com.example.game.core.AnimalSpecies
import com.example.game.core.GameConfig
import com.example.game.core.HunterEntity
import com.example.game.world.HabitatMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Clever AI controlling the hidden "Impostor" animal when the player is in HUNTER mode.
 * Mostly blends into the herd smoothly, while making subtle realistic human-like tells:
 * - Slightly nervously glancing away or drifting off when the hunter stares nearby
 * - Occasional short nervous sprint or playful hop at slightly mismatched moments
 * - Taking brief sharp direction adjustments while trying to reposition into the group
 */
class ImpostorAnimalAI(private val random: Random) {
  private var slipCooldown = 4.5f
  private var nervousness = 0f
  private var currentTargetX = 0f
  private var currentTargetZ = 0f
  private var stateTimer = 0f

  fun reset() {
    slipCooldown = 4.0f + random.nextFloat() * 4.0f
    nervousness = 0f
    stateTimer = 1.5f
  }

  fun update(
    impostor: AnimalEntity,
    allAlive: List<AnimalEntity>,
    hunter: HunterEntity,
    species: AnimalSpecies,
    map: HabitatMap,
    dt: Float,
  ) {
    stateTimer -= dt
    slipCooldown -= dt
    impostor.actionTime += dt

    val distToHunter = hypot(impostor.x - hunter.x, impostor.z - hunter.z)
    // Check if player hunter is looking roughly toward the impostor
    val toImpostorYaw = atan2(impostor.x - hunter.x, impostor.z - hunter.z)
    var lookDiff = toImpostorYaw - hunter.yaw
    while (lookDiff > PI.toFloat()) lookDiff -= 2f * PI.toFloat()
    while (lookDiff < -PI.toFloat()) lookDiff += 2f * PI.toFloat()
    val beingWatched = kotlin.math.abs(lookDiff) < 0.42f && distToHunter < 24f

    if (beingWatched) {
      nervousness = (nervousness + dt * (if (distToHunter < 14f) 0.50f else 0.30f)).coerceAtMost(1.3f)
    } else {
      nervousness = (nervousness - dt * 0.14f).coerceAtLeast(0f)
    }

    // Herd centroid & separation
    var herdX = 0f; var herdZ = 0f; var herdCount = 0
    var sepX = 0f; var sepZ = 0f
    var nearbyPeers = 0
    for (other in allAlive) {
      if (other.entityKey == impostor.entityKey || !other.alive) continue
      val dx = impostor.x - other.x
      val dz = impostor.z - other.z
      val d = hypot(dx, dz)
      if (d < 14f) {
        herdX += other.x; herdZ += other.z; herdCount++
        if (d < 6f) nearbyPeers++
      }
      val minSpace = species.collisionRadius * 2.5f
      if (d < minSpace && d > 0.01f) {
        sepX += (dx / d) * ((minSpace - d) / minSpace)
        sepZ += (dz / d) * ((minSpace - d) / minSpace)
      }
    }
    if (herdCount > 0) {
      herdX /= herdCount; herdZ /= herdCount
    }

    // Clever human-like panic tell: when stared at closely while grazing/sleeping, abruptly stop and act "normal"!
    if (beingWatched && nervousness > 0.42f && (impostor.action == AnimalAction.GRAZE || impostor.action == AnimalAction.SLEEP)) {
      if (random.nextFloat() < dt * 2.4f) {
        impostor.action = AnimalAction.IDLE
        impostor.actionTime = 0f
        stateTimer = 0.8f + random.nextFloat() * 0.8f
        slipCooldown = minOf(slipCooldown, 1.6f)
      }
    }

    // Observable human-like slip-up! Gives observant hunters exciting, fair clues to hunt!
    if (slipCooldown <= 0f && (beingWatched || distToHunter < 19f || random.nextFloat() < 0.45f)) {
      slipCooldown = (4.2f + random.nextFloat() * 5.0f) * (1f - nervousness * 0.35f).coerceAtLeast(0.45f)
      val roll = random.nextFloat()
      when {
        roll < 0.46f -> {
          // Nervous dash away from hunter or across herd edge trying to blend in
          val awayAngle = atan2(impostor.x - hunter.x, impostor.z - hunter.z) + (random.nextFloat() - 0.5f) * 1.15f
          val dist = 5.5f + random.nextFloat() * 5.0f
          currentTargetX = (impostor.x + sin(awayAngle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          currentTargetZ = (impostor.z + cos(awayAngle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          impostor.action = AnimalAction.RUN
          stateTimer = 1.35f + random.nextFloat() * 1.05f
          impostor.actionTime = 0f
        }
        roll < 0.72f -> {
          // Playful/nervous out-of-sync hop or wing flap!
          impostor.action = AnimalAction.SPECIAL
          impostor.specialTimer = 1.15f
          stateTimer = 1.35f
          impostor.actionTime = 0f
        }
        else -> {
          // Abrupt zigzag walk trying to hide behind the nearest herd cluster
          val targetAngle = atan2(herdX - impostor.x, herdZ - impostor.z) + (random.nextFloat() - 0.5f) * 1.4f
          val dist = 4.2f + random.nextFloat() * 4.5f
          currentTargetX = (impostor.x + sin(targetAngle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          currentTargetZ = (impostor.z + cos(targetAngle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          impostor.action = AnimalAction.WALK
          stateTimer = 1.6f + random.nextFloat() * 1.1f
          impostor.actionTime = 0f
        }
      }
    } else if (stateTimer <= 0f) {
      // Blend in naturally — greedy for grazing points when hunter looks away!
      val r = random.nextFloat()
      when {
        !beingWatched && r < 0.44f -> {
          impostor.action = AnimalAction.GRAZE
          stateTimer = 3.8f + random.nextFloat() * 4.5f
        }
        nearbyPeers == 0 || r < 0.72f -> {
          val poi = if (map.pointsOfInterest.isNotEmpty() && random.nextFloat() < 0.5f) {
            map.pointsOfInterest[random.nextInt(map.pointsOfInterest.size)]
          } else null
          val ax = poi?.first ?: if (herdCount > 0) herdX else 0f
          val az = poi?.second ?: if (herdCount > 0) herdZ else 0f
          val a = random.nextFloat() * 2f * PI.toFloat()
          val d = 1.8f + random.nextFloat() * 5.8f
          currentTargetX = (ax + cos(a) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          currentTargetZ = (az + sin(a) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
          impostor.action = if (impostor.isInWater && species.likesWater) AnimalAction.SWIM else AnimalAction.WALK
          stateTimer = 2.6f + random.nextFloat() * 3.0f
        }
        r < 0.85f -> {
          impostor.action = AnimalAction.REST
          stateTimer = 3.2f + random.nextFloat() * 3.5f
        }
        r < 0.93f -> {
          impostor.action = AnimalAction.IDLE
          stateTimer = 1.6f + random.nextFloat() * 1.8f
        }
        else -> {
          impostor.action = AnimalAction.SLEEP
          stateTimer = 3.5f + random.nextFloat() * 3.5f
        }
      }
      impostor.actionTime = 0f
    }

    var desiredVx = 0f
    var desiredVz = 0f
    when (impostor.action) {
      AnimalAction.WALK, AnimalAction.RUN, AnimalAction.SWIM -> {
        val dx = currentTargetX - impostor.x
        val dz = currentTargetZ - impostor.z
        val dist = hypot(dx, dz)
        if (dist < 0.7f) {
          stateTimer = 0f
        } else {
          val speed = when (impostor.action) {
            AnimalAction.RUN -> species.baseRunSpeed * 0.96f
            AnimalAction.SWIM -> species.baseWalkSpeed * 0.9f
            else -> species.baseWalkSpeed * 0.92f
          }
          var dirX = dx / dist + sepX * 1.1f
          var dirZ = dz / dist + sepZ * 1.1f
          val dl = hypot(dirX, dirZ).coerceAtLeast(1e-4f)
          desiredVx = (dirX / dl) * speed
          desiredVz = (dirZ / dl) * speed
        }
      }
      AnimalAction.SPECIAL -> {
        impostor.specialTimer -= dt
        if (impostor.specialTimer <= 0f) stateTimer = 0f
      }
      else -> {
        if (hypot(sepX, sepZ) > 0.25f) {
          desiredVx = sepX * 0.8f
          desiredVz = sepZ * 0.8f
        }
      }
    }

    val blend = (dt * 6.0f).coerceIn(0f, 1f)
    impostor.vx += (desiredVx - impostor.vx) * blend
    impostor.vz += (desiredVz - impostor.vz) * blend
    if (hypot(impostor.vx, impostor.vz) > 0.14f) {
      impostor.yaw = lerpAngle(impostor.yaw, atan2(impostor.vx, impostor.vz), (dt * 7.2f).coerceIn(0f, 1f))
    }

    val next = map.resolveCollision(impostor.x + impostor.vx * dt, impostor.z + impostor.vz * dt, species.collisionRadius)
    impostor.x = next.first
    impostor.z = next.second
    impostor.isInWater = map.isInWater(impostor.x, impostor.z)
    if (impostor.isInWater && species.likesWater && impostor.action == AnimalAction.WALK) {
      impostor.action = AnimalAction.SWIM
    }
    impostor.y = map.waterSurfaceOrGroundY(impostor.x, impostor.z)
  }
}
