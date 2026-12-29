package com.example

import com.example.game.ai.HunterAI
import com.example.game.ai.ObservableAnimalSnapshot
import com.example.game.core.AnimalAction
import com.example.game.core.AnimalSpecies
import com.example.game.core.GameConfig
import com.example.game.core.GamePhase
import com.example.game.core.GameSimulation
import com.example.game.core.HunterEntity
import com.example.game.core.RoundSelector
import com.example.game.world.HabitatCatalog
import com.example.game.world.HabitatMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WildguiseCoreTest {

  @Test
  fun roundSelector_neverRepeatsConsecutiveSpecies() {
    val selector = RoundSelector(Random(42))
    var prev = selector.nextSpecies()
    repeat(120) {
      val next = selector.nextSpecies()
      assertNotEquals("Same species repeated consecutively: $next", prev, next)
      prev = next
    }
  }

  @Test
  fun observableSnapshot_containsNoPlayerIdentityFields() {
    val fieldNames = ObservableAnimalSnapshot::class.java.declaredFields.map { it.name.lowercase() }
    assertFalse("Snapshot must not leak isPlayer!", fieldNames.any { it.contains("player") })
    assertFalse("Snapshot must not leak control source!", fieldNames.any { it.contains("human") || it.contains("input") || it.contains("npc") })
  }

  @Test
  fun hunterAI_treatsIdenticalBehaviorSymmetrically() {
    val species = AnimalSpecies.SHEEP
    val map = HabitatMap(HabitatCatalog.forSpecies(species), 99L)
    val hunter = HunterEntity(x = 0f, y = 0f, z = 14f, yaw = Math.PI.toFloat())
    val ai = HunterAI(Random(123))
    ai.reset(map, hunter)
    hunter.state = com.example.game.core.HunterState.OBSERVE
    hunter.patrolX = 0f
    hunter.patrolZ = 14f

    // Place 8 calm idle/resting animals + 2 isolated fast runners at symmetrical positions
    // (2/10 = 20% running < 25% group threshold, so BOTH isolated runners stand out equally!)
    val base = listOf(
      ObservableAnimalSnapshot(1, 0f, 0f, 2f, 0f, 0f, AnimalAction.IDLE, 3f, false, 0f),
      ObservableAnimalSnapshot(2, 1.5f, 0f, 1.5f, 0f, 0f, AnimalAction.IDLE, 4f, false, 0f),
      ObservableAnimalSnapshot(3, -1.5f, 0f, 1.5f, 0f, 0f, AnimalAction.IDLE, 5f, false, 0f),
      ObservableAnimalSnapshot(4, 0f, 0f, 0f, 0f, 0f, AnimalAction.REST, 2f, false, 0f),
      ObservableAnimalSnapshot(5, 0.8f, 0f, -0.8f, 0f, 0f, AnimalAction.IDLE, 2f, false, 0f),
      ObservableAnimalSnapshot(6, -0.8f, 0f, -0.8f, 0f, 0f, AnimalAction.IDLE, 2f, false, 0f),
      ObservableAnimalSnapshot(7, 2.2f, 0f, 0.4f, 0f, 0f, AnimalAction.IDLE, 2f, false, 0f),
      ObservableAnimalSnapshot(8, -2.2f, 0f, 0.4f, 0f, 0f, AnimalAction.REST, 2f, false, 0f),
      ObservableAnimalSnapshot(10, -10.0f, 0f, 3f, 0.5f, species.baseRunSpeed, AnimalAction.RUN, 1f, false, 1f),
      ObservableAnimalSnapshot(20, 10.0f, 0f, 3f, -0.5f, species.baseRunSpeed, AnimalAction.RUN, 1f, false, 1f),
    )

    repeat(40) {
      hunter.yaw = Math.PI.toFloat()
      hunter.lookYawOffset = 0f
      hunter.state = com.example.game.core.HunterState.OBSERVE
      ai.update(hunter, base, map, species.baseWalkSpeed, species.baseRunSpeed, 0.05f)
    }

    val calmSus = ai.getSuspicion(1)
    val runnerASus = ai.getSuspicion(10)
    val runnerBSus = ai.getSuspicion(20)
    assertTrue("Running isolated animal A should accrue suspicion (was $runnerASus vs calm $calmSus)", runnerASus > calmSus + 0.25f)
    assertTrue("Running isolated animal B should accrue suspicion (was $runnerBSus vs calm $calmSus)", runnerBSus > calmSus + 0.25f)
    assertTrue("Symmetrical runners must accrue comparable suspicion ($runnerASus vs $runnerBSus)", kotlin.math.abs(runnerASus - runnerBSus) < 0.20f)
  }

  @Test
  fun simulation_victoryWhenTimerExpires() {
    val sim = GameSimulation(random = Random(7))
    sim.setupRound(AnimalSpecies.SHEEP, startImmediately = true)
    assertEquals(GamePhase.PLAYING, sim.phase)

    // Keep player calm inside herd while stepping full 180s
    // Use reflection-safe public step; to ensure deterministic victory check timer decrement cleanly
    val field = sim.javaClass.getDeclaredField("timeRemaining")
    field.isAccessible = true
    field.setFloat(sim, 0.04f)
    sim.step(0.05f)

    assertEquals(GamePhase.VICTORY, sim.phase)
    assertNotNull(sim.toHudSnapshot().roundStats)
    assertTrue(sim.toHudSnapshot().roundStats!!.playerWon)
  }

  @Test
  fun simulation_npcHitContinuesRound_playerHitEndsRound() {
    val sim = GameSimulation(random = Random(11))
    sim.setupRound(AnimalSpecies.CHICKEN, startImmediately = true)
    val startAlive = sim.animals.count { it.alive }
    val npc = sim.animals.first { !it.isPlayerControlled }
    val player = sim.getPlayerAnimal()!!

    // Invoke internal handleAnimalHit to verify NPC vs Player round outcome deterministically
    val method = sim.javaClass.getDeclaredMethod("handleAnimalHit", npc.javaClass)
    method.isAccessible = true
    method.invoke(sim, npc)

    assertEquals(GamePhase.PLAYING, sim.phase)
    assertEquals(startAlive - 1, sim.animals.count { it.alive })
    assertEquals(1, sim.hunter.npcsHit)

    method.invoke(sim, player)
    assertEquals(GamePhase.DEFEAT, sim.phase)
    assertFalse(sim.toHudSnapshot().roundStats!!.playerWon)
  }

  @Test
  fun duckPond_hasWalkableWaterBasinAndShore() {
    val map = HabitatMap(HabitatCatalog.forSpecies(AnimalSpecies.DUCK), 55L)
    assertTrue("Center of Duck Pond should be water", map.isInWater(0f, 0f))
    assertFalse("Outer meadow bank should be dry land", map.isInWater(20f, 20f))
  }

  @Test
  fun manualPlayerActions_toggleAndDoNotAutoStart() {
    val sim = GameSimulation(random = Random(9))
    sim.setupRound(AnimalSpecies.GOAT, startImmediately = true)
    val player = sim.getPlayerAnimal()!!
    assertEquals(AnimalAction.IDLE, player.action)

    // After idling for 5s, player must STILL be IDLE (never auto-grazing or auto-sleeping!)
    repeat(100) { sim.step(0.05f) }
    assertEquals(AnimalAction.IDLE, player.action)

    // Manual graze button activates GRAZE, pressing again toggles back to IDLE
    sim.triggerManualAction(AnimalAction.GRAZE)
    sim.step(0.05f)
    assertEquals(AnimalAction.GRAZE, player.action)

    sim.triggerManualAction(AnimalAction.GRAZE)
    sim.step(0.05f)
    assertEquals(AnimalAction.IDLE, player.action)
  }

  @Test
  fun hunterMode_hittingImpostorWinsImmediately() {
    val sim = GameSimulation(random = Random(21))
    sim.setupRound(AnimalSpecies.DEER, selectedMode = com.example.game.core.GameMode.HUNTER, startImmediately = true)
    assertEquals(com.example.game.core.GameMode.HUNTER, sim.mode)
    assertEquals(GameConfig.HUNTER_MODE_AMMO, sim.toHudSnapshot().hunterAmmoLeft)

    val impostor = sim.getPlayerAnimal()!!
    val method = sim.javaClass.getDeclaredMethod("handleAnimalHit", impostor.javaClass)
    method.isAccessible = true
    method.invoke(sim, impostor)

    assertEquals(GamePhase.VICTORY, sim.phase)
    assertTrue(sim.toHudSnapshot().roundStats!!.playerWon)
    assertEquals(com.example.game.core.GameMode.HUNTER, sim.toHudSnapshot().roundStats!!.mode)
  }

  @Test
  fun hunterMode_runningOutOfAmmoOnNpcsEndsInDefeat() {
    val sim = GameSimulation(random = Random(31))
    sim.setupRound(AnimalSpecies.COW, selectedMode = com.example.game.core.GameMode.HUNTER, startImmediately = true)
    val npcs = sim.animals.filter { !it.isPlayerControlled }.take(GameConfig.HUNTER_MODE_AMMO)
    val ammoField = sim.javaClass.getDeclaredField("hunterAmmoLeft")
    ammoField.isAccessible = true
    val method = sim.javaClass.getDeclaredMethod("handleAnimalHit", npcs[0].javaClass)
    method.isAccessible = true

    for (i in npcs.indices) {
      val left = ammoField.getInt(sim) - 1
      ammoField.setInt(sim, left)
      method.invoke(sim, npcs[i])
      if (i < npcs.lastIndex) {
        assertEquals(GamePhase.PLAYING, sim.phase)
      }
    }

    assertEquals(GamePhase.DEFEAT, sim.phase)
    assertFalse(sim.toHudSnapshot().roundStats!!.playerWon)
    assertEquals(0, sim.toHudSnapshot().hunterAmmoLeft)
  }

  @Test
  fun hunterMode_timerExpiryEndsInDefeat() {
    val sim = GameSimulation(random = Random(41))
    sim.setupRound(AnimalSpecies.DUCK, selectedMode = com.example.game.core.GameMode.HUNTER, startImmediately = true)
    val field = sim.javaClass.getDeclaredField("timeRemaining")
    field.isAccessible = true
    field.setFloat(sim, 0.03f)
    sim.step(0.05f)

    assertEquals(GamePhase.DEFEAT, sim.phase)
    assertFalse(sim.toHudSnapshot().roundStats!!.playerWon)
  }

  @Test
  fun hunterMode_impostorAiStepsWithoutErrors() {
    val sim = GameSimulation(random = Random(51))
    sim.setupRound(AnimalSpecies.SHEEP, selectedMode = com.example.game.core.GameMode.HUNTER, startImmediately = true)
    val impostor = sim.getPlayerAnimal()!!
    repeat(120) { sim.step(0.05f) }
    assertTrue("Impostor should stay alive while hunter does not shoot", impostor.alive)
    assertTrue("Impostor position must remain finite", impostor.x.isFinite() && impostor.z.isFinite())
  }

  @Test
  fun hunterAI_directlySuspectsGrazingAnimals() {
    val species = AnimalSpecies.SHEEP
    val map = HabitatMap(HabitatCatalog.forSpecies(species), 77L)
    val hunter = HunterEntity(x = 0f, y = 0f, z = 12f, yaw = Math.PI.toFloat())
    val ai = HunterAI(Random(55))
    ai.reset(map, hunter)
    hunter.patrolX = 0f
    hunter.patrolZ = 12f

    // Two animals side-by-side in front of the hunter: #1 is IDLE, #2 is GRAZE
    val snapshots = listOf(
      ObservableAnimalSnapshot(1, -1.5f, 0f, 0f, 0f, 0f, AnimalAction.IDLE, 4f, false, 0f),
      ObservableAnimalSnapshot(2, 1.5f, 0f, 0f, 0f, 0f, AnimalAction.GRAZE, 4f, false, 0f),
      ObservableAnimalSnapshot(3, -3f, 0f, -1f, 0f, 0f, AnimalAction.IDLE, 4f, false, 0f),
      ObservableAnimalSnapshot(4, 3f, 0f, -1f, 0f, 0f, AnimalAction.REST, 4f, false, 0f),
    )

    repeat(30) {
      hunter.yaw = Math.PI.toFloat()
      hunter.lookYawOffset = 0f
      hunter.state = com.example.game.core.HunterState.OBSERVE
      ai.update(hunter, snapshots, map, species.baseWalkSpeed, species.baseRunSpeed, 0.05f)
    }

    val idleSus = ai.getSuspicion(1)
    val grazeSus = ai.getSuspicion(2)
    assertTrue("Grazing animal must directly accrue suspicion over idle (graze=$grazeSus vs idle=$idleSus)", grazeSus > idleSus + 0.30f)
  }

  @Test
  fun simulation_grazingAwardsOnePointEveryTenSeconds() {
    val sim = GameSimulation(random = Random(88))
    sim.setupRound(AnimalSpecies.COW, startImmediately = true)
    // Keep hunter passive so player isn't shot during deterministic scoring test
    fun parkHunter() {
      sim.hunter.x = 26f
      sim.hunter.z = 26f
      sim.hunter.state = com.example.game.core.HunterState.COOLDOWN
      sim.hunter.stateTimer = 99f
    }
    parkHunter()

    sim.triggerManualAction(AnimalAction.GRAZE)
    repeat(202) {
      parkHunter()
      sim.step(0.05f)
    } // 10.1s
    val hud1 = sim.toHudSnapshot()
    assertEquals("Player must still be playing (grazeProgress=${hud1.grazeProgress}, action=${hud1.playerAction})", GamePhase.PLAYING, hud1.phase)
    assertEquals("First 10s of grazing should award 1 point (grazeProgress=${hud1.grazeProgress}, action=${hud1.playerAction})", 1, hud1.score)
    assertEquals(1, hud1.grazePoints)

    repeat(202) {
      parkHunter()
      sim.step(0.05f)
    } // 20.2s total
    val hud2 = sim.toHudSnapshot()
    assertEquals("Second 10s of grazing should award a 2nd point", 2, hud2.score)
    assertEquals(2, hud2.grazePoints)
  }

  @Test
  fun sleepAndRest_calmHunterSuspicionFasterThanIdle() {
    val species = AnimalSpecies.SHEEP
    val map = HabitatMap(HabitatCatalog.forSpecies(species), 91L)
    val hunter = HunterEntity(x = 0f, y = 0f, z = 12f, yaw = Math.PI.toFloat())
    val ai = HunterAI(Random(15))
    ai.reset(map, hunter)
    hunter.patrolX = 0f
    hunter.patrolZ = 12f

    // First build identical grazing suspicion on 3 animals
    val build = listOf(
      ObservableAnimalSnapshot(1, -2f, 0f, 0f, 0f, 0f, AnimalAction.GRAZE, 3f, false, 0f),
      ObservableAnimalSnapshot(2, 0f, 0f, 0f, 0f, 0f, AnimalAction.GRAZE, 3f, false, 0f),
      ObservableAnimalSnapshot(3, 2f, 0f, 0f, 0f, 0f, AnimalAction.GRAZE, 3f, false, 0f),
    )
    repeat(30) {
      hunter.yaw = Math.PI.toFloat()
      hunter.lookYawOffset = 0f
      hunter.state = com.example.game.core.HunterState.OBSERVE
      ai.update(hunter, build, map, species.baseWalkSpeed, species.baseRunSpeed, 0.05f)
    }

    // Now #1 idles, #2 rests, #3 sleeps
    val calm = listOf(
      ObservableAnimalSnapshot(1, -2f, 0f, 0f, 0f, 0f, AnimalAction.IDLE, 3f, false, 0f),
      ObservableAnimalSnapshot(2, 0f, 0f, 0f, 0f, 0f, AnimalAction.REST, 3f, false, 0f),
      ObservableAnimalSnapshot(3, 2f, 0f, 0f, 0f, 0f, AnimalAction.SLEEP, 3f, false, 0f),
    )
    repeat(30) {
      hunter.yaw = Math.PI.toFloat()
      hunter.lookYawOffset = 0f
      hunter.state = com.example.game.core.HunterState.OBSERVE
      ai.update(hunter, calm, map, species.baseWalkSpeed, species.baseRunSpeed, 0.05f)
    }

    val idleSus = ai.getSuspicion(1)
    val restSus = ai.getSuspicion(2)
    val sleepSus = ai.getSuspicion(3)
    assertTrue("REST must calm suspicion faster than IDLE (rest=$restSus vs idle=$idleSus)", restSus < idleSus)
    assertTrue("SLEEP must calm suspicion fastest (sleep=$sleepSus vs rest=$restSus)", sleepSus <= restSus)
  }

  @Test
  fun sleepAction_curlsAnimalHeadAndSpawnsSleepOrbs() {
    val sim = GameSimulation(random = Random(64))
    sim.setupRound(AnimalSpecies.SHEEP, startImmediately = true)
    val player = sim.getPlayerAnimal()!!
    sim.triggerManualAction(AnimalAction.SLEEP)
    repeat(24) { sim.step(0.05f) } // 1.2s
    assertTrue("Sleeping animal should curl head smoothly (sleepCurl=${player.sleepCurl})", player.sleepCurl > 0.7f)
    assertTrue("Sleeping animal should spawn floating Zzz sleep orbs", sim.particles.any { it.isSleepOrb })
  }

  @Test
  fun onlineRound_sameSeedProducesIdenticalInitialHerdAndMap() {
    val simA = GameSimulation(random = Random(1))
    val simB = GameSimulation(random = Random(999))
    simA.setupOnlineRound(AnimalSpecies.GOAT, seed = 424242L, role = com.example.game.core.OnlineRole.ANIMAL)
    simB.setupOnlineRound(AnimalSpecies.GOAT, seed = 424242L, role = com.example.game.core.OnlineRole.HUNTER)

    assertEquals(simA.map.props.size, simB.map.props.size)
    assertEquals(simA.map.pointsOfInterest.size, simB.map.pointsOfInterest.size)
    assertEquals(simA.animals.size, simB.animals.size)
    for (i in simA.animals.indices) {
      assertEquals(simA.animals[i].x, simB.animals[i].x, 0.001f)
      assertEquals(simA.animals[i].z, simB.animals[i].z, 0.001f)
      assertEquals(simA.animals[i].entityKey, simB.animals[i].entityKey)
    }
  }
}
