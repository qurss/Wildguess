package com.example.game.core

import com.example.game.ai.AnimalNpcAI
import com.example.game.ai.HunterAI
import com.example.game.ai.ImpostorAnimalAI
import com.example.game.ai.lerpAngle
import com.example.game.ai.toObservableSnapshot
import com.example.game.audio.SfxType
import com.example.game.world.HabitatCatalog
import com.example.game.world.HabitatMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Authoritative local simulation supporting both:
 * - GameMode.ANIMAL: Player blends in manually against an impartial zero-knowledge AI hunter
 * - GameMode.HUNTER: Player becomes the hunter seeking the hidden AI impostor animal
 */
class GameSimulation(
  private val onSfx: (SfxType) -> Unit = {},
  private val onBiomeChanged: (AnimalSpecies) -> Unit = {},
  private val random: Random = Random.Default,
) {
  val roundSelector = RoundSelector(random)
  private val npcAI = AnimalNpcAI(random)
  private val hunterAI = HunterAI(random)
  private val impostorAI = ImpostorAnimalAI(random)

  @Volatile var mode: GameMode = GameMode.ANIMAL
    private set
  @Volatile var phase: GamePhase = GamePhase.TITLE
    private set
  var currentSpecies: AnimalSpecies = AnimalSpecies.SHEEP
    private set
  var map: HabitatMap = HabitatMap(HabitatCatalog.forSpecies(currentSpecies), 12345L)
    private set
  @Volatile var mapVersion: Int = 1
    private set

  val animals = ArrayList<AnimalEntity>()
  lateinit var hunter: HunterEntity
    private set
  val projectiles = ArrayList<ProjectileEntity>()
  val particles = ArrayList<ParticleEntity>()

  var timeRemaining: Float = GameConfig.ROUND_DURATION_SECONDS
    private set
  var worldTime: Float = 0f
    private set
  var cameraYaw: Float = 0f
  var cameraPitch: Float = 0.24f
  var scopeBlend: Float = 0f // 0..1 smooth zoom interpolation for Hunter Mode
    private set
  var screenShake: Float = 0f
    private set
  var roundNumber: Int = 0
    private set

  // Player manual inputs
  @Volatile var moveInputX: Float = 0f
  @Volatile var moveInputY: Float = 0f
  @Volatile var runHeld: Boolean = false
  @Volatile var scopeHeld: Boolean = false
  @Volatile private var queuedManualAction: AnimalAction? = null
  @Volatile private var queuedFireShot: Boolean = false

  private var hunterAmmoLeft: Int = GameConfig.HUNTER_MODE_AMMO
  private var hunterFireCooldown: Float = 0f
  private var playerActionsCount: Int = 0
  private var score: Int = 0
  private var grazePointsEarned: Int = 0
  private var grazeAccumSec: Float = 0f
  private var scorePulseId: Int = 0
  private var prevHunterState: HunterState = HunterState.PATROL
  private var shotPulseId: Int = 0
  private var shotHitResult: Int = 0 // 0 none, 1 npc/miss, 2 impostor hit
  private var shotHitClearTimer: Float = 0f
  private var lastStats: RoundStats? = null
  private var initialHerdSize: Int = 14
  private var isMuted: Boolean = false
  private var ambientMoteTimer: Float = 0f
  private var butterflyTimer: Float = 0f
  private var grazeNibbleTimer: Float = 0f

  // Online 1v1 multiplayer state (throttled ~2.5Hz sync with smooth local interpolation)
  @Volatile var isOnlineMatch: Boolean = false
    private set
  @Volatile var localOnlineRole: OnlineRole? = null
    private set
  private var remoteTargetX: Float = 0f
  private var remoteTargetY: Float = 0f
  private var remoteTargetZ: Float = 0f
  private var remoteTargetYaw: Float = 0f
  private var remoteTargetPitch: Float = 0f
  private var remoteTargetScoping: Boolean = false
  private var remoteTargetAction: AnimalAction = AnimalAction.IDLE
  private var remoteStateInit: Boolean = false
  private var lastProcessedRemoteShotSeq: Int = 0
  @Volatile var localShotSeq: Int = 0
    private set
  @Volatile var lastLocalShotDirX: Float = 0f
    private set
  @Volatile var lastLocalShotDirY: Float = 0f
    private set
  @Volatile var lastLocalShotDirZ: Float = -1f
    private set
  private var onlineWinnerRole: OnlineRole? = null

  val worldLock = Any()

  init {
    setupRound(AnimalSpecies.SHEEP, GameMode.ANIMAL, startImmediately = false)
  }

  fun startNewRound(selectedMode: GameMode = mode) {
    isOnlineMatch = false
    localOnlineRole = null
    onlineWinnerRole = null
    mode = selectedMode
    val next = roundSelector.nextSpecies()
    setupRound(next, selectedMode, startImmediately = true)
  }

  /**
   * Starts a deterministic online 1v1 match where host & guest share the exact same seed
   * so terrain, props, POIs, and initial herd positions match across both devices.
   */
  fun setupOnlineRound(
    species: AnimalSpecies,
    seed: Long,
    role: OnlineRole,
    startImmediately: Boolean = true,
  ) {
    synchronized(worldLock) {
      isOnlineMatch = true
      localOnlineRole = role
      onlineWinnerRole = null
      remoteStateInit = false
      lastProcessedRemoteShotSeq = 0
      localShotSeq = 0
      val selectedMode = if (role == OnlineRole.HUNTER) GameMode.HUNTER else GameMode.ANIMAL
      setupRoundInternal(species, selectedMode, startImmediately, fixedSeed = seed, detRng = Random(seed))
    }
  }

  fun applyRemoteAnimalState(x: Float, y: Float, z: Float, yaw: Float, action: AnimalAction) {
    synchronized(worldLock) {
      remoteTargetX = x
      remoteTargetY = y
      remoteTargetZ = z
      remoteTargetYaw = yaw
      remoteTargetAction = action
      if (!remoteStateInit) {
        getPlayerAnimal()?.let { a ->
          a.x = x; a.y = y; a.z = z; a.yaw = yaw; a.action = action
        }
        remoteStateInit = true
      }
    }
  }

  fun applyRemoteHunterState(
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
  ) {
    synchronized(worldLock) {
      remoteTargetX = x
      remoteTargetY = y
      remoteTargetZ = z
      remoteTargetYaw = yaw
      remoteTargetPitch = pitch
      remoteTargetScoping = isScoping
      if (!remoteStateInit) {
        hunter.x = x; hunter.y = y; hunter.z = z; hunter.yaw = yaw
        remoteStateInit = true
      }
      if (shotSeq > lastProcessedRemoteShotSeq && phase == GamePhase.PLAYING) {
        lastProcessedRemoteShotSeq = shotSeq
        hunter.recoilTimer = 0.34f
        hunter.muzzleFlashTimer = 0.14f
        hunter.shotsFired++
        val muzzlePos = Vec3(x + sin(yaw) * 0.92f, y + 1.38f, z + cos(yaw) * 0.92f)
        val dir = Vec3(shotDirX, shotDirY, shotDirZ).normalized()
        spawnProjectile(muzzlePos, if (dir.length() > 0.1f) dir else Vec3(sin(yaw), 0f, cos(yaw)))
        npcAI.notifyGunshot(animals, x, z)
        onSfx(SfxType.SHOT)
        screenShake = 0.28f
        spawnMuzzleSmoke(muzzlePos)
        shotPulseId++
      }
    }
  }

  fun applyRemoteMatchResult(winnerRole: OnlineRole) {
    synchronized(worldLock) {
      if (phase == GamePhase.VICTORY || phase == GamePhase.DEFEAT) return
      onlineWinnerRole = winnerRole
      val iWon = (localOnlineRole == winnerRole)
      finishRound(playerWon = iWon)
    }
  }

  fun getPendingWinnerRole(): OnlineRole? = onlineWinnerRole

  fun setupRound(species: AnimalSpecies, selectedMode: GameMode = mode, startImmediately: Boolean) {
    setupRoundInternal(species, selectedMode, startImmediately, fixedSeed = null, detRng = random)
  }

  private fun setupRoundInternal(
    species: AnimalSpecies,
    selectedMode: GameMode,
    startImmediately: Boolean,
    fixedSeed: Long?,
    detRng: Random,
  ) {
    synchronized(worldLock) {
      mode = selectedMode
      currentSpecies = species
      val seed = fixedSeed ?: roundSelector.nextMapSeed()
      map = HabitatMap(HabitatCatalog.forSpecies(species), seed)
      mapVersion++
      animals.clear()
      projectiles.clear()
      particles.clear()
      timeRemaining = GameConfig.ROUND_DURATION_SECONDS
      hunterAmmoLeft = GameConfig.HUNTER_MODE_AMMO
      hunterFireCooldown = 0f
      playerActionsCount = 0
      score = 0
      grazePointsEarned = 0
      grazeAccumSec = 0f
      prevHunterState = HunterState.PATROL
      shotHitResult = 0
      shotHitClearTimer = 0f
      lastStats = null
      screenShake = 0f
      scopeBlend = 0f
      moveInputX = 0f
      moveInputY = 0f
      runHeld = false
      scopeHeld = false
      queuedManualAction = null
      queuedFireShot = false

      val totalCount = species.npcCount + 1
      initialHerdSize = totalCount

      val keys = (100 until (100 + totalCount)).shuffled(detRng)
      val specialSlot = detRng.nextInt(totalCount) // player in ANIMAL mode, impostor target in HUNTER mode
      val herdCenterX = (detRng.nextFloat() - 0.5f) * 5.5f
      val herdCenterZ = (detRng.nextFloat() - 0.5f) * 5.5f

      for (i in 0 until totalCount) {
        val isSpecial = (i == specialSlot)
        val angle = (i.toFloat() / totalCount) * 2f * PI.toFloat() + (detRng.nextFloat() - 0.5f) * 0.45f
        val dist = 2.0f + detRng.nextFloat() * 7.2f
        val (sx, sz) = map.resolveCollision(herdCenterX + cos(angle) * dist, herdCenterZ + sin(angle) * dist, species.collisionRadius)
        val sy = map.waterSurfaceOrGroundY(sx, sz)
        val rolledAction = when (detRng.nextInt(4)) {
          0 -> AnimalAction.GRAZE
          1 -> AnimalAction.WALK
          2 -> AnimalAction.REST
          else -> AnimalAction.IDLE
        }
        val startAction = if (isSpecial && selectedMode == GameMode.ANIMAL) {
          AnimalAction.IDLE
        } else {
          rolledAction
        }
        val yaw0 = detRng.nextFloat() * 2f * PI.toFloat()
        animals.add(
          AnimalEntity(
            entityKey = keys[i],
            isPlayerControlled = isSpecial,
            x = sx, y = sy, z = sz,
            yaw = yaw0, prevYaw = yaw0,
            action = startAction,
            animPhase = detRng.nextFloat() * 6.28f,
            breathPhase = detRng.nextFloat() * 6.28f,
            earTwitchTimer = 1.5f + detRng.nextFloat() * 3.5f,
            isInWater = map.isInWater(sx, sz),
            npcPersonality = if (isSpecial) null else npcAI.createPersonality(),
            npcStateTimer = 1.5f + detRng.nextFloat() * 4.5f,
            npcTargetX = sx + (detRng.nextFloat() - 0.5f) * 8f,
            npcTargetZ = sz + (detRng.nextFloat() - 0.5f) * 8f,
            blinkTimer = 1.4f + detRng.nextFloat() * 3.6f,
          )
        )
      }

      // Seed initial golden warm floating pollen motes & fluttering butterflies
      repeat(28) { spawnAmbientMote(randomY = true) }
      repeat(8) { spawnButterfly() }

      val hunterAngle = detRng.nextFloat() * 2f * PI.toFloat()
      val hx = cos(hunterAngle) * (if (selectedMode == GameMode.HUNTER) 16.5f else 21.5f)
      val hz = sin(hunterAngle) * (if (selectedMode == GameMode.HUNTER) 16.5f else 21.5f)
      hunter = HunterEntity(
        x = hx,
        y = map.terrainHeight(hx, hz),
        z = hz,
        yaw = atan2(-hx, -hz),
      )
      hunterAI.reset(map, hunter)
      impostorAI.reset()

      // Position camera cleanly depending on active mode
      if (selectedMode == GameMode.HUNTER) {
        cameraYaw = atan2(hx, hz) // look from behind hunter inward toward herd!
        cameraPitch = 0.16f
      } else {
        getPlayerAnimal()?.let { p -> cameraYaw = p.yaw }
        cameraPitch = 0.25f
      }

      if (startImmediately) {
        roundNumber++
        phase = GamePhase.PLAYING
      } else {
        phase = GamePhase.TITLE
      }
      onBiomeChanged(species)
    }
  }

  fun setPaused(paused: Boolean) {
    if (paused && phase == GamePhase.PLAYING) phase = GamePhase.PAUSED
    else if (!paused && phase == GamePhase.PAUSED) phase = GamePhase.PLAYING
  }

  fun returnToTitle() {
    phase = GamePhase.TITLE
    isOnlineMatch = false
    localOnlineRole = null
    onlineWinnerRole = null
    moveInputX = 0f
    moveInputY = 0f
    runHeld = false
    scopeHeld = false
    scopeBlend = 0f
  }

  fun triggerManualAction(action: AnimalAction) {
    if (phase != GamePhase.PLAYING || mode != GameMode.ANIMAL) return
    queuedManualAction = action
  }

  fun triggerHunterFire() {
    if (phase != GamePhase.PLAYING || mode != GameMode.HUNTER) return
    if (hunterAmmoLeft <= 0 || hunterFireCooldown > 0f) return
    queuedFireShot = true
  }

  fun setScope(scoping: Boolean) {
    if (scopeHeld != scoping && phase == GamePhase.PLAYING && mode == GameMode.HUNTER) {
      onSfx(SfxType.SCOPE_TOGGLE)
    }
    scopeHeld = scoping
  }

  fun addCameraOrbit(deltaYaw: Float, deltaPitch: Float) {
    val sens = if (mode == GameMode.HUNTER && scopeHeld) 0.48f else 1.0f
    cameraYaw += deltaYaw * sens
    val minPitch = if (mode == GameMode.HUNTER) -0.05f else 0.12f
    val maxPitch = if (mode == GameMode.HUNTER) 0.50f else 0.72f
    cameraPitch = (cameraPitch + deltaPitch * sens).coerceIn(minPitch, maxPitch)
  }

  fun setMuted(muted: Boolean) {
    isMuted = muted
  }

  fun getPlayerAnimal(): AnimalEntity? = animals.firstOrNull { it.isPlayerControlled }

  fun step(rawDt: Float) {
    val dt = rawDt.coerceIn(0f, GameConfig.FIXED_DT_MAX)
    if (dt <= 0f) return

    synchronized(worldLock) {
      worldTime += dt
      updateClouds(dt)
      ambientMoteTimer -= dt
      if (ambientMoteTimer <= 0f && particles.count { it.isAmbientMote } < 32) {
        spawnAmbientMote(randomY = false)
        ambientMoteTimer = 0.35f
      }
      butterflyTimer -= dt
      if (butterflyTimer <= 0f && particles.count { it.isButterfly } < 10) {
        spawnButterfly()
        butterflyTimer = 1.8f
      }
      if (screenShake > 0f) screenShake = (screenShake - dt * 2.8f).coerceAtLeast(0f)
      if (shotHitClearTimer > 0f) {
        shotHitClearTimer = (shotHitClearTimer - dt).coerceAtLeast(0f)
        if (shotHitClearTimer == 0f) shotHitResult = 0
      }

      if (phase == GamePhase.TITLE) {
        cameraYaw += dt * 0.13f
        updateAnimationsOnly(dt)
        updateParticles(dt)
        return
      }
      if (phase != GamePhase.PLAYING) {
        updateParticles(dt)
        return
      }

      // 1. Round countdown
      timeRemaining = (timeRemaining - dt).coerceAtLeast(0f)
      if (timeRemaining <= 0f) {
        // In ANIMAL mode, surviving timer = Victory! In HUNTER mode, timer running out = Defeat (impostor escaped!)
        if (isOnlineMatch) onlineWinnerRole = OnlineRole.ANIMAL
        finishRound(playerWon = (mode == GameMode.ANIMAL))
        return
      }

      // 2. Mode-specific entity updates
      val aliveList = animals.filter { it.alive }
      if (mode == GameMode.ANIMAL) {
        val player = getPlayerAnimal()
        if (player != null && player.alive) updatePlayerAnimal(player, dt)
        for (npc in aliveList) {
          if (!npc.isPlayerControlled) npcAI.updateNpc(npc, aliveList, currentSpecies, map, dt, hunter.x, hunter.z)
        }
        for (a in animals) {
          if (a.alive) updateAnimalAnimation(a, dt) else if (a.hitPopTimer >= 0f) a.hitPopTimer += dt
        }
        if (isOnlineMatch) {
          updateRemoteHunter(dt)
        } else {
          // Strictly zero-knowledge impartial AI hunter!
          val snapshots = aliveList.map { it.toObservableSnapshot() }
          val shotReq = hunterAI.update(hunter, snapshots, map, currentSpecies.baseWalkSpeed, currentSpecies.baseRunSpeed, dt)
          if (hunter.state == HunterState.AIM && prevHunterState != HunterState.AIM) {
            onSfx(SfxType.ALERT_PING)
          }
          prevHunterState = hunter.state
          if (shotReq != null) {
            spawnProjectile(shotReq.muzzlePos, shotReq.direction)
            npcAI.notifyGunshot(animals, hunter.x, hunter.z)
            onSfx(SfxType.SHOT)
            screenShake = 0.28f
            spawnMuzzleSmoke(shotReq.muzzlePos)
            shotPulseId++
          }
        }
      } else {
        // HUNTER mode: Player controls the hunter, AI/Remote controls impostor + AI controls normal NPCs!
        updatePlayerHunter(dt)
        for (a in aliveList) {
          if (a.isPlayerControlled) {
            if (isOnlineMatch) {
              updateRemoteAnimal(a, dt)
            } else {
              impostorAI.update(a, aliveList, hunter, currentSpecies, map, dt)
            }
          } else {
            npcAI.updateNpc(a, aliveList, currentSpecies, map, dt, hunter.x, hunter.z)
          }
        }
        for (a in animals) {
          if (a.alive) updateAnimalAnimation(a, dt) else if (a.hitPopTimer >= 0f) a.hitPopTimer += dt
        }
      }

      updateProjectiles(dt)
      updateParticles(dt)
    }
  }

  private fun updateRemoteAnimal(a: AnimalEntity, dt: Float) {
    if (!remoteStateInit) return
    val k = (dt * 7.5f).coerceIn(0f, 1f)
    val prevX = a.x; val prevZ = a.z
    a.x += (remoteTargetX - a.x) * k
    a.z += (remoteTargetZ - a.z) * k
    a.y = map.waterSurfaceOrGroundY(a.x, a.z)
    a.isInWater = map.isInWater(a.x, a.z)
    a.yaw = lerpAngle(a.yaw, remoteTargetYaw, k)
    val invDt = if (dt > 1e-4f) 1f / dt else 0f
    a.vx = (a.x - prevX) * invDt
    a.vz = (a.z - prevZ) * invDt
    a.action = remoteTargetAction
  }

  private fun updateRemoteHunter(dt: Float) {
    if (hunter.recoilTimer > 0f) hunter.recoilTimer = (hunter.recoilTimer - dt).coerceAtLeast(0f)
    if (hunter.muzzleFlashTimer > 0f) hunter.muzzleFlashTimer = (hunter.muzzleFlashTimer - dt).coerceAtLeast(0f)
    if (!remoteStateInit) return
    val k = (dt * 7.5f).coerceIn(0f, 1f)
    val prevX = hunter.x; val prevZ = hunter.z
    hunter.x += (remoteTargetX - hunter.x) * k
    hunter.z += (remoteTargetZ - hunter.z) * k
    hunter.y = map.terrainHeight(hunter.x, hunter.z)
    hunter.yaw = lerpAngle(hunter.yaw, remoteTargetYaw, k)
    hunter.aimPitch += (remoteTargetPitch - hunter.aimPitch) * k
    val invDt = if (dt > 1e-4f) 1f / dt else 0f
    hunter.vx = (hunter.x - prevX) * invDt
    hunter.vz = (hunter.z - prevZ) * invDt
    val speedNow = hypot(hunter.vx, hunter.vz)
    if (speedNow > 0.1f) hunter.walkPhase += speedNow * dt * 2.8f
    hunter.aimProgress += ((if (remoteTargetScoping) 1f else 0.2f) - hunter.aimProgress) * (dt * 9f).coerceIn(0f, 1f)
    hunter.alertLevel = if (remoteTargetScoping) 0.90f else 0.18f
  }

  private fun updatePlayerHunter(dt: Float) {
    if (hunterFireCooldown > 0f) hunterFireCooldown = (hunterFireCooldown - dt).coerceAtLeast(0f)
    if (hunter.recoilTimer > 0f) hunter.recoilTimer = (hunter.recoilTimer - dt).coerceAtLeast(0f)
    if (hunter.muzzleFlashTimer > 0f) hunter.muzzleFlashTimer = (hunter.muzzleFlashTimer - dt).coerceAtLeast(0f)

    val targetScope = if (scopeHeld) 1f else 0f
    scopeBlend += (targetScope - scopeBlend) * (dt * 11f).coerceIn(0f, 1f)
    hunter.aimProgress += ((if (scopeHeld) 1f else 0.35f) - hunter.aimProgress) * (dt * 9f).coerceIn(0f, 1f)

    val ix = moveInputX
    val iy = moveInputY
    val mag = hypot(ix, iy).coerceAtMost(1f)
    val sinCam = sin(cameraYaw)
    val cosCam = cos(cameraYaw)
    val fwdX = -sinCam; val fwdZ = -cosCam
    val rightX = cosCam; val rightZ = -sinCam

    if (mag > 0.10f) {
      var dirX = fwdX * (-iy) + rightX * ix
      var dirZ = fwdZ * (-iy) + rightZ * ix
      val dl = hypot(dirX, dirZ).coerceAtLeast(1e-4f)
      dirX /= dl; dirZ /= dl
      val spd = (if (runHeld && !scopeHeld) GameConfig.HUNTER_MODE_RUN_SPEED else GameConfig.HUNTER_MODE_WALK_SPEED * (if (scopeHeld) 0.52f else 1f)) * mag
      val blend = (dt * 9f).coerceIn(0f, 1f)
      hunter.vx += (dirX * spd - hunter.vx) * blend
      hunter.vz += (dirZ * spd - hunter.vz) * blend
    } else {
      val decel = (dt * 9.5f).coerceIn(0f, 1f)
      hunter.vx -= hunter.vx * decel
      hunter.vz -= hunter.vz * decel
    }

    // Hunter faces camera look direction smoothly for intuitive aiming
    val desiredYaw = atan2(fwdX, fwdZ)
    hunter.yaw = lerpAngle(hunter.yaw, desiredYaw, (dt * 14f).coerceIn(0f, 1f))
    hunter.lookYawOffset = 0f
    hunter.aimPitch = cameraPitch * 0.72f
    hunter.alertLevel = if (scopeHeld) 0.85f else 0.15f

    val speedNow = hypot(hunter.vx, hunter.vz)
    val targetMoveBlend = (speedNow / GameConfig.HUNTER_MODE_WALK_SPEED).coerceIn(0f, 1f)
    hunter.moveBlend += (targetMoveBlend - hunter.moveBlend) * (dt * 10f).coerceIn(0f, 1f)
    if (speedNow > 0.1f) {
      hunter.walkPhase += speedNow * dt * 2.8f
      hunter.stepSoundTimer -= dt
      if (hunter.stepSoundTimer <= 0f) {
        onSfx(SfxType.STEP_GRASS)
        hunter.stepSoundTimer = if (runHeld) 0.28f else 0.44f
      }
    }

    val resolved = map.resolveCollision(hunter.x + hunter.vx * dt, hunter.z + hunter.vz * dt, 0.58f)
    hunter.x = resolved.first
    hunter.z = resolved.second
    hunter.y = map.terrainHeight(hunter.x, hunter.z)

    // Process Fire button shot strictly down the camera aim ray!
    if (queuedFireShot) {
      queuedFireShot = false
      if (hunterAmmoLeft > 0 && hunterFireCooldown <= 0f) {
        hunterAmmoLeft--
        hunterFireCooldown = GameConfig.HUNTER_MODE_FIRE_COOLDOWN
        hunter.shotsFired++
        hunter.recoilTimer = 0.34f
        hunter.muzzleFlashTimer = 0.14f
        val muzzlePos = Vec3(hunter.x + sin(hunter.yaw) * 0.92f, hunter.y + 1.38f, hunter.z + cos(hunter.yaw) * 0.92f)
        val cp = cos(cameraPitch)
        val dir = Vec3(fwdX * cp, -sin(cameraPitch) * 0.85f + 0.04f, fwdZ * cp).normalized()
        lastLocalShotDirX = dir.x
        lastLocalShotDirY = dir.y
        lastLocalShotDirZ = dir.z
        localShotSeq++
        spawnProjectile(muzzlePos, dir)
        npcAI.notifyGunshot(animals, hunter.x, hunter.z)
        onSfx(SfxType.SHOT)
        screenShake = 0.32f
        spawnMuzzleSmoke(muzzlePos)
        shotPulseId++
      }
    }
  }

  private fun updatePlayerAnimal(player: AnimalEntity, dt: Float) {
    player.actionTime += dt
    val ix = moveInputX
    val iy = moveInputY
    val mag = hypot(ix, iy).coerceAtMost(1f)

    queuedManualAction?.let { req ->
      queuedManualAction = null
      if (req == AnimalAction.SPECIAL) {
        player.action = AnimalAction.SPECIAL
        player.specialTimer = 1.15f
        player.actionTime = 0f
        playerActionsCount++
        onSfx(SfxType.ACTION_SOFT)
      } else {
        player.action = if (player.action == req) AnimalAction.IDLE else req
        player.actionTime = 0f
        playerActionsCount++
        onSfx(SfxType.ACTION_SOFT)
      }
    }

    // Slightly wider joystick deadzone so tiny thumb drift never cancels REST or SLEEP!
    if (mag > 0.16f) {
      val sinCam = sin(cameraYaw)
      val cosCam = cos(cameraYaw)
      val fwdX = -sinCam; val fwdZ = -cosCam
      val rightX = cosCam; val rightZ = -sinCam
      var dirX = fwdX * (-iy) + rightX * ix
      var dirZ = fwdZ * (-iy) + rightZ * ix
      val dl = hypot(dirX, dirZ).coerceAtLeast(1e-4f)
      dirX /= dl; dirZ /= dl

      val speed = (if (runHeld) currentSpecies.baseRunSpeed else currentSpecies.baseWalkSpeed) * mag
      val blend = (dt * 9.5f).coerceIn(0f, 1f)
      player.vx += (dirX * speed - player.vx) * blend
      player.vz += (dirZ * speed - player.vz) * blend
      player.yaw = lerpAngle(player.yaw, atan2(dirX, dirZ), (dt * 9.0f).coerceIn(0f, 1f))

      val desiredAction = when {
        player.isInWater && currentSpecies.likesWater -> AnimalAction.SWIM
        runHeld -> AnimalAction.RUN
        else -> AnimalAction.WALK
      }
      if (player.action != AnimalAction.SPECIAL) player.action = desiredAction

      // Play tactile step sounds for the player animal
      player.stepDustTimer -= dt
      if (player.stepDustTimer <= 0f) {
        onSfx(if (player.isInWater) SfxType.STEP_WATER else SfxType.STEP_GRASS)
        if (player.isInWater) {
          spawnWaterRing(player.x, player.y + 0.04f, player.z)
          player.stepDustTimer = 0.42f
        } else if (runHeld) {
          spawnDustPuff(player.x, player.y + 0.08f, player.z)
          player.stepDustTimer = 0.22f
        } else {
          player.stepDustTimer = 0.44f
        }
      }
    } else {
      val decel = (dt * 9.5f).coerceIn(0f, 1f)
      player.vx -= player.vx * decel
      player.vz -= player.vz * decel
      if (player.action == AnimalAction.WALK || player.action == AnimalAction.RUN || player.action == AnimalAction.SWIM) {
        player.action = AnimalAction.IDLE
        player.actionTime = 0f
      }
    }

    if (player.action == AnimalAction.SPECIAL) {
      player.specialTimer -= dt
      if (player.specialTimer <= 0f) {
        player.action = if (mag > 0.1f) {
          if (runHeld) AnimalAction.RUN else AnimalAction.WALK
        } else AnimalAction.IDLE
        player.actionTime = 0f
      }
    }

    // Grazing risk-reward scoring: +1 point every 10 seconds of grazing!
    if (player.action == AnimalAction.GRAZE && player.alive) {
      grazeAccumSec += dt
      grazeNibbleTimer -= dt
      if (grazeNibbleTimer <= 0f) {
        grazeNibbleTimer = 0.42f
        spawnGrassNibble(player.x + sin(player.yaw) * 0.55f, player.y + 0.12f, player.z + cos(player.yaw) * 0.55f)
      }
      if (grazeAccumSec >= GameConfig.GRAZE_POINT_INTERVAL_SECONDS) {
        grazeAccumSec -= GameConfig.GRAZE_POINT_INTERVAL_SECONDS
        score += 1
        grazePointsEarned += 1
        scorePulseId++
        onSfx(SfxType.SCORE_TICK)
        spawnScoreSparkles(player.x, player.y + currentSpecies.eyeHeight + 0.15f, player.z)
      }
    } else if (grazeAccumSec > 0f) {
      // Gentle decay instead of harsh reset when ducking away from the hunter
      grazeAccumSec = (grazeAccumSec - dt * 0.25f).coerceAtLeast(0f)
    }

    val resolved = map.resolveCollision(player.x + player.vx * dt, player.z + player.vz * dt, currentSpecies.collisionRadius)
    player.x = resolved.first
    player.z = resolved.second
    player.isInWater = map.isInWater(player.x, player.z)
    player.y = map.waterSurfaceOrGroundY(player.x, player.z)
  }

  private fun updateAnimationsOnly(dt: Float) {
    val aliveList = animals.filter { it.alive }
    for (a in aliveList) {
      if (!(mode == GameMode.ANIMAL && a.isPlayerControlled)) {
        npcAI.updateNpc(a, aliveList, currentSpecies, map, dt)
      }
      updateAnimalAnimation(a, dt)
    }
  }

  private fun updateAnimalAnimation(a: AnimalEntity, dt: Float) {
    val speed = hypot(a.vx, a.vz)
    val isMoving = speed > 0.12f
    val isRunning = a.action == AnimalAction.RUN || speed > currentSpecies.baseWalkSpeed * 1.18f

    // Separate breathing, tail, chew, and distance-driven gait phases so nothing drifts awkwardly!
    a.breathPhase += dt * (if (isRunning) 4.4f else 1.8f)
    a.tailPhase += dt * (if (isRunning) 9.5f else if (a.action == AnimalAction.GRAZE) 2.6f else 1.8f)
    if (a.action == AnimalAction.GRAZE) {
      a.chewPhase += dt * (if (currentSpecies == AnimalSpecies.CHICKEN) 7.5f else 3.8f)
    }

    val targetGait = if (isMoving && !a.isInWater) (speed / currentSpecies.baseWalkSpeed).coerceIn(0f, 1.35f) else 0f
    val targetRun = if (isRunning && !a.isInWater) 1f else 0f
    a.gaitBlend += (targetGait - a.gaitBlend) * (dt * 10f).coerceIn(0f, 1f)
    a.runBlend += (targetRun - a.runBlend) * (dt * 8f).coerceIn(0f, 1f)

    if (isMoving) {
      val freq = when (currentSpecies) {
        AnimalSpecies.CHICKEN -> if (isRunning) 5.2f else 4.2f
        AnimalSpecies.DUCK -> if (a.isInWater) 3.0f else 3.8f
        AnimalSpecies.DEER -> if (isRunning) 2.6f else 2.2f
        AnimalSpecies.COW -> if (isRunning) 2.3f else 1.8f
        else -> if (isRunning) 2.8f else 2.2f
      }
      a.animPhase += speed * dt * freq
    }

    // Subtle, natural turn banking (gentle lean into turns)
    var yawDiff = a.yaw - a.prevYaw
    while (yawDiff > PI.toFloat()) yawDiff -= 2f * PI.toFloat()
    while (yawDiff < -PI.toFloat()) yawDiff += 2f * PI.toFloat()
    a.prevYaw = a.yaw
    val targetBank = (yawDiff / dt.coerceAtLeast(0.01f) * 0.045f * (speed / 3.8f).coerceIn(0f, 1f)).coerceIn(-0.14f, 0.14f)
    a.turnBank += (targetBank - a.turnBank) * (dt * 9f).coerceIn(0f, 1f)

    // Real grazing neck drop + crisp chewing / pecking rhythm!
    val targetHeadDip: Float
    val targetHeadDropY: Float
    when (a.action) {
      AnimalAction.GRAZE -> {
        if (currentSpecies == AnimalSpecies.CHICKEN) {
          val peck = maxOf(0f, sin(a.chewPhase))
          val sharpPeck = peck * peck * peck
          targetHeadDip = 0.55f + 0.80f * sharpPeck
          targetHeadDropY = 0.14f + 0.24f * sharpPeck
        } else if (currentSpecies == AnimalSpecies.DUCK) {
          val dabble = 0.5f + 0.5f * sin(a.chewPhase * 0.7f)
          targetHeadDip = 0.65f + 0.55f * dabble
          targetHeadDropY = 0.16f + 0.16f * dabble
        } else {
          // Quadrupeds lower head all the way down to grass with gentle rhythmic nibble!
          val nibble = sin(a.chewPhase) * 0.12f
          targetHeadDip = 1.05f + nibble
          targetHeadDropY = 0.42f + nibble * 0.06f
        }
      }
      AnimalAction.SLEEP -> {
        targetHeadDip = 0.72f
        targetHeadDropY = 0.26f
      }
      AnimalAction.REST -> {
        targetHeadDip = 0.22f
        targetHeadDropY = 0.08f
      }
      else -> {
        targetHeadDip = 0f
        targetHeadDropY = 0f
      }
    }

    val targetSit = when (a.action) {
      AnimalAction.REST -> 0.85f
      AnimalAction.SLEEP -> 1.0f
      else -> 0f
    }
    val targetSleepCurl = if (a.action == AnimalAction.SLEEP) 1f else 0f

    val targetHop = if (a.action == AnimalAction.SPECIAL) {
      val progress = ((1.15f - a.specialTimer) / 1.15f).coerceIn(0f, 1f)
      val arc = sin(progress * PI.toFloat())
      val height = when (currentSpecies) {
        AnimalSpecies.DEER -> 0.72f
        AnimalSpecies.GOAT -> 0.54f
        AnimalSpecies.SHEEP -> 0.44f
        AnimalSpecies.CHICKEN -> 0.34f
        AnimalSpecies.DUCK -> 0.24f
        AnimalSpecies.COW -> 0.18f
      }
      arc * height
    } else 0f

    // Smooth torso pitch: nose gently UP on takeoff/gallop launch, level mid-air, gentle down on landing
    val targetBodyPitch = when {
      a.action == AnimalAction.SPECIAL -> {
        val progress = ((1.15f - a.specialTimer) / 1.15f).coerceIn(0f, 1f)
        -cos(progress * PI.toFloat()) * 14f
      }
      isRunning && !a.isInWater -> sin(a.animPhase) * -7.5f
      else -> 0f
    }

    // Subtle squash & stretch applied ONLY to torso mesh in renderer (never shears legs!)
    val hopVel = (targetHop - a.prevHop) / dt.coerceAtLeast(0.01f)
    a.prevHop = targetHop
    val targetSquash = (1f + hopVel * 0.042f).coerceIn(0.89f, 1.14f)
    a.squashY += (targetSquash - a.squashY) * (dt * 11f).coerceIn(0f, 1f)

    // Gentle adorable head-perk tilt instead of jittery shaking
    a.earTwitchTimer -= dt
    if (a.earTwitchTimer <= 0f) {
      a.earTwitch = 1f
      a.earTwitchTimer = 3.2f + random.nextFloat() * 4.5f
    }
    a.earTwitch = (a.earTwitch - dt * 2.2f).coerceAtLeast(0f)

    // Subtle water wake ring behind swimming ducks
    if (a.isInWater && speed > 0.30f && random.nextFloat() < dt * 2.0f) {
      spawnWaterRing(a.x, a.y + 0.04f, a.z)
    }

    // Visual cues for SLEEP (floating pastel Zzz orbs) & REST (soft sage calm ring)
    if (a.action == AnimalAction.SLEEP || a.action == AnimalAction.REST) {
      a.zzzTimer -= dt
      if (a.zzzTimer <= 0f) {
        if (a.action == AnimalAction.SLEEP) {
          spawnSleepOrb(a.x + sin(a.yaw) * 0.36f, a.y + currentSpecies.eyeHeight * 0.76f, a.z + cos(a.yaw) * 0.36f)
          a.zzzTimer = 0.72f
        } else {
          spawnCalmRing(a.x, a.y + 0.05f, a.z)
          a.zzzTimer = 1.65f
        }
      }
    }

    a.blinkTimer -= dt
    if (a.blinkTimer <= -0.14f) a.blinkTimer = 2.6f + random.nextFloat() * 4.0f
    val targetEyeClosed = if (a.action == AnimalAction.SLEEP || a.blinkTimer < 0f) 1f else 0f

    val lerp = (dt * 7.5f).coerceIn(0f, 1f)
    a.headDip += (targetHeadDip - a.headDip) * lerp
    a.headDropY += (targetHeadDropY - a.headDropY) * lerp
    a.bodySit += (targetSit - a.bodySit) * (dt * 6.5f).coerceIn(0f, 1f)
    a.sleepCurl += (targetSleepCurl - a.sleepCurl) * (dt * 5.2f).coerceIn(0f, 1f)
    a.bodyPitch += (targetBodyPitch - a.bodyPitch) * (dt * 8.5f).coerceIn(0f, 1f)
    a.hopHeight += (targetHop - a.hopHeight) * (dt * 14f).coerceIn(0f, 1f)
    a.eyeClosed += (targetEyeClosed - a.eyeClosed) * (dt * 14f).coerceIn(0f, 1f)
  }

  private fun spawnProjectile(muzzle: Vec3, dir: Vec3) {
    projectiles.add(
      ProjectileEntity(
        startX = muzzle.x, startY = muzzle.y, startZ = muzzle.z,
        x = muzzle.x, y = muzzle.y, z = muzzle.z,
        vx = dir.x * GameConfig.PROJECTILE_SPEED,
        vy = dir.y * GameConfig.PROJECTILE_SPEED,
        vz = dir.z * GameConfig.PROJECTILE_SPEED,
      )
    )
  }

  private fun updateProjectiles(dt: Float) {
    val hitRadius = currentSpecies.collisionRadius * (if (mode == GameMode.HUNTER) 1.38f else 1.15f)
    var i = projectiles.size - 1
    while (i >= 0) {
      val pr = projectiles[i]
      val prevX = pr.x; val prevY = pr.y; val prevZ = pr.z
      pr.x += pr.vx * dt
      pr.y += pr.vy * dt
      pr.z += pr.vz * dt
      pr.distTraveled += hypot(pr.x - prevX, pr.z - prevZ)

      val gY = map.terrainHeight(pr.x, pr.z)
      if (pr.y < gY) {
        spawnImpactPuff(pr.x, gY + 0.12f, pr.z, 0.88f, 0.80f, 0.62f, 10)
        onSfx(SfxType.MISS_THUD)
        checkHunterOutOfAmmo()
        projectiles.removeAt(i); i--; continue
      }

      if (!map.hasLineOfSight(prevX, prevZ, pr.x, pr.z)) {
        spawnImpactPuff(pr.x, pr.y, pr.z, 0.78f, 0.72f, 0.64f, 12)
        onSfx(SfxType.MISS_THUD)
        checkHunterOutOfAmmo()
        projectiles.removeAt(i); i--; continue
      }

      var hitAnimal: AnimalEntity? = null
      var bestT = 2f
      for (a in animals) {
        if (!a.alive) continue
        val ay = a.y + currentSpecies.eyeHeight * 0.58f
        val sx = pr.x - prevX; val sy = pr.y - prevY; val sz = pr.z - prevZ
        val lenSq = sx * sx + sy * sy + sz * sz
        val t = if (lenSq > 1e-6f) (((a.x - prevX) * sx + (ay - prevY) * sy + (a.z - prevZ) * sz) / lenSq).coerceIn(0f, 1f) else 0f
        val cx = prevX + sx * t; val cy = prevY + sy * t; val cz = prevZ + sz * t
        val dSq = (a.x - cx) * (a.x - cx) + (ay - cy) * (ay - cy) + (a.z - cz) * (a.z - cz)
        if (dSq <= hitRadius * hitRadius && t < bestT) {
          bestT = t; hitAnimal = a
        }
      }

      if (hitAnimal != null) {
        handleAnimalHit(hitAnimal)
        projectiles.removeAt(i); i--; continue
      }

      if (pr.distTraveled >= GameConfig.PROJECTILE_MAX_DIST) {
        checkHunterOutOfAmmo()
        projectiles.removeAt(i)
      }
      i--
    }
  }

  private fun checkHunterOutOfAmmo() {
    if (mode == GameMode.HUNTER && hunterAmmoLeft <= 0 && phase == GamePhase.PLAYING) {
      if (isOnlineMatch) onlineWinnerRole = OnlineRole.ANIMAL
      finishRound(playerWon = false)
    }
  }

  private fun handleAnimalHit(target: AnimalEntity) {
    target.alive = false
    target.hitPopTimer = 0f
    hunterAI.forgetAnimal(target.entityKey)
    onSfx(SfxType.POOF_HIT)
    screenShake = 0.45f
    spawnImpactPuff(target.x, target.y + 0.65f, target.z, 1.0f, 0.96f, 0.86f, 24)
    spawnImpactPuff(target.x, target.y + 0.72f, target.z, 1.0f, 0.82f, 0.34f, 10)

    if (mode == GameMode.ANIMAL) {
      if (target.isPlayerControlled) {
        if (isOnlineMatch) onlineWinnerRole = OnlineRole.HUNTER
        finishRound(playerWon = false)
      } else {
        hunter.npcsHit++
        shotHitResult = 1
        shotHitClearTimer = 1.6f
      }
    } else {
      // HUNTER mode: hitting the AI/remote impostor wins immediately! Hitting innocent NPC costs ammo.
      if (target.isPlayerControlled) {
        shotHitResult = 2
        shotHitClearTimer = 1.8f
        if (isOnlineMatch) onlineWinnerRole = OnlineRole.HUNTER
        finishRound(playerWon = true)
      } else {
        hunter.npcsHit++
        shotHitResult = 1
        shotHitClearTimer = 1.6f
        checkHunterOutOfAmmo()
      }
    }
  }

  private fun finishRound(playerWon: Boolean) {
    phase = if (playerWon) GamePhase.VICTORY else GamePhase.DEFEAT
    if (playerWon) {
      score += if (mode == GameMode.ANIMAL) {
        GameConfig.WIN_BONUS_ANIMAL
      } else {
        10 + hunterAmmoLeft * 5 + (timeRemaining / 20f).toInt()
      }
    }
    lastStats = RoundStats(
      mode = mode,
      species = currentSpecies,
      survivedSeconds = GameConfig.ROUND_DURATION_SECONDS - timeRemaining,
      totalRoundSeconds = GameConfig.ROUND_DURATION_SECONDS,
      hunterShotsFired = hunter.shotsFired,
      npcsHit = hunter.npcsHit,
      initialHerdSize = initialHerdSize,
      remainingHerdSize = animals.count { it.alive },
      playerActionsPerformed = playerActionsCount,
      playerWon = playerWon,
      hunterAmmoLeft = hunterAmmoLeft,
      score = score,
      grazePoints = grazePointsEarned,
    )
    onSfx(if (playerWon) SfxType.VICTORY else SfxType.DEFEAT)
  }

  private fun spawnAmbientMote(randomY: Boolean) {
    val a = random.nextFloat() * 6.28f
    val r = random.nextFloat() * 22f
    val x = cos(a) * r
    val z = sin(a) * r
    val gy = map.terrainHeight(x, z)
    val y = gy + (if (randomY) 0.8f + random.nextFloat() * 5.2f else 0.7f + random.nextFloat() * 2.5f)
    particles.add(
      ParticleEntity(
        x = x, y = y, z = z,
        vx = (random.nextFloat() - 0.5f) * 0.45f,
        vy = 0.14f + random.nextFloat() * 0.24f,
        vz = (random.nextFloat() - 0.5f) * 0.45f,
        r = 1.0f, g = 0.94f, b = 0.65f,
        size = 0.055f + random.nextFloat() * 0.05f,
        maxAge = 4.5f + random.nextFloat() * 3.5f,
        gravity = 0f,
        isAmbientMote = true,
      )
    )
  }

  private fun spawnDustPuff(x: Float, y: Float, z: Float) {
    for (i in 0 until 3) {
      particles.add(
        ParticleEntity(
          x = x + (random.nextFloat() - 0.5f) * 0.35f,
          y = y,
          z = z + (random.nextFloat() - 0.5f) * 0.35f,
          vx = (random.nextFloat() - 0.5f) * 0.8f,
          vy = 0.65f + random.nextFloat() * 0.6f,
          vz = (random.nextFloat() - 0.5f) * 0.8f,
          r = 0.92f, g = 0.87f, b = 0.73f,
          size = 0.11f + random.nextFloat() * 0.08f,
          maxAge = 0.48f,
          gravity = 0.5f,
        )
      )
    }
  }

  private fun spawnWaterRing(x: Float, y: Float, z: Float) {
    particles.add(
      ParticleEntity(
        x = x, y = y, z = z,
        vx = 0f, vy = 0f, vz = 0f,
        r = 0.95f, g = 0.99f, b = 1.0f,
        size = 0.45f,
        maxAge = 1.15f,
        gravity = 0f,
        isWaterRing = true,
      )
    )
  }

  private fun spawnMuzzleSmoke(pos: Vec3) {
    spawnImpactPuff(pos.x, pos.y, pos.z, 0.96f, 0.93f, 0.86f, 9)
  }

  private fun spawnScoreSparkles(x: Float, y: Float, z: Float) {
    for (i in 0 until 8) {
      val a = (i.toFloat() / 8f) * 2f * PI.toFloat()
      particles.add(
        ParticleEntity(
          x = x + cos(a) * 0.25f,
          y = y,
          z = z + sin(a) * 0.25f,
          vx = cos(a) * 1.15f,
          vy = 1.9f + random.nextFloat() * 1.1f,
          vz = sin(a) * 1.15f,
          r = 1.0f, g = 0.86f, b = 0.28f,
          size = 0.11f + random.nextFloat() * 0.05f,
          maxAge = 0.85f,
          gravity = 0.9f,
          isScoreSparkle = true,
        )
      )
    }
  }

  private fun spawnImpactPuff(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, count: Int) {
    for (i in 0 until count) {
      val a = random.nextFloat() * 2f * PI.toFloat()
      val spd = 1.2f + random.nextFloat() * 3.8f
      particles.add(
        ParticleEntity(
          x = x, y = y, z = z,
          vx = cos(a) * spd,
          vy = 1.8f + random.nextFloat() * 3.5f,
          vz = sin(a) * spd,
          r = r, g = g, b = b,
          size = 0.14f + random.nextFloat() * 0.18f,
          maxAge = 0.55f + random.nextFloat() * 0.55f,
          gravity = 4.2f,
        )
      )
    }
  }

  private fun spawnButterfly() {
    val a = random.nextFloat() * 6.28f
    val r = 2f + random.nextFloat() * 19f
    val x = cos(a) * r
    val z = sin(a) * r
    val gy = map.terrainHeight(x, z)
    val palette = when (random.nextInt(3)) {
      0 -> Triple(1.0f, 0.88f, 0.34f) // warm gold
      1 -> Triple(0.64f, 0.88f, 1.0f) // sky blue
      else -> Triple(1.0f, 0.66f, 0.56f) // soft coral
    }
    particles.add(
      ParticleEntity(
        x = x, y = gy + 0.9f + random.nextFloat() * 1.6f, z = z,
        vx = (random.nextFloat() - 0.5f) * 1.3f,
        vy = 0f,
        vz = (random.nextFloat() - 0.5f) * 1.3f,
        r = palette.first, g = palette.second, b = palette.third,
        size = 0.085f + random.nextFloat() * 0.03f,
        maxAge = 6.5f + random.nextFloat() * 4.5f,
        gravity = 0f,
        isButterfly = true,
      )
    )
  }

  private fun spawnSleepOrb(x: Float, y: Float, z: Float) {
    particles.add(
      ParticleEntity(
        x = x + (random.nextFloat() - 0.5f) * 0.14f,
        y = y,
        z = z + (random.nextFloat() - 0.5f) * 0.14f,
        vx = (random.nextFloat() - 0.5f) * 0.16f,
        vy = 0.52f,
        vz = (random.nextFloat() - 0.5f) * 0.16f,
        r = 0.86f, g = 0.90f, b = 1.0f,
        size = 0.09f + random.nextFloat() * 0.04f,
        maxAge = 1.85f,
        gravity = 0f,
        isSleepOrb = true,
      )
    )
  }

  private fun spawnCalmRing(x: Float, y: Float, z: Float) {
    particles.add(
      ParticleEntity(
        x = x, y = y, z = z,
        vx = 0f, vy = 0f, vz = 0f,
        r = 0.62f, g = 0.92f, b = 0.66f,
        size = 0.55f,
        maxAge = 1.5f,
        gravity = 0f,
        isCalmRing = true,
      )
    )
  }

  private fun spawnGrassNibble(x: Float, y: Float, z: Float) {
    for (i in 0 until 2) {
      particles.add(
        ParticleEntity(
          x = x + (random.nextFloat() - 0.5f) * 0.2f,
          y = y,
          z = z + (random.nextFloat() - 0.5f) * 0.2f,
          vx = (random.nextFloat() - 0.5f) * 0.9f,
          vy = 0.7f + random.nextFloat() * 0.6f,
          vz = (random.nextFloat() - 0.5f) * 0.9f,
          r = 0.44f, g = 0.76f, b = 0.34f,
          size = 0.055f,
          maxAge = 0.42f,
          gravity = 4.0f,
        )
      )
    }
  }

  private fun updateParticles(dt: Float) {
    var i = particles.size - 1
    while (i >= 0) {
      val p = particles[i]
      p.age += dt
      if (p.age >= p.maxAge) {
        particles.removeAt(i)
      } else if (p.isAmbientMote) {
        p.x += (p.vx + sin(worldTime * 0.9f + i) * 0.18f) * dt
        p.y += p.vy * dt
        p.z += p.vz * dt
      } else if (p.isButterfly) {
        val turn = worldTime * 1.4f + i * 1.7f
        p.x += (p.vx + sin(turn) * 0.65f) * dt
        p.y += sin(worldTime * 3.8f + i) * 0.42f * dt
        p.z += (p.vz + cos(turn * 0.85f) * 0.65f) * dt
      } else if (p.isSleepOrb) {
        p.x += (p.vx + sin(worldTime * 2.6f + i) * 0.22f) * dt
        p.y += p.vy * dt
        p.z += (p.vz + cos(worldTime * 2.2f + i) * 0.18f) * dt
      } else if (!p.isWaterRing && !p.isCalmRing) {
        p.vy -= p.gravity * dt
        p.x += p.vx * dt
        p.y += p.vy * dt
        p.z += p.vz * dt
      }
      i--
    }
  }

  private fun updateClouds(dt: Float) {
    for (c in map.clouds) {
      c.x += c.speed * dt
      if (c.x > 60f) c.x = -60f
    }
  }

  fun toHudSnapshot(): HudSnapshot {
    val player = getPlayerAnimal()
    return HudSnapshot(
      mode = mode,
      phase = phase,
      species = currentSpecies,
      timeRemainingSeconds = timeRemaining,
      remainingAnimals = animals.count { it.alive },
      totalAnimals = initialHerdSize,
      playerAction = player?.action ?: AnimalAction.IDLE,
      isRunning = runHeld,
      isPlayerInWater = player?.isInWater ?: false,
      isScoping = scopeHeld,
      hunterAmmoLeft = hunterAmmoLeft,
      hunterShotsFired = hunter.shotsFired,
      shotPulseId = shotPulseId,
      shotHitResult = shotHitResult,
      isMuted = isMuted,
      roundStats = lastStats,
      roundNumber = roundNumber,
      hunterAimWarning = (mode == GameMode.ANIMAL && hunter.state == HunterState.AIM),
      hunterAlertLevel = if (mode == GameMode.ANIMAL) hunter.alertLevel else 0f,
      score = score,
      grazePoints = grazePointsEarned,
      grazeProgress = (grazeAccumSec / GameConfig.GRAZE_POINT_INTERVAL_SECONDS).coerceIn(0f, 1f),
      scorePulseId = scorePulseId,
      isOnlineMatch = isOnlineMatch,
      onlineRole = localOnlineRole,
    )
  }
}
