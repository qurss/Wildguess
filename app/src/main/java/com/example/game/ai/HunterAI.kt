package com.example.game.ai

import com.example.game.core.AnimalAction
import com.example.game.core.GameConfig
import com.example.game.core.HunterEntity
import com.example.game.core.HunterState
import com.example.game.core.Vec3
import com.example.game.world.HabitatMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Per-animal memory maintained internally by the Hunter AI, indexed ONLY by opaque entityKey.
 */
data class HunterAnimalMemory(
  var suspicion: Float = 0f,
  var lastSeenTime: Float = 0f,
  var lastYaw: Float = 0f,
  var lastAction: AnimalAction = AnimalAction.IDLE,
  var actionChangesRecent: Float = 0f,
  var erraticTurnsRecent: Float = 0f,
  var anomalyObservations: Int = 0,
  var calmObservations: Int = 0,
  var lastX: Float = 0f,
  var lastZ: Float = 0f,
  var timesInspected: Int = 0,
)

data class HunterShotRequest(
  val muzzlePos: Vec3,
  val direction: Vec3,
  val aimedEntityKey: Int,
)

/**
 * Fully autonomous Utility-AI + State-Machine Hunter.
 *
 * FAIRNESS GUARANTEE:
 * Only ever receives [ObservableAnimalSnapshot] objects. Has zero access to player identity,
 * player coordinates outside FOV/LOS, player inputs, or hidden flags.
 */
class HunterAI(private val random: Random) {
  private val memory = mutableMapOf<Int, HunterAnimalMemory>()
  private var elapsed = 0f
  private var currentSuspicionThreshold = 1.0f
  private var observedFocusKey: Int? = null
  private var vantageShiftTimer = 0f

  fun reset(map: HabitatMap, hunter: HunterEntity) {
    memory.clear()
    elapsed = 0f
    currentSuspicionThreshold = 0.90f + random.nextFloat() * 0.28f
    observedFocusKey = null
    vantageShiftTimer = 0f
    pickPatrolWaypoint(hunter, map)
  }

  /** Remove memory entry once an animal is no longer in the arena. */
  fun forgetAnimal(entityKey: Int) {
    memory.remove(entityKey)
    if (observedFocusKey == entityKey) observedFocusKey = null
  }

  /**
   * Read-only diagnostic accessor for unit tests (verifies impartiality & suspicion mechanics).
   */
  fun getSuspicion(entityKey: Int): Float = memory[entityKey]?.suspicion ?: 0f

  /**
   * Main simulation step. Returns a [HunterShotRequest] when the hunter pulls the trigger.
   */
  fun update(
    hunter: HunterEntity,
    animals: List<ObservableAnimalSnapshot>,
    map: HabitatMap,
    walkSpeedMax: Float,
    runSpeedMax: Float,
    dt: Float,
  ): HunterShotRequest? {
    elapsed += dt
    hunter.stateTimer += dt
    if (hunter.recoilTimer > 0f) hunter.recoilTimer = (hunter.recoilTimer - dt).coerceAtLeast(0f)
    if (hunter.muzzleFlashTimer > 0f) hunter.muzzleFlashTimer = (hunter.muzzleFlashTimer - dt).coerceAtLeast(0f)

    // 1. Perception pass: observe visible animals strictly through FOV + distance + LOS
    val halfFov = when (hunter.state) {
      HunterState.AIM, HunterState.STALK -> GameConfig.HUNTER_FOCUS_HALF_FOV_RAD
      else -> GameConfig.HUNTER_PATROL_HALF_FOV_RAD
    }
    val visible = ArrayList<ObservableAnimalSnapshot>(animals.size)
    for (a in animals) {
      val dx = a.x - hunter.x
      val dz = a.z - hunter.z
      val dist = hypot(dx, dz)
      if (dist > GameConfig.HUNTER_VIEW_DISTANCE) continue
      val angleTo = atan2(dx, dz)
      val angleDiff = abs(normalizeAngle(angleTo - (hunter.yaw + hunter.lookYawOffset)))
      val inFov = angleDiff <= halfFov || dist < GameConfig.HUNTER_CLOSE_SENSE_DISTANCE
      if (!inFov) continue
      if (!map.hasLineOfSight(hunter.x, hunter.z, a.x, a.z)) continue
      visible.add(a)
    }

    // 2. Group behavior & anomaly evaluation (same rules for EVERY visible animal!)
    val groupStats = computeGroupStats(animals)
    evaluateVisibleAnimals(hunter, visible, groupStats, walkSpeedMax, runSpeedMax, dt)

    // Natural gentle memory decay for animals currently calm or out of sight
    for ((_, mem) in memory) {
      val unseenFor = elapsed - mem.lastSeenTime
      if (unseenFor > 1.0f) {
        mem.suspicion = (mem.suspicion - dt * 0.035f).coerceAtLeast(0f)
      }
      mem.actionChangesRecent = (mem.actionChangesRecent - dt * 0.35f).coerceAtLeast(0f)
      mem.erraticTurnsRecent = (mem.erraticTurnsRecent - dt * 0.65f).coerceAtLeast(0f)
    }

    // Find most suspicious currently visible animal
    var topSuspect: ObservableAnimalSnapshot? = null
    var topSus = 0f
    for (a in visible) {
      val s = memory[a.entityKey]?.suspicion ?: 0f
      if (s > topSus) {
        topSus = s
        topSuspect = a
      }
    }

    // Smooth diegetic alert level so players can visually read the hunter's focus
    val targetAlert = when (hunter.state) {
      HunterState.AIM, HunterState.FIRE -> 1.0f
      HunterState.STALK -> (0.58f + topSus * 0.25f).coerceIn(0.55f, 0.90f)
      HunterState.OBSERVE -> (0.20f + topSus * 0.42f).coerceIn(0.18f, 0.68f)
      HunterState.APPROACH_GROUP -> (0.14f + topSus * 0.25f).coerceIn(0.12f, 0.42f)
      else -> (topSus * 0.22f).coerceIn(0f, 0.25f)
    }
    hunter.alertLevel += (targetAlert - hunter.alertLevel) * (dt * 4.5f).coerceIn(0f, 1f)

    // 3. Utility-driven state machine
    var shotRequest: HunterShotRequest? = null
    var desiredVx = 0f
    var desiredVz = 0f
    var targetLookYaw = hunter.yaw

    when (hunter.state) {
      HunterState.PATROL -> {
        hunter.aimProgress = (hunter.aimProgress - dt * 2.5f).coerceAtLeast(0f)
        // Gently scan head left/right while walking
        hunter.lookYawOffset = sin(elapsed * 0.85f) * 0.38f

        val dx = hunter.patrolX - hunter.x
        val dz = hunter.patrolZ - hunter.z
        val dist = hypot(dx, dz)
        if (dist < 1.8f || hunter.stateTimer > 12f) {
          pickPatrolWaypoint(hunter, map)
          hunter.stateTimer = 0f
        } else {
          desiredVx = (dx / dist) * GameConfig.HUNTER_PATROL_SPEED
          desiredVz = (dz / dist) * GameConfig.HUNTER_PATROL_SPEED
          targetLookYaw = atan2(dx, dz)
        }

        // Utility transition: investigate suspicious visible animal (grazers spike quickly!)
        val canEngage = elapsed - hunter.lastShotTime > GameConfig.HUNTER_MIN_SHOT_COOLDOWN
        if (canEngage && topSuspect != null && topSus > 0.34f) {
          hunter.targetEntityKey = topSuspect.entityKey
          hunter.targetWorldX = topSuspect.x
          hunter.targetWorldZ = topSuspect.z
          hunter.state = HunterState.STALK
          hunter.stateTimer = 0f
        } else if (visible.size >= 2 && hunter.stateTimer > 3.2f && random.nextFloat() < dt * 0.55f) {
          hunter.state = HunterState.APPROACH_GROUP
          hunter.stateTimer = 0f
          observedFocusKey = visible[random.nextInt(visible.size)].entityKey
        }
      }

      HunterState.APPROACH_GROUP -> {
        hunter.aimProgress = (hunter.aimProgress - dt * 2.5f).coerceAtLeast(0f)
        hunter.lookYawOffset = sin(elapsed * 0.9f) * 0.28f

        val cx = groupStats.centerX
        val cz = groupStats.centerZ
        val dx = cx - hunter.x
        val dz = cz - hunter.z
        val dist = hypot(dx, dz)

        if (dist < 10.5f || hunter.stateTimer > 9f) {
          hunter.state = HunterState.OBSERVE
          hunter.stateTimer = 0f
          vantageShiftTimer = 3.5f + random.nextFloat() * 4.5f
        } else {
          desiredVx = (dx / dist) * GameConfig.HUNTER_APPROACH_SPEED
          desiredVz = (dz / dist) * GameConfig.HUNTER_APPROACH_SPEED
          targetLookYaw = atan2(dx, dz)
        }

        if (elapsed - hunter.lastShotTime > GameConfig.HUNTER_MIN_SHOT_COOLDOWN && topSuspect != null && topSus > 0.50f) {
          hunter.targetEntityKey = topSuspect.entityKey
          hunter.state = HunterState.STALK
          hunter.stateTimer = 0f
        }
      }

      HunterState.OBSERVE -> {
        hunter.aimProgress = (hunter.aimProgress - dt * 2.2f).coerceAtLeast(0f)
        vantageShiftTimer -= dt

        // Pick a visible animal to study calmly, switching gazes naturally
        val focus = visible.firstOrNull { it.entityKey == observedFocusKey }
          ?: visible.randomOrNull(random)?.also {
            observedFocusKey = it.entityKey
            memory.getOrPut(it.entityKey) { HunterAnimalMemory() }.timesInspected++
          }

        if (focus != null) {
          targetLookYaw = atan2(focus.x - hunter.x, focus.z - hunter.z)
          hunter.lookYawOffset = sin(elapsed * 1.1f) * 0.14f
        } else {
          hunter.lookYawOffset = sin(elapsed * 1.2f) * 0.55f
        }

        // Occasionally reposition slightly sideways for a better view
        if (vantageShiftTimer <= 0f) {
          vantageShiftTimer = 4.0f + random.nextFloat() * 4.0f
          if (visible.isNotEmpty() && random.nextFloat() < 0.7f) {
            observedFocusKey = visible[random.nextInt(visible.size)].entityKey
          }
          pickVantageNearGroup(hunter, groupStats.centerX, groupStats.centerZ, map)
        }
        val pdx = hunter.patrolX - hunter.x
        val pdz = hunter.patrolZ - hunter.z
        val pdist = hypot(pdx, pdz)
        if (pdist > 1.8f && hunter.stateTimer > 1.8f) {
          desiredVx = (pdx / pdist) * (GameConfig.HUNTER_PATROL_SPEED * 0.65f)
          desiredVz = (pdz / pdist) * (GameConfig.HUNTER_PATROL_SPEED * 0.65f)
        }

        // Ready to stalk/aim if suspicion builds sufficiently
        val canShoot = elapsed - hunter.lastShotTime > GameConfig.HUNTER_MIN_SHOT_COOLDOWN
        if (canShoot && topSuspect != null && topSus >= currentSuspicionThreshold * 0.85f) {
          hunter.targetEntityKey = topSuspect.entityKey
          hunter.state = if (topSus >= currentSuspicionThreshold && hypot(topSuspect.x - hunter.x, topSuspect.z - hunter.z) < 23f) {
            HunterState.AIM
          } else {
            HunterState.STALK
          }
          hunter.stateTimer = 0f
        } else if (hunter.stateTimer > 13f + random.nextFloat() * 7f || visible.isEmpty() && hunter.stateTimer > 3.5f) {
          pickPatrolWaypoint(hunter, map)
          hunter.state = HunterState.PATROL
          hunter.stateTimer = 0f
        }
      }

      HunterState.STALK -> {
        hunter.aimProgress = (hunter.aimProgress + dt * 0.9f).coerceAtMost(0.45f)
        hunter.lookYawOffset = 0f

        val target = visible.firstOrNull { it.entityKey == hunter.targetEntityKey }
        if (target == null) {
          // Lost visual: head toward last known position briefly, then return to patrol
          val dx = hunter.targetWorldX - hunter.x
          val dz = hunter.targetWorldZ - hunter.z
          val d = hypot(dx, dz)
          if (d < 2f || hunter.stateTimer > 4.5f) {
            hunter.state = HunterState.OBSERVE
            hunter.stateTimer = 0f
          } else {
            desiredVx = (dx / d) * GameConfig.HUNTER_STALK_SPEED
            desiredVz = (dz / d) * GameConfig.HUNTER_STALK_SPEED
            targetLookYaw = atan2(dx, dz)
          }
        } else {
          hunter.targetWorldX = target.x
          hunter.targetWorldZ = target.z
          val dx = target.x - hunter.x
          val dz = target.z - hunter.z
          val dist = hypot(dx, dz)
          targetLookYaw = atan2(dx, dz)

          val mem = memory[target.entityKey]
          val sus = mem?.suspicion ?: 0f
          if (sus < 0.30f && hunter.stateTimer > 3.5f) {
            // Animal calmed down & blended back in! Hunter loses suspicion.
            hunter.state = HunterState.OBSERVE
            hunter.stateTimer = 0f
          } else if (dist > 14f) {
            desiredVx = (dx / dist) * GameConfig.HUNTER_STALK_SPEED
            desiredVz = (dz / dist) * GameConfig.HUNTER_STALK_SPEED
          } else if (dist < 6.5f) {
            desiredVx = -(dx / dist) * (GameConfig.HUNTER_STALK_SPEED * 0.45f)
            desiredVz = -(dz / dist) * (GameConfig.HUNTER_STALK_SPEED * 0.45f)
          }

          val canShoot = elapsed - hunter.lastShotTime > GameConfig.HUNTER_MIN_SHOT_COOLDOWN
          if (canShoot && sus >= currentSuspicionThreshold && dist < 24f && map.hasLineOfSight(hunter.x, hunter.z, target.x, target.z)) {
            hunter.state = HunterState.AIM
            hunter.stateTimer = 0f
          } else if (hunter.stateTimer > 11f) {
            hunter.state = HunterState.OBSERVE
            hunter.stateTimer = 0f
          }
        }
      }

      HunterState.AIM -> {
        hunter.lookYawOffset = 0f
        val target = visible.firstOrNull { it.entityKey == hunter.targetEntityKey }
        if (target == null || !map.hasLineOfSight(hunter.x, hunter.z, target.x, target.z)) {
          hunter.state = HunterState.OBSERVE
          hunter.stateTimer = 0f
        } else {
          hunter.targetWorldX = target.x
          hunter.targetWorldZ = target.z
          targetLookYaw = atan2(target.x - hunter.x, target.z - hunter.z)
          hunter.aimProgress = (hunter.stateTimer / GameConfig.HUNTER_AIM_DURATION).coerceIn(0f, 1f)
          val aimTargetY = target.y + 0.55f
          val muzzleY = hunter.y + 1.38f
          val horizDist = hypot(target.x - hunter.x, target.z - hunter.z).coerceAtLeast(0.5f)
          hunter.aimPitch = atan2(muzzleY - aimTargetY, horizDist)

          if (hunter.stateTimer >= GameConfig.HUNTER_AIM_DURATION) {
            hunter.state = HunterState.FIRE
            hunter.stateTimer = 0f
          }
        }
      }

      HunterState.FIRE -> {
        val target = animals.firstOrNull { it.entityKey == hunter.targetEntityKey }
        if (target != null && map.hasLineOfSight(hunter.x, hunter.z, target.x, target.z)) {
          val muzzleY = hunter.y + 1.36f
          val fwdX = sin(hunter.yaw)
          val fwdZ = cos(hunter.yaw)
          val muzzlePos = Vec3(hunter.x + fwdX * 0.95f, muzzleY, hunter.z + fwdZ * 0.95f)
          val aimPos = Vec3(target.x, target.y + 0.55f, target.z)
          val rawDir = (aimPos - muzzlePos).normalized()
          // Realistic slight human aiming inaccuracy (never omniscient perfection!)
          val spread = 0.045f
          val dir = Vec3(
            rawDir.x + (random.nextFloat() - 0.5f) * spread,
            rawDir.y + (random.nextFloat() - 0.5f) * spread * 0.5f,
            rawDir.z + (random.nextFloat() - 0.5f) * spread,
          ).normalized()
          shotRequest = HunterShotRequest(muzzlePos, dir, target.entityKey)
          hunter.lastShotTime = elapsed
          hunter.shotsFired++
          hunter.recoilTimer = 0.35f
          hunter.muzzleFlashTimer = 0.14f
          // Lower memory suspicion on shot animal & pick fresh organic threshold for next round decision
          memory[target.entityKey]?.suspicion = 0f
          currentSuspicionThreshold = 0.88f + random.nextFloat() * 0.32f
        }
        hunter.state = HunterState.COOLDOWN
        hunter.stateTimer = 0f
      }

      HunterState.COOLDOWN -> {
        hunter.aimProgress = (hunter.aimProgress - dt * 1.4f).coerceAtLeast(0f)
        hunter.lookYawOffset = sin(elapsed * 1.5f) * 0.3f
        if (hunter.stateTimer >= GameConfig.HUNTER_COOLDOWN_DURATION) {
          pickPatrolWaypoint(hunter, map)
          hunter.state = HunterState.PATROL
          hunter.stateTimer = 0f
        }
      }
    }

    // Smooth hunter velocity, turning & collision resolution
    val vBlend = (dt * 6f).coerceIn(0f, 1f)
    hunter.vx += (desiredVx - hunter.vx) * vBlend
    hunter.vz += (desiredVz - hunter.vz) * vBlend
    val speed = hypot(hunter.vx, hunter.vz)
    if (speed > 0.06f) {
      hunter.walkPhase += speed * dt * 2.9f
    }
    hunter.yaw = lerpAngle(hunter.yaw, targetLookYaw, (dt * 4.2f).coerceIn(0f, 1f))
    val resolved = map.resolveCollision(hunter.x + hunter.vx * dt, hunter.z + hunter.vz * dt, 0.58f)
    hunter.x = resolved.first
    hunter.z = resolved.second
    hunter.y = map.terrainHeight(hunter.x, hunter.z)

    return shotRequest
  }

  private data class GroupStats(
    val centerX: Float,
    val centerZ: Float,
    val dominantAction: AnimalAction,
    val runningFraction: Float,
    val actionCounts: Map<AnimalAction, Int>,
  )

  private fun computeGroupStats(animals: List<ObservableAnimalSnapshot>): GroupStats {
    if (animals.isEmpty()) return GroupStats(0f, 0f, AnimalAction.IDLE, 0f, emptyMap())
    var sx = 0f; var sz = 0f; var runCount = 0
    val counts = mutableMapOf<AnimalAction, Int>()
    for (a in animals) {
      sx += a.x; sz += a.z
      if (a.action == AnimalAction.RUN) runCount++
      counts[a.action] = (counts[a.action] ?: 0) + 1
    }
    val dom = counts.maxByOrNull { it.value }?.key ?: AnimalAction.IDLE
    return GroupStats(
      centerX = sx / animals.size,
      centerZ = sz / animals.size,
      dominantAction = dom,
      runningFraction = runCount.toFloat() / animals.size,
      actionCounts = counts,
    )
  }

  private fun evaluateVisibleAnimals(
    hunter: HunterEntity,
    visible: List<ObservableAnimalSnapshot>,
    groupStats: GroupStats,
    walkSpeedMax: Float,
    runSpeedMax: Float,
    dt: Float,
  ) {
    for (a in visible) {
      val mem = memory.getOrPut(a.entityKey) {
        HunterAnimalMemory(lastYaw = a.yaw, lastAction = a.action, lastX = a.x, lastZ = a.z)
      }
      val distToHunter = hypot(a.x - hunter.x, a.z - hunter.z)
      val clarity = (1f - (distToHunter / GameConfig.HUNTER_VIEW_DISTANCE)).coerceIn(0.2f, 1.0f)

      // Track recent action flips & rapid spinning/zigzagging
      if (a.action != mem.lastAction) {
        mem.actionChangesRecent += 1.0f
        mem.lastAction = a.action
      }
      val yawDelta = abs(normalizeAngle(a.yaw - mem.lastYaw))
      if (yawDelta > 1.9f * dt && a.speed > 0.35f) {
        mem.erraticTurnsRecent += yawDelta * 0.45f
      }
      mem.lastYaw = a.yaw
      mem.lastX = a.x
      mem.lastZ = a.z
      mem.lastSeenTime = elapsed

      // Compute nearest-neighbor distance (is this animal isolated?)
      var nearestNeighbor = 999f
      for (other in visible) {
        if (other.entityKey == a.entityKey) continue
        val d = hypot(a.x - other.x, a.z - other.z)
        if (d < nearestNeighbor) nearestNeighbor = d
      }

      // Compute observable anomaly rate (strictly symmetric across ALL animals!)
      var anomalyRate = 0f

      // 0. DIRECT GRAZING SUSPICION (high-risk, high-reward loop: strictly symmetric for ALL animals!)
      if (a.action == AnimalAction.GRAZE) {
        val durBonus = (a.actionDuration / 8f).coerceIn(0f, 1f) *
          (GameConfig.HUNTER_GRAZE_SUSPICION_MAX - GameConfig.HUNTER_GRAZE_SUSPICION_BASE)
        anomalyRate += GameConfig.HUNTER_GRAZE_SUSPICION_BASE + durBonus
      }

      // 1. Running while the herd is calm stands out strongly
      val isFast = a.action == AnimalAction.RUN || a.speed > walkSpeedMax * 1.18f
      if (isFast && groupStats.runningFraction < 0.25f) {
        anomalyRate += 0.28f + 0.14f * ((a.speed - walkSpeedMax) / (runSpeedMax - walkSpeedMax + 0.1f)).coerceIn(0f, 1f)
      }

      // 2. Isolation away from the herd
      if (visible.size >= 3 && nearestNeighbor > 9.0f) {
        anomalyRate += ((nearestNeighbor - 9.0f) / 14f).coerceIn(0f, 0.20f)
      }

      // 3. Unusual special animation (hopping/bucking/flapping/bounding) stands out gently
      if (a.action == AnimalAction.SPECIAL) {
        anomalyRate += 0.15f
      }

      // 4. Rapid action switching ("fidgeting")
      if (mem.actionChangesRecent > 2.6f) {
        anomalyRate += 0.18f
      }

      // 5. Erratic rapid spinning / sharp zigzag steering
      if (mem.erraticTurnsRecent > 1.6f) {
        anomalyRate += 0.22f
      }

      // 6. Contrasting action vs peers (mildly suspicious only if clearly lone oddity)
      val peersDoingSame = (groupStats.actionCounts[a.action] ?: 1) - 1
      if (visible.size >= 5 && peersDoingSame == 0 && a.action != AnimalAction.IDLE) {
        anomalyRate += 0.04f
      }

      // 7. Sprinting straight toward the hunter looks very suspicious
      if (a.speed > walkSpeedMax * 1.08f && distToHunter < 14f) {
        val toHunterX = (hunter.x - a.x) / distToHunter.coerceAtLeast(0.1f)
        val toHunterZ = (hunter.z - a.z) / distToHunter.coerceAtLeast(0.1f)
        val headingDot = sin(a.yaw) * toHunterX + cos(a.yaw) * toHunterZ
        if (headingDot > 0.72f) anomalyRate += 0.16f
      }

      // Apply suspicion or calm blending recovery (REST and SLEEP actively calm hunter suspicion faster!)
      if (anomalyRate > 0.02f) {
        // Subtle organic jitter so the hunter isn't a predictable spreadsheet
        val noise = 0.88f + random.nextFloat() * 0.24f
        mem.suspicion = (mem.suspicion + anomalyRate * clarity * noise * dt).coerceAtMost(1.5f)
        if (anomalyRate > 0.12f) mem.anomalyObservations++
      } else {
        val calmRate = when (a.action) {
          AnimalAction.SLEEP -> 0.16f
          AnimalAction.REST -> 0.12f
          else -> 0.065f
        }
        mem.suspicion = (mem.suspicion - dt * calmRate).coerceAtLeast(0f)
        mem.calmObservations++
      }
    }
  }

  private fun pickPatrolWaypoint(hunter: HunterEntity, map: HabitatMap) {
    if (map.pointsOfInterest.isNotEmpty() && random.nextFloat() < 0.55f) {
      val poi = map.pointsOfInterest[random.nextInt(map.pointsOfInterest.size)]
      val a = random.nextFloat() * 6.28f
      val px = (poi.first + cos(a) * 6.5f).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
      val pz = (poi.second + sin(a) * 6.5f).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
      if (!map.config.hasWater || !map.isInWater(px, pz)) {
        hunter.patrolX = px
        hunter.patrolZ = pz
        return
      }
    }
    for (attempt in 0 until 8) {
      val a = random.nextFloat() * 2f * PI.toFloat()
      val r = 9f + random.nextFloat() * (GameConfig.PLAYABLE_RADIUS - 12f)
      val x = cos(a) * r
      val z = sin(a) * r
      if (!map.config.hasWater || !map.isInWater(x, z)) {
        hunter.patrolX = x
        hunter.patrolZ = z
        return
      }
    }
    hunter.patrolX = 14f
    hunter.patrolZ = 14f
  }

  private fun pickVantageNearGroup(hunter: HunterEntity, gx: Float, gz: Float, map: HabitatMap) {
    val baseAngle = atan2(hunter.x - gx, hunter.z - gz)
    val newAngle = baseAngle + (if (random.nextBoolean()) 1f else -1f) * (0.55f + random.nextFloat() * 0.5f)
    val r = 9.5f + random.nextFloat() * 5.0f
    val vx = (gx + sin(newAngle) * r).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
    val vz = (gz + cos(newAngle) * r).coerceIn(-GameConfig.PLAYABLE_RADIUS + 4f, GameConfig.PLAYABLE_RADIUS - 4f)
    if (!map.config.hasWater || !map.isInWater(vx, vz)) {
      hunter.patrolX = vx
      hunter.patrolZ = vz
    }
  }

  private fun normalizeAngle(a: Float): Float {
    var r = a
    while (r > PI.toFloat()) r -= 2f * PI.toFloat()
    while (r < -PI.toFloat()) r += 2f * PI.toFloat()
    return r
  }
}
