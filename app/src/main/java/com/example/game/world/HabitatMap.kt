package com.example.game.world

import com.example.game.core.AnimalSpecies
import com.example.game.core.GameConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class PropKind {
  PINE_TREE,
  ROUND_TREE,
  ROCK,
  BUSH,
  CHICKEN_COOP,
  HAY_BALE,
  BARN_DISTANT,
  WATER_TROUGH,
  REED_CLUSTER,
  LILY_PAD,
  WOOD_LOG,
  FENCE_POST_RUN,
  MUSHROOM_CLUSTER,
  SUNFLOWER,
  SIGNPOST,
  STEPPING_STONE,
  WOODEN_CRATE,
  CAMP_LANTERN,
  DISTANT_MOUNTAIN,
}

data class MapProp(
  val kind: PropKind,
  val x: Float,
  val y: Float,
  val z: Float,
  val yaw: Float,
  val scale: Float,
  val blocksLos: Boolean,
  val colliderRadius: Float,
)

data class FlowerCluster(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  val scale: Float,
  val yaw: Float,
)

data class GrassTuft(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  val scale: Float,
  val yaw: Float,
)

data class CloudProp(
  var x: Float,
  val y: Float,
  var z: Float,
  val scale: Float,
  val speed: Float,
)

data class MapObstacle(
  val x: Float,
  val z: Float,
  val radius: Float,
  val blocksLos: Boolean,
)

/**
 * Single loaded habitat map with lush ground cover: grass tufts, flower patches,
 * stepping stones, mushrooms, sunflowers, signposts, landmarks, water basin, and clouds.
 */
class HabitatMap(
  val config: HabitatConfig,
  val seed: Long,
) {
  val props = ArrayList<MapProp>()
  val obstacles = ArrayList<MapObstacle>()
  val flowers = ArrayList<FlowerCluster>()
  val grassTufts = ArrayList<GrassTuft>()
  val clouds = ArrayList<CloudProp>()
  val pointsOfInterest = ArrayList<Pair<Float, Float>>() // landmarks for smart herd gathering

  private val phaseA: Float
  private val phaseB: Float
  private val phaseC: Float

  init {
    val rng = Random(seed)
    phaseA = rng.nextFloat() * 6.28f
    phaseB = rng.nextFloat() * 6.28f
    phaseC = rng.nextFloat() * 6.28f
    populateWorld(rng)
  }

  fun terrainHeight(x: Float, z: Float): Float {
    val dist = hypot(x, z)
    val rimLift = if (dist > GameConfig.PLAYABLE_RADIUS) {
      val t = (dist - GameConfig.PLAYABLE_RADIUS) / 10f
      t * t * 3.8f
    } else 0f

    val f = config.hillFreq
    val h = config.hillHeight
    var y = (sin(x * f + phaseA) * cos(z * f * 0.9f + phaseB) * 0.65f +
      sin((x + z) * f * 0.55f + phaseC) * 0.35f) * h

    val centerFlat = ((dist - 4f) / 12f).coerceIn(0f, 1f)
    y *= (0.35f + 0.65f * centerFlat)

    // Carve smooth shallow pond basin for Duck Pond inside dry elevated grassy banks
    if (config.hasWater) {
      val nx = (x - config.pondCenterX) / config.pondRadiusX
      val nz = (z - config.pondCenterZ) / config.pondRadiusZ
      val pd = sqrt(nx * nx + nz * nz)
      val bankY = config.waterLevel + 0.48f + (y * 0.55f).coerceAtLeast(0f)
      if (pd < 1.38f) {
        val t = ((pd - 0.72f) / 0.66f).coerceIn(0f, 1f)
        val smoothT = t * t * (3f - 2f * t)
        val bedY = config.waterLevel - 0.65f
        return bedY + (bankY - bedY) * smoothT + rimLift
      }
      return bankY + rimLift
    }

    if (config.species == AnimalSpecies.GOAT) {
      val mound1 = kotlin.math.exp(-((x - 7f) * (x - 7f) + (z + 6f) * (z + 6f)) / 65f) * 2.3f
      val mound2 = kotlin.math.exp(-((x + 9f) * (x + 9f) + (z - 5f) * (z - 5f)) / 52f) * 1.85f
      y += mound1 + mound2
    }

    return y + rimLift
  }

  fun isInWater(x: Float, z: Float): Boolean {
    if (!config.hasWater) return false
    val nx = (x - config.pondCenterX) / config.pondRadiusX
    val nz = (z - config.pondCenterZ) / config.pondRadiusZ
    if (nx * nx + nz * nz > 1.15f) return false
    return terrainHeight(x, z) < config.waterLevel - 0.08f
  }

  fun waterSurfaceOrGroundY(x: Float, z: Float): Float {
    val g = terrainHeight(x, z)
    return if (config.hasWater && g < config.waterLevel - 0.06f) config.waterLevel - 0.06f else g
  }

  fun hasLineOfSight(x1: Float, z1: Float, x2: Float, z2: Float): Boolean {
    val dx = x2 - x1
    val dz = z2 - z1
    val lenSq = dx * dx + dz * dz
    if (lenSq < 0.01f) return true
    for (obs in obstacles) {
      if (!obs.blocksLos) continue
      val t = (((obs.x - x1) * dx + (obs.z - z1) * dz) / lenSq).coerceIn(0f, 1f)
      val px = x1 + dx * t
      val pz = z1 + dz * t
      val distSq = (obs.x - px) * (obs.x - px) + (obs.z - pz) * (obs.z - pz)
      if (distSq < obs.radius * obs.radius) return false
    }
    return true
  }

  fun resolveCollision(x: Float, z: Float, entityRadius: Float): Pair<Float, Float> {
    var rx = x
    var rz = z
    for (obs in obstacles) {
      val dx = rx - obs.x
      val dz = rz - obs.z
      val minDist = obs.radius + entityRadius
      val dSq = dx * dx + dz * dz
      if (dSq < minDist * minDist) {
        val d = sqrt(dSq).coerceAtLeast(1e-4f)
        val push = minDist - d
        rx += (dx / d) * push
        rz += (dz / d) * push
      }
    }
    val distFromCenter = hypot(rx, rz)
    val maxR = GameConfig.PLAYABLE_RADIUS - entityRadius
    if (distFromCenter > maxR) {
      val s = maxR / distFromCenter
      rx *= s
      rz *= s
    }
    return rx to rz
  }

  private fun addProp(kind: PropKind, x: Float, z: Float, yaw: Float, scale: Float, blocksLos: Boolean, colliderR: Float) {
    val y = terrainHeight(x, z)
    props.add(MapProp(kind, x, y, z, yaw, scale, blocksLos, colliderR))
    if (colliderR > 0f) {
      obstacles.add(MapObstacle(x, z, colliderR, blocksLos))
    }
  }

  private fun populateWorld(rng: Random) {
    // 0. Painterly layered distant mountain/hill horizon ring (eliminates empty edge void!)
    val mtnCount = 14
    for (i in 0 until mtnCount) {
      val a = (i.toFloat() / mtnCount) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * 0.18f
      val r = 47f + rng.nextFloat() * 14f
      val mx = cos(a) * r
      val mz = sin(a) * r
      val sc = 1.0f + rng.nextFloat() * 0.85f
      props.add(MapProp(PropKind.DISTANT_MOUNTAIN, mx, -1.6f, mz, rng.nextFloat() * 6.28f, sc, false, 0f))
    }

    // 1. Rich scenic layered perimeter ring of trees (double depth ring!)
    val treeCount = when (config.species) {
      AnimalSpecies.DEER -> 48
      AnimalSpecies.SHEEP -> 38
      AnimalSpecies.GOAT -> 34
      AnimalSpecies.COW -> 32
      AnimalSpecies.CHICKEN -> 30
      AnimalSpecies.DUCK -> 36
    }
    for (i in 0 until treeCount) {
      val angle = (i.toFloat() / treeCount) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * 0.22f
      val ringLayer = if (i % 3 == 0) 6.5f else 0f
      val radius = GameConfig.PLAYABLE_RADIUS + 1.0f + ringLayer + rng.nextFloat() * 7.5f
      val tx = cos(angle) * radius
      val tz = sin(angle) * radius
      val kind = when (config.species) {
        AnimalSpecies.GOAT, AnimalSpecies.SHEEP -> if (rng.nextFloat() < 0.72f) PropKind.PINE_TREE else PropKind.ROUND_TREE
        AnimalSpecies.DEER -> if (rng.nextFloat() < 0.58f) PropKind.PINE_TREE else PropKind.ROUND_TREE
        else -> if (rng.nextFloat() < 0.25f) PropKind.PINE_TREE else PropKind.ROUND_TREE
      }
      addProp(kind, tx, tz, rng.nextFloat() * 6.28f, 0.92f + rng.nextFloat() * 0.85f, true, 0f)
    }

    // 2. Signature landmarks, cozy camp props & AI Points of Interest
    when (config.species) {
      AnimalSpecies.SHEEP -> {
        addFenceRing(28.2f, 18)
        addProp(PropKind.SIGNPOST, 11f, -15f, -0.5f, 1.05f, false, 0.4f)
        addProp(PropKind.HAY_BALE, -16f, -10f, 0.4f, 1.08f, true, 0.95f)
        addProp(PropKind.HAY_BALE, -14.2f, -12.0f, 1.3f, 0.96f, true, 0.85f)
        addProp(PropKind.HAY_BALE, 13.5f, 13.5f, 2.2f, 1.0f, true, 0.9f)
        addProp(PropKind.WOODEN_CRATE, -12.5f, -9.2f, 0.6f, 1.05f, false, 0.65f)
        addProp(PropKind.CAMP_LANTERN, 7.5f, -13f, 0f, 1.0f, false, 0.3f)
        addProp(PropKind.CAMP_LANTERN, -9f, 12.5f, 0.4f, 1.0f, false, 0.3f)
        addProp(PropKind.WATER_TROUGH, 12f, -12.5f, 0.7f, 1.0f, false, 1.0f)
        addProp(PropKind.ROCK, 15f, 11f, 2.1f, 1.15f, false, 1.0f)
        addProp(PropKind.BUSH, -10f, 14f, 0f, 1.3f, false, 0.75f)
        addProp(PropKind.BUSH, 12f, -15f, 1.4f, 1.2f, false, 0.7f)
        addProp(PropKind.BUSH, -18f, 5f, 0.9f, 1.25f, false, 0.75f)
        addProp(PropKind.ROUND_TREE, 18f, -5f, 0.4f, 1.2f, true, 0.75f)
        scatterProp(rng, PropKind.BUSH, 10, 12f, 25f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 16, 6f, 24f)
        scatterProp(rng, PropKind.STEPPING_STONE, 20, 3f, 23f)
        pointsOfInterest.addAll(listOf(-14f to -10f, 11f to -12f, 12f to 12f, -8f to 11f, 0f to 2f))
      }
      AnimalSpecies.GOAT -> {
        val rocks = arrayOf(
          Triple(10f, -9f, 1.42f), Triple(-12f, 7f, 1.55f), Triple(-4f, -14f, 1.3f),
          Triple(14f, 10f, 1.3f), Triple(-16f, -9f, 1.45f), Triple(5f, 15f, 1.2f),
          Triple(17f, 2f, 1.15f), Triple(-8f, -18f, 1.35f), Triple(-10f, -10f, 1.05f),
        )
        for ((rx, rz, rs) in rocks) {
          addProp(PropKind.ROCK, rx, rz, rng.nextFloat() * 6.28f, rs, true, 1.15f * rs)
        }
        addProp(PropKind.PINE_TREE, 17f, -4f, 0f, 1.25f, true, 0.7f)
        addProp(PropKind.PINE_TREE, -18f, 2f, 1.2f, 1.3f, true, 0.7f)
        addProp(PropKind.WOODEN_CRATE, 3f, 14f, 0.5f, 1.0f, false, 0.6f)
        addProp(PropKind.CAMP_LANTERN, 1.2f, 15.5f, 0f, 1.0f, false, 0.3f)
        addProp(PropKind.SIGNPOST, 0f, 17f, 3.14f, 1.05f, false, 0.4f)
        scatterProp(rng, PropKind.BUSH, 14, 9f, 25f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 10, 7f, 23f)
        scatterProp(rng, PropKind.STEPPING_STONE, 24, 4f, 24f)
        pointsOfInterest.addAll(listOf(8f to -7f, -10f to 6f, -4f to -11f, 11f to 8f, 0f to 0f))
      }
      AnimalSpecies.COW -> {
        addFenceRing(28.0f, 18)
        addProp(PropKind.BARN_DISTANT, 0f, -31.5f, 0f, 1.24f, false, 0f)
        addProp(PropKind.WATER_TROUGH, -11f, -9f, 0.4f, 1.2f, false, 1.1f)
        addProp(PropKind.ROUND_TREE, 14f, -10f, 0.5f, 1.48f, true, 0.8f)
        addProp(PropKind.ROUND_TREE, -15f, 12f, 2.0f, 1.38f, true, 0.75f)
        addProp(PropKind.HAY_BALE, 11f, 12f, 0.8f, 1.2f, true, 1.0f)
        addProp(PropKind.HAY_BALE, 13.4f, 10.6f, 1.7f, 1.08f, true, 0.9f)
        addProp(PropKind.HAY_BALE, -14f, -12f, 0.2f, 1.05f, true, 0.9f)
        addProp(PropKind.WOODEN_CRATE, -13f, -8.5f, 1.1f, 1.1f, false, 0.65f)
        addProp(PropKind.CAMP_LANTERN, 5f, -16f, 0f, 1.05f, false, 0.3f)
        addProp(PropKind.SIGNPOST, 6f, -17f, -0.3f, 1.05f, false, 0.4f)
        scatterProp(rng, PropKind.BUSH, 14, 10f, 25f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 12, 8f, 24f)
        scatterProp(rng, PropKind.STEPPING_STONE, 22, 4f, 23f)
        pointsOfInterest.addAll(listOf(-9f to -8f, 10f to 10f, -12f to 10f, 11f to -8f, 0f to 2f))
      }
      AnimalSpecies.CHICKEN -> {
        addFenceRing(26.5f, 18)
        addProp(PropKind.CHICKEN_COOP, -12.5f, -11.5f, 0.72f, 1.35f, true, 2.5f)
        addProp(PropKind.WOODEN_CRATE, -9.2f, -13f, 0.4f, 1.1f, false, 0.6f)
        addProp(PropKind.HAY_BALE, 12f, -10f, 0.3f, 1.1f, true, 0.95f)
        addProp(PropKind.HAY_BALE, 14.5f, -8.5f, 1.1f, 0.95f, true, 0.85f)
        addProp(PropKind.HAY_BALE, -13f, 11f, 2.1f, 1.05f, true, 0.9f)
        addProp(PropKind.WATER_TROUGH, 9f, 11f, -0.5f, 0.86f, false, 0.75f)
        addProp(PropKind.CAMP_LANTERN, -7f, -13.5f, 0.3f, 1.0f, false, 0.3f)
        addProp(PropKind.SIGNPOST, -8f, -15f, 0.4f, 1.0f, false, 0.35f)
        scatterProp(rng, PropKind.SUNFLOWER, 22, 9f, 24f)
        scatterProp(rng, PropKind.BUSH, 10, 11f, 24f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 10, 6f, 22f)
        scatterProp(rng, PropKind.STEPPING_STONE, 20, 3f, 22f)
        pointsOfInterest.addAll(listOf(-9f to -9f, 10f to -8f, 8f to 9f, -10f to 9f, 0f to 0f))
      }
      AnimalSpecies.DUCK -> {
        for (i in 0 until 34) {
          val a = (i.toFloat() / 34f) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * 0.25f
          if (rng.nextFloat() < 0.16f) continue
          val rx = config.pondCenterX + cos(a) * (config.pondRadiusX * (0.85f + rng.nextFloat() * 0.22f))
          val rz = config.pondCenterZ + sin(a) * (config.pondRadiusZ * (0.85f + rng.nextFloat() * 0.22f))
          addProp(PropKind.REED_CLUSTER, rx, rz, rng.nextFloat() * 6.28f, 0.95f + rng.nextFloat() * 0.65f, false, 0f)
        }
        for (i in 0 until 26) {
          val a = rng.nextFloat() * 6.28f
          val r = 0.18f + rng.nextFloat() * 0.65f
          val lx = config.pondCenterX + cos(a) * config.pondRadiusX * r
          val lz = config.pondCenterZ + sin(a) * config.pondRadiusZ * r
          props.add(MapProp(PropKind.LILY_PAD, lx, config.waterLevel + 0.03f, lz, rng.nextFloat() * 6.28f, 0.78f + rng.nextFloat() * 0.65f, false, 0f))
        }
        addProp(PropKind.ROCK, -15f, -10f, 1.0f, 1.25f, false, 1.0f)
        addProp(PropKind.ROUND_TREE, 16f, 9f, 0.3f, 1.38f, true, 0.75f)
        addProp(PropKind.WOOD_LOG, -14f, 10f, 0.9f, 1.15f, false, 0.8f)
        addProp(PropKind.CAMP_LANTERN, 11.5f, -10f, 0.2f, 1.0f, false, 0.3f)
        addProp(PropKind.WOODEN_CRATE, 13f, -11.5f, 0.8f, 1.0f, false, 0.6f)
        scatterProp(rng, PropKind.BUSH, 14, 13f, 25f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 12, 12f, 24f)
        scatterProp(rng, PropKind.STEPPING_STONE, 20, 10.5f, 23f)
        pointsOfInterest.addAll(listOf(0f to 0f, 5f to -3f, -5f to 4f, 12f to -9f, -11f to 8f))
      }
      AnimalSpecies.DEER -> {
        addProp(PropKind.WOOD_LOG, -11f, -9f, 0.6f, 1.3f, false, 0.9f)
        addProp(PropKind.WOOD_LOG, 12f, 10f, 2.2f, 1.2f, false, 0.85f)
        addProp(PropKind.WOOD_LOG, -16f, 4f, 1.2f, 1.1f, false, 0.75f)
        addProp(PropKind.ROUND_TREE, 14f, -11f, 0.4f, 1.38f, true, 0.72f)
        addProp(PropKind.PINE_TREE, -15f, 10f, 1.1f, 1.32f, true, 0.72f)
        addProp(PropKind.ROCK, 4f, -15f, 0.9f, 1.22f, true, 1.1f)
        addProp(PropKind.CAMP_LANTERN, -9f, -11f, 0f, 1.0f, false, 0.3f)
        addProp(PropKind.BUSH, -14f, 2f, 0.2f, 1.3f, false, 0.65f)
        scatterProp(rng, PropKind.MUSHROOM_CLUSTER, 26, 5f, 24f)
        scatterProp(rng, PropKind.BUSH, 14, 9f, 24f)
        scatterProp(rng, PropKind.STEPPING_STONE, 18, 4f, 23f)
        pointsOfInterest.addAll(listOf(-9f to -7f, 10f to 8f, 12f to -9f, -12f to 8f, 2f to -12f, 0f to 0f))
      }
    }

    // 3. Dense lush organic swaying GRASS TUFTS (fills every corner beautifully!)
    val grassCount = when (config.species) {
      AnimalSpecies.GOAT -> 220
      AnimalSpecies.CHICKEN -> 240
      else -> 320
    }
    var gp = 0
    var ga = 0
    while (gp < grassCount && ga < grassCount * 4) {
      ga++
      val a = rng.nextFloat() * 6.28f
      val r = 1.0f + sqrt(rng.nextFloat()) * (GameConfig.PLAYABLE_RADIUS - 1.2f)
      val gx = cos(a) * r
      val gz = sin(a) * r
      if (config.hasWater && isInWater(gx, gz)) continue
      val col = config.grassColors[rng.nextInt(config.grassColors.size)]
      grassTufts.add(GrassTuft(gx, terrainHeight(gx, gz), gz, col, 0.78f + rng.nextFloat() * 0.78f, rng.nextFloat() * 6.28f))
      gp++
    }

    // 4. Abundant colorful swaying WILDFLOWER CLUSTERS
    val flowerCount = when (config.species) {
      AnimalSpecies.SHEEP -> 150
      AnimalSpecies.DEER -> 125
      AnimalSpecies.COW -> 118
      AnimalSpecies.DUCK -> 98
      AnimalSpecies.CHICKEN -> 92
      AnimalSpecies.GOAT -> 84
    }
    var placed = 0
    var attempts = 0
    while (placed < flowerCount && attempts < flowerCount * 4) {
      attempts++
      val a = rng.nextFloat() * 6.28f
      val r = 1.5f + sqrt(rng.nextFloat()) * (GameConfig.PLAYABLE_RADIUS - 1.8f)
      val fx = cos(a) * r
      val fz = sin(a) * r
      if (config.hasWater && isInWater(fx, fz)) continue
      val col = config.flowerColors[rng.nextInt(config.flowerColors.size)]
      flowers.add(FlowerCluster(fx, terrainHeight(fx, fz), fz, col, 0.88f + rng.nextFloat() * 0.68f, rng.nextFloat() * 6.28f))
      placed++
    }

    // 5. Drifting fluffy layered clouds overhead
    for (i in 0 until 15) {
      clouds.add(
        CloudProp(
          x = (rng.nextFloat() - 0.5f) * 124f,
          y = 18f + rng.nextFloat() * 12f,
          z = (rng.nextFloat() - 0.5f) * 124f,
          scale = 1.3f + rng.nextFloat() * 1.75f,
          speed = 0.52f + rng.nextFloat() * 0.72f,
        )
      )
    }
  }

  private fun scatterProp(rng: Random, kind: PropKind, count: Int, minR: Float, maxR: Float) {
    var n = 0; var tries = 0
    while (n < count && tries < count * 5) {
      tries++
      val a = rng.nextFloat() * 6.28f
      val r = minR + rng.nextFloat() * (maxR - minR)
      val x = cos(a) * r
      val z = sin(a) * r
      if (config.hasWater && isInWater(x, z)) continue
      val scale = 0.75f + rng.nextFloat() * 0.55f
      props.add(MapProp(kind, x, terrainHeight(x, z), z, rng.nextFloat() * 6.28f, scale, false, 0f))
      n++
    }
  }

  private fun addFenceRing(radius: Float, segments: Int) {
    for (i in 0 until segments) {
      val a = (i.toFloat() / segments) * 2f * PI.toFloat()
      val fx = cos(a) * radius
      val fz = sin(a) * radius
      val yaw = -a + (PI * 0.5).toFloat()
      props.add(MapProp(PropKind.FENCE_POST_RUN, fx, terrainHeight(fx, fz), fz, yaw, 1.0f, false, 0f))
    }
  }
}
