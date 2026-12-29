package com.example.game.ai

import com.example.game.core.AnimalAction
import com.example.game.core.AnimalEntity
import com.example.game.core.AnimalSpecies
import com.example.game.core.GameConfig
import com.example.game.world.HabitatMap
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Individual trait variation per NPC so the herd looks genuinely alive and desynchronized.
 */
data class AnimalNpcPersonality(
  val laziness: Float,      // 0..1 higher = more resting/sleeping
  val curiosity: Float,     // 0..1 higher = wanders slightly further to explore
  val sociability: Float,   // 0..1 higher = prefers sticking close to herd mates
  val skittishness: Float,  // 0..1 higher = reacts more strongly to distant gunshots
  val actionTempo: Float,   // 0.7..1.4 multiplier on state duration
  val quirkiness: Float,    // 0..1 rare individual oddball moments (allows genuine hunter mistakes!)
)

class AnimalNpcAI(private val random: Random) {

  fun createPersonality(): AnimalNpcPersonality = AnimalNpcPersonality(
    laziness = 0.18f + random.nextFloat() * 0.65f,
    curiosity = 0.18f + random.nextFloat() * 0.72f,
    sociability = 0.35f + random.nextFloat() * 0.60f,
    skittishness = 0.25f + random.nextFloat() * 0.68f,
    actionTempo = 0.72f + random.nextFloat() * 0.65f,
    quirkiness = random.nextFloat() * random.nextFloat(), // skewed low: most NPCs are calm, a few slightly quirky!
  )

  fun notifyGunshot(animals: List<AnimalEntity>, shotX: Float, shotZ: Float) {
    for (a in animals) {
      if (!a.alive || a.isPlayerControlled) continue
      val p = a.npcPersonality ?: continue
      val dist = hypot(a.x - shotX, a.z - shotZ)
      if (dist < 28f && random.nextFloat() < 0.38f + p.skittishness * 0.45f) {
        a.panicTimer = (1.6f + random.nextFloat() * 2.2f) * (0.6f + p.skittishness * 0.6f)
        // Flee roughly away from shot with random spread
        val away = atan2(a.x - shotX, a.z - shotZ) + (random.nextFloat() - 0.5f) * 1.1f
        val d = 5f + random.nextFloat() * 7f
        a.npcTargetX = (a.x + sin(away) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3f, GameConfig.PLAYABLE_RADIUS - 3f)
        a.npcTargetZ = (a.z + cos(away) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3f, GameConfig.PLAYABLE_RADIUS - 3f)
        a.action = AnimalAction.RUN
        a.actionTime = 0f
        a.npcStateTimer = a.panicTimer
      }
    }
  }

  fun updateNpc(
    npc: AnimalEntity,
    allAlive: List<AnimalEntity>,
    species: AnimalSpecies,
    map: HabitatMap,
    dt: Float,
    hunterX: Float = 999f,
    hunterZ: Float = 999f,
  ) {
    val p = npc.npcPersonality ?: createPersonality().also { npc.npcPersonality = it }

    // Update panic timer if startled by a gunshot
    if (npc.panicTimer > 0f) {
      npc.panicTimer = (npc.panicTimer - dt).coerceAtLeast(0f)
    }

    npc.npcStateTimer -= dt
    npc.actionTime += dt

    // Compute local herd centroid, alignment velocity & separation (full boids flocking!)
    var herdX = 0f; var herdZ = 0f; var herdCount = 0
    var alignVx = 0f; var alignVz = 0f; var alignCount = 0
    var sepX = 0f; var sepZ = 0f
    var closestDist = 999f
    var closestPeer: AnimalEntity? = null
    for (other in allAlive) {
      if (other.entityKey == npc.entityKey || !other.alive) continue
      val dx = npc.x - other.x
      val dz = npc.z - other.z
      val d = hypot(dx, dz)
      if (d < closestDist) {
        closestDist = d
        closestPeer = other
      }
      if (d < 13f) {
        herdX += other.x
        herdZ += other.z
        herdCount++
        if (hypot(other.vx, other.vz) > 0.25f) {
          alignVx += other.vx
          alignVz += other.vz
          alignCount++
        }
      }
      val minSpace = species.collisionRadius * 2.55f
      if (d < minSpace && d > 0.001f) {
        val push = (minSpace - d) / minSpace
        sepX += (dx / d) * push
        sepZ += (dz / d) * push
      }
    }
    if (herdCount > 0) {
      herdX /= herdCount
      herdZ /= herdCount
    }
    if (alignCount > 0) {
      alignVx /= alignCount
      alignVz /= alignCount
    }

    // Sympathetic herd ripple: if a nearby peer is running hard and NPC is calm, occasionally trot along!
    val distHunter = hypot(npc.x - hunterX, npc.z - hunterZ)
    var runningPeer: AnimalEntity? = null
    for (other in allAlive) {
      if (other.entityKey != npc.entityKey && other.action == AnimalAction.RUN && hypot(npc.x - other.x, npc.z - other.z) < 7.5f) {
        runningPeer = other
        break
      }
    }
    if (runningPeer != null && npc.panicTimer <= 0f && npc.action != AnimalAction.RUN && random.nextFloat() < dt * 0.45f * p.skittishness) {
      npc.panicTimer = 1.4f + random.nextFloat() * 1.4f
      val outAngle = atan2(runningPeer.vx, runningPeer.vz) + (random.nextFloat() - 0.5f) * 0.7f
      npc.npcTargetX = (npc.x + sin(outAngle) * 7f).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
      npc.npcTargetZ = (npc.z + cos(outAngle) * 7f).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
      npc.action = AnimalAction.WALK
      npc.npcStateTimer = npc.panicTimer + 0.8f
      npc.actionTime = 0f
    }

    // Subtle natural awareness: if hunter walks right next to a calm standing NPC, glance toward hunter
    if (distHunter < 6.5f && npc.action == AnimalAction.IDLE && random.nextFloat() < dt * 2.2f) {
      val lookToHunter = atan2(hunterX - npc.x, hunterZ - npc.z)
      npc.yaw = lerpAngle(npc.yaw, lookToHunter, (dt * 3.8f).coerceIn(0f, 1f))
    }

    // Decide next behavior naturally when current timer finishes
    if (npc.npcStateTimer <= 0f) {
      chooseNextAction(npc, p, species, map, herdX, herdZ, herdCount, closestPeer, closestDist)
    }

    // Execute movement for current action
    var desiredVx = 0f
    var desiredVz = 0f
    when (npc.action) {
      AnimalAction.WALK, AnimalAction.RUN, AnimalAction.SWIM -> {
        val dx = npc.npcTargetX - npc.x
        val dz = npc.npcTargetZ - npc.z
        val dist = hypot(dx, dz)
        if (dist < 0.75f && npc.panicTimer <= 0f) {
          npc.npcStateTimer = 0f // pick calm arrival behavior next frame
        } else if (dist > 0.05f) {
          val speed = when (npc.action) {
            AnimalAction.RUN -> species.baseRunSpeed * 0.88f
            AnimalAction.SWIM -> species.baseWalkSpeed * 0.85f
            else -> species.baseWalkSpeed * 0.84f
          }
          var dirX = dx / dist + sepX * 1.15f + alignVx * 0.16f
          var dirZ = dz / dist + sepZ * 1.15f + alignVz * 0.16f
          val dirLen = hypot(dirX, dirZ).coerceAtLeast(1e-4f)
          dirX /= dirLen; dirZ /= dirLen
          desiredVx = dirX * speed
          desiredVz = dirZ * speed
        }
      }
      AnimalAction.SPECIAL -> {
        if (npc.specialTimer <= 0f) {
          npc.specialTimer = 1.15f
        } else {
          npc.specialTimer -= dt
          if (npc.specialTimer <= 0f) {
            npc.npcStateTimer = 0f
          }
        }
      }
      else -> {
        // Gentle separation drift so animals don't stack inside each other while grazing
        if (hypot(sepX, sepZ) > 0.25f) {
          desiredVx = sepX * 0.9f
          desiredVz = sepZ * 0.9f
        }
      }
    }

    // Smooth steering velocity interpolation
    val blend = (dt * 4.5f).coerceIn(0f, 1f)
    npc.vx += (desiredVx - npc.vx) * blend
    npc.vz += (desiredVz - npc.vz) * blend

    val speedNow = hypot(npc.vx, npc.vz)
    if (speedNow > 0.14f) {
      val targetYaw = atan2(npc.vx, npc.vz)
      npc.yaw = lerpAngle(npc.yaw, targetYaw, (dt * 5.2f).coerceIn(0f, 1f))
    }

    val nextPos = map.resolveCollision(npc.x + npc.vx * dt, npc.z + npc.vz * dt, species.collisionRadius)
    npc.x = nextPos.first
    npc.z = nextPos.second

    val inWater = map.isInWater(npc.x, npc.z)
    npc.isInWater = inWater
    if (inWater && species.likesWater && npc.action == AnimalAction.WALK) {
      npc.action = AnimalAction.SWIM
    } else if (!inWater && npc.action == AnimalAction.SWIM) {
      npc.action = AnimalAction.WALK
    }
    npc.y = map.waterSurfaceOrGroundY(npc.x, npc.z)
  }

  private fun chooseNextAction(
    npc: AnimalEntity,
    p: AnimalNpcPersonality,
    species: AnimalSpecies,
    map: HabitatMap,
    herdX: Float,
    herdZ: Float,
    herdCount: Int,
    closestPeer: AnimalEntity?,
    closestDist: Float,
  ) {
    // Check if isolated from group — sociable NPCs naturally walk back toward friends
    val tooFar = herdCount == 0 || (closestDist > 9.5f && p.sociability > 0.4f)
    val roll = random.nextFloat()

    // Rare quirky oddball moment (occasional solo dash/hop makes hunter genuinely fallible!)
    val doQuirk = p.quirkiness > 0.55f && roll < 0.08f

    if (doQuirk) {
      if (random.nextFloat() < 0.55f) {
        pickRandomWalkTarget(npc, p, species, map, herdX, herdZ, herdCount, isRun = true)
        npc.action = AnimalAction.RUN
        npc.npcStateTimer = 1.6f + random.nextFloat() * 1.4f
      } else {
        npc.action = AnimalAction.SPECIAL
        npc.specialTimer = 1.1f
        npc.npcStateTimer = 1.3f
      }
      npc.actionTime = 0f
      return
    }

    if (tooFar && random.nextFloat() < 0.72f) {
      val tx = if (herdCount > 0) herdX else (random.nextFloat() - 0.5f) * 14f
      val tz = if (herdCount > 0) herdZ else (random.nextFloat() - 0.5f) * 14f
      npc.npcTargetX = tx + (random.nextFloat() - 0.5f) * 5f
      npc.npcTargetZ = tz + (random.nextFloat() - 0.5f) * 5f
      npc.action = if (npc.isInWater && species.likesWater) AnimalAction.SWIM else AnimalAction.WALK
      npc.npcStateTimer = (3.5f + random.nextFloat() * 3.0f) * p.actionTempo
      npc.actionTime = 0f
      return
    }

    // Mimic peer gently sometimes so herds feel loosely coherent (but NOT synchronized!)
    if (closestPeer != null && closestDist < 6.5f && random.nextFloat() < 0.24f) {
      npc.action = when (closestPeer.action) {
        AnimalAction.GRAZE -> AnimalAction.GRAZE
        AnimalAction.REST -> AnimalAction.REST
        else -> AnimalAction.IDLE
      }
      npc.npcStateTimer = (3.2f + random.nextFloat() * 3.8f) * p.actionTempo
      npc.actionTime = 0f
      return
    }

    // Natural weighted distribution per species (balanced so grazing stays excitingly risky!)
    val grazeWeight = 0.21f
    val walkWeight = 0.34f + p.curiosity * 0.15f
    val restWeight = 0.15f + p.laziness * 0.14f
    val sleepWeight = 0.07f + p.laziness * 0.09f
    val specialWeight = 0.08f
    val idleWeight = 0.15f
    val total = grazeWeight + walkWeight + restWeight + sleepWeight + specialWeight + idleWeight
    var r = random.nextFloat() * total

    when {
      r < grazeWeight -> {
        npc.action = AnimalAction.GRAZE
        npc.npcStateTimer = (4.2f + random.nextFloat() * 5.2f) * p.actionTempo
      }
      r < grazeWeight + walkWeight -> {
        pickRandomWalkTarget(npc, p, species, map, herdX, herdZ, herdCount, isRun = false)
        npc.action = if (npc.isInWater && species.likesWater) AnimalAction.SWIM else AnimalAction.WALK
        npc.npcStateTimer = (3.0f + random.nextFloat() * 4.0f) * p.actionTempo
      }
      r < grazeWeight + walkWeight + restWeight -> {
        npc.action = AnimalAction.REST
        npc.npcStateTimer = (4.5f + random.nextFloat() * 5.0f) * p.actionTempo
      }
      r < grazeWeight + walkWeight + restWeight + sleepWeight -> {
        npc.action = AnimalAction.SLEEP
        npc.npcStateTimer = (5.0f + random.nextFloat() * 6.0f) * p.actionTempo
      }
      r < grazeWeight + walkWeight + restWeight + sleepWeight + specialWeight -> {
        npc.action = AnimalAction.SPECIAL
        npc.specialTimer = 1.1f
        npc.npcStateTimer = 1.35f
      }
      else -> {
        npc.action = AnimalAction.IDLE
        npc.npcStateTimer = (2.4f + random.nextFloat() * 3.0f) * p.actionTempo
      }
    }
    npc.actionTime = 0f
  }

  private fun pickRandomWalkTarget(
    npc: AnimalEntity,
    p: AnimalNpcPersonality,
    species: AnimalSpecies,
    map: HabitatMap,
    herdX: Float,
    herdZ: Float,
    herdCount: Int,
    isRun: Boolean,
  ) {
    // Ducks love gently meandering toward/across the pond
    if (species.likesWater && map.config.hasWater && random.nextFloat() < 0.58f) {
      val a = random.nextFloat() * 6.28f
      val r = 0.2f + random.nextFloat() * 0.92f
      npc.npcTargetX = map.config.pondCenterX + cos(a) * map.config.pondRadiusX * r
      npc.npcTargetZ = map.config.pondCenterZ + sin(a) * map.config.pondRadiusZ * r
      return
    }
    // Habitat-aware Points of Interest! Animals gather naturally near hay, troughs, coop, rocks & clearings.
    if (map.pointsOfInterest.isNotEmpty() && !isRun && random.nextFloat() < 0.48f) {
      val poi = map.pointsOfInterest[random.nextInt(map.pointsOfInterest.size)]
      val a = random.nextFloat() * 6.28f
      val d = 1.6f + random.nextFloat() * 4.4f
      npc.npcTargetX = (poi.first + cos(a) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
      npc.npcTargetZ = (poi.second + sin(a) * d).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
      return
    }
    val anchorX = if (herdCount > 0 && random.nextFloat() < p.sociability) herdX else npc.x
    val anchorZ = if (herdCount > 0 && random.nextFloat() < p.sociability) herdZ else npc.z
    val spread = (if (isRun) 11f else 7.5f) + p.curiosity * 5.5f
    val angle = random.nextFloat() * 2f * PI.toFloat()
    val dist = 2.8f + random.nextFloat() * spread
    val tx = (anchorX + cos(angle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
    val tz = (anchorZ + sin(angle) * dist).coerceIn(-GameConfig.PLAYABLE_RADIUS + 3.5f, GameConfig.PLAYABLE_RADIUS - 3.5f)
    npc.npcTargetX = tx
    npc.npcTargetZ = tz
  }
}

fun lerpAngle(from: Float, to: Float, t: Float): Float {
  var diff = to - from
  while (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
  while (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
  return from + diff * t
}
