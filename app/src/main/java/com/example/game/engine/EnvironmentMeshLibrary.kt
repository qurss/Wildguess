package com.example.game.engine

import com.example.game.world.HabitatConfig
import com.example.game.world.HabitatMap
import com.example.game.world.PropKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class EnvironmentMeshSet(
  val terrain: GpuMesh,
  val water: GpuMesh?,
  val propMeshes: Map<PropKind, GpuMesh>,
  val flowerMeshWhite: GpuMesh,
  val flowerStemMesh: GpuMesh,
  val grassTuftMesh: GpuMesh,
  val cloudMesh: GpuMesh,
  val shadowQuad: GpuMesh,
  val skySphere: GpuMesh,
  val waterRingMesh: GpuMesh,
) {
  fun release() {
    terrain.release()
    water?.release()
    propMeshes.values.forEach { it.release() }
    flowerMeshWhite.release()
    flowerStemMesh.release()
    grassTuftMesh.release()
    cloudMesh.release()
    shadowQuad.release()
    skySphere.release()
    waterRingMesh.release()
  }
}

object EnvironmentMeshLibrary {

  fun buildForMap(map: HabitatMap): EnvironmentMeshSet {
    val cfg = map.config
    val terrain = GpuMesh(buildTerrainMesh(map))
    val water = if (cfg.hasWater) GpuMesh(buildWaterMesh(cfg)) else null

    val propMeshes = mutableMapOf<PropKind, GpuMesh>()
    for (kind in map.props.map { it.kind }.toSet()) {
      propMeshes[kind] = GpuMesh(buildPropMesh(kind, cfg))
    }

    // Lush multi-bloom wildflower tuft (3 charming blossoms per cluster!)
    val flowerHead = GpuMesh(MeshBuilder().apply {
      addEllipsoid(0f, 0.28f, 0f, 0.12f, 0.055f, 0.12f, 0xFFFFFF, stacks = 4, slices = 6)
      addEllipsoid(0f, 0.31f, 0f, 0.052f, 0.042f, 0.052f, 0xFFD24D, stacks = 4, slices = 5)
      addEllipsoid(-0.14f, 0.21f, 0.08f, 0.085f, 0.045f, 0.085f, 0xFFFFFF, stacks = 4, slices = 5)
      addEllipsoid(0.13f, 0.23f, -0.07f, 0.09f, 0.045f, 0.09f, 0xFFFFFF, stacks = 4, slices = 5)
    }.build())

    val flowerStem = GpuMesh(MeshBuilder().apply {
      addCone(0f, 0f, 0f, 0.28f, 0.028f, 0x4E8E43, slices = 5)
      addCone(-0.14f, 0f, 0.08f, 0.22f, 0.024f, 0x5BA048, slices = 4, rotZ = 0.2f)
      addCone(0.13f, 0f, -0.07f, 0.24f, 0.024f, 0x5BA048, slices = 4, rotZ = -0.18f)
      addCone(-0.08f, 0f, -0.08f, 0.19f, 0.05f, 0x67B051, slices = 4, rotZ = 0.45f)
      addCone(0.08f, 0f, 0.08f, 0.17f, 0.048f, 0x60A64C, slices = 4, rotZ = -0.4f)
    }.build())

    // Soft rounded multi-blade meadow grass tuft (tinted per instance via uTint)
    val grassTuft = GpuMesh(MeshBuilder().apply {
      addCone(0f, 0f, 0f, 0.36f, 0.058f, 0xFFFFFF, slices = 4, rotZ = 0.06f)
      addCone(-0.11f, 0f, 0.05f, 0.29f, 0.052f, 0xFFFFFF, slices = 4, rotZ = 0.34f, rotX = 0.14f)
      addCone(0.11f, 0f, -0.05f, 0.31f, 0.052f, 0xFFFFFF, slices = 4, rotZ = -0.32f, rotX = -0.12f)
      addCone(0.03f, 0f, 0.10f, 0.25f, 0.046f, 0xFFFFFF, slices = 4, rotX = 0.36f)
      addCone(-0.05f, 0f, -0.10f, 0.27f, 0.046f, 0xFFFFFF, slices = 4, rotX = -0.32f)
    }.build())

    val cloud = GpuMesh(MeshBuilder().apply {
      addEllipsoid(0f, 0f, 0f, 2.7f, 1.05f, 1.65f, 0xFFFBF2, stacks = 5, slices = 8, bottomShade = 0.92f)
      addEllipsoid(-1.85f, -0.2f, 0.2f, 1.6f, 0.85f, 1.2f, 0xFFF6E8, stacks = 5, slices = 7, bottomShade = 0.88f)
      addEllipsoid(1.95f, -0.25f, -0.1f, 1.7f, 0.82f, 1.25f, 0xFFF6E8, stacks = 5, slices = 7, bottomShade = 0.88f)
      addEllipsoid(-0.6f, 0.72f, -0.1f, 1.4f, 0.88f, 1.05f, 0xFFFFFF, stacks = 4, slices = 7, bottomShade = 0.95f)
      addEllipsoid(0.8f, 0.55f, 0.2f, 1.1f, 0.68f, 0.9f, 0xFFFDF8, stacks = 4, slices = 6, bottomShade = 0.94f)
    }.build())

    // Thin hollow ripple disc for duck swimming wake
    val waterRing = GpuMesh(buildRingMesh(0.45f, 0.58f, 18))
    val shadow = GpuMesh(MeshBuilder().addShadowQuad().build())
    val sky = GpuMesh(buildSkyDome())

    return EnvironmentMeshSet(terrain, water, propMeshes, flowerHead, flowerStem, grassTuft, cloud, shadow, sky, waterRing)
  }

  private fun buildRingMesh(innerR: Float, outerR: Float, segs: Int): MeshData {
    val verts = FloatArray((segs + 1) * 2 * MeshData.STRIDE_FLOATS)
    val inds = IntArray(segs * 6)
    var vp = 0
    for (i in 0..segs) {
      val a = (i.toFloat() / segs) * 2f * PI.toFloat()
      val ca = cos(a); val sa = sin(a)
      // Inner
      verts[vp++] = ca * innerR; verts[vp++] = 0f; verts[vp++] = sa * innerR
      verts[vp++] = 0f; verts[vp++] = 1f; verts[vp++] = 0f
      verts[vp++] = 1f; verts[vp++] = 1f; verts[vp++] = 1f
      // Outer
      verts[vp++] = ca * outerR; verts[vp++] = 0f; verts[vp++] = sa * outerR
      verts[vp++] = 0f; verts[vp++] = 1f; verts[vp++] = 0f
      verts[vp++] = 1f; verts[vp++] = 1f; verts[vp++] = 1f
    }
    var ip = 0
    for (i in 0 until segs) {
      val b = i * 2
      inds[ip++] = b; inds[ip++] = b + 2; inds[ip++] = b + 1
      inds[ip++] = b + 1; inds[ip++] = b + 2; inds[ip++] = b + 3
    }
    return MeshData(verts, inds)
  }

  private fun buildTerrainMesh(map: HabitatMap): MeshData {
    val cfg = map.config
    val grid = 58
    val extent = 54f
    val step = (extent * 2f) / grid
    val verts = FloatArray((grid + 1) * (grid + 1) * MeshData.STRIDE_FLOATS)
    val inds = IntArray(grid * grid * 6)

    fun unpack(hex: Int) = floatArrayOf(
      ((hex shr 16) and 0xFF) / 255f,
      ((hex shr 8) and 0xFF) / 255f,
      (hex and 0xFF) / 255f,
    )
    val cBase = unpack(cfg.groundBaseHex)
    val cAcc = unpack(cfg.groundAccentHex)
    val cSlope = unpack(cfg.groundSlopeHex)

    fun mix(a: FloatArray, b: FloatArray, t: Float): FloatArray {
      val k = t.coerceIn(0f, 1f)
      return floatArrayOf(a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k)
    }

    var vp = 0
    for (iz in 0..grid) {
      val z = -extent + iz * step
      for (ix in 0..grid) {
        val x = -extent + ix * step
        val y = map.terrainHeight(x, z)
        val hL = map.terrainHeight(x - step, z)
        val hR = map.terrainHeight(x + step, z)
        val hD = map.terrainHeight(x, z - step)
        val hU = map.terrainHeight(x, z + step)
        var nx = hL - hR
        var ny = 2f * step
        var nz = hD - hU
        val nl = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
        nx /= nl; ny /= nl; nz /= nl

        val patch = ((sin(x * 0.19f) * cos(z * 0.17f)) + 1f) * 0.5f
        val fine = ((sin(x * 0.55f + z * 0.42f)) + 1f) * 0.5f
        var col = mix(cBase, cAcc, patch * 0.65f + fine * 0.18f)
        val slope = (1f - ny) * 3.8f
        col = mix(col, cSlope, slope.coerceIn(0f, 0.85f))

        if (cfg.hasWater) {
          val waterDelta = y - cfg.waterLevel
          if (waterDelta < 0.38f) {
            val shoreMix = ((0.38f - waterDelta) / 0.68f).coerceIn(0f, 0.92f)
            col = mix(col, cSlope, shoreMix)
          }
        }
        val d = hypot(x, z)
        if (d > 30f) {
          val darken = ((d - 30f) / 24f).coerceIn(0f, 0.22f)
          col[0] *= (1f - darken)
          col[1] *= (1f - darken)
          col[2] *= (1f - darken)
        }

        verts[vp++] = x; verts[vp++] = y; verts[vp++] = z
        verts[vp++] = nx; verts[vp++] = ny; verts[vp++] = nz
        verts[vp++] = col[0]; verts[vp++] = col[1]; verts[vp++] = col[2]
      }
    }

    var ip = 0
    val row = grid + 1
    for (iz in 0 until grid) {
      for (ix in 0 until grid) {
        val a = iz * row + ix
        val b = a + row
        inds[ip++] = a; inds[ip++] = b; inds[ip++] = a + 1
        inds[ip++] = a + 1; inds[ip++] = b; inds[ip++] = b + 1
      }
    }
    return MeshData(verts, inds)
  }

  private fun buildWaterMesh(cfg: HabitatConfig): MeshData {
    val grid = 28
    val rx = cfg.pondRadiusX * 1.18f
    val rz = cfg.pondRadiusZ * 1.18f
    val verts = FloatArray((grid + 1) * (grid + 1) * MeshData.STRIDE_FLOATS)
    val inds = IntArray(grid * grid * 6)
    val rD = ((cfg.waterDeepHex shr 16) and 0xFF) / 255f
    val gD = ((cfg.waterDeepHex shr 8) and 0xFF) / 255f
    val bD = (cfg.waterDeepHex and 0xFF) / 255f
    val rS = ((cfg.waterShallowHex shr 16) and 0xFF) / 255f
    val gS = ((cfg.waterShallowHex shr 8) and 0xFF) / 255f
    val bS = (cfg.waterShallowHex and 0xFF) / 255f

    var vp = 0
    for (iz in 0..grid) {
      val tz = iz.toFloat() / grid * 2f - 1f
      for (ix in 0..grid) {
        val tx = ix.toFloat() / grid * 2f - 1f
        val d = hypot(tx, tz).coerceIn(0f, 1f)
        val x = cfg.pondCenterX + tx * rx
        val z = cfg.pondCenterZ + tz * rz
        verts[vp++] = x; verts[vp++] = cfg.waterLevel; verts[vp++] = z
        verts[vp++] = 0f; verts[vp++] = 1f; verts[vp++] = 0f
        verts[vp++] = rD + (rS - rD) * d
        verts[vp++] = gD + (gS - gD) * d
        verts[vp++] = bD + (bS - bD) * d
      }
    }
    var ip = 0
    val row = grid + 1
    for (iz in 0 until grid) {
      for (ix in 0 until grid) {
        val a = iz * row + ix
        val b = a + row
        inds[ip++] = a; inds[ip++] = b; inds[ip++] = a + 1
        inds[ip++] = a + 1; inds[ip++] = b; inds[ip++] = b + 1
      }
    }
    return MeshData(verts, inds)
  }

  private fun buildSkyDome(): MeshData {
    val stacks = 12
    val slices = 20
    val rad = 95f
    val verts = ArrayList<Float>()
    val inds = ArrayList<Int>()
    for (i in 0..stacks) {
      val phi = i.toFloat() / stacks * PI.toFloat()
      for (j in 0..slices) {
        val theta = j.toFloat() / slices * 2f * PI.toFloat()
        verts.add(sin(phi) * cos(theta) * rad)
        verts.add(cos(phi) * rad)
        verts.add(sin(phi) * sin(theta) * rad)
        verts.add(0f); verts.add(1f); verts.add(0f)
        verts.add(1f); verts.add(1f); verts.add(1f)
      }
    }
    val row = slices + 1
    for (i in 0 until stacks) {
      for (j in 0 until slices) {
        val a = i * row + j
        val b = a + row
        inds.add(a); inds.add(a + 1); inds.add(b)
        inds.add(a + 1); inds.add(b + 1); inds.add(b)
      }
    }
    return MeshData(verts.toFloatArray(), inds.toIntArray())
  }

  private fun buildPropMesh(kind: PropKind, cfg: HabitatConfig): MeshData = MeshBuilder().apply {
    when (kind) {
      PropKind.PINE_TREE -> {
        // Root flare + textured bark trunk + 4 full lush evergreen tiers
        addTaperedCylinder(0f, -0.15f, 0f, 0.45f, 0.42f, 0.28f, cfg.trunkColor, slices = 7)
        addTaperedCylinder(0f, 0.25f, 0f, 2.0f, 0.27f, 0.18f, cfg.trunkColor, slices = 8)
        addCone(0f, 1.25f, 0f, 2.1f, 1.95f, cfg.treeColorA, slices = 9, bottomShade = 0.74f)
        addCone(0f, 2.45f, 0f, 1.95f, 1.55f, cfg.treeColorB, slices = 9, bottomShade = 0.78f)
        addCone(0f, 3.60f, 0f, 1.75f, 1.18f, cfg.treeColorA, slices = 8, bottomShade = 0.80f)
        addCone(0f, 4.65f, 0f, 1.45f, 0.78f, cfg.treeColorB, slices = 7, topShade = 1.15f)
      }
      PropKind.ROUND_TREE -> {
        // Root flare + sturdy trunk + layered sunlit storybook oak canopy
        addTaperedCylinder(0f, -0.15f, 0f, 0.50f, 0.46f, 0.30f, cfg.trunkColor, slices = 8)
        addTaperedCylinder(0f, 0.25f, 0f, 2.35f, 0.30f, 0.21f, cfg.trunkColor, slices = 8)
        addTaperedCylinder(0.25f, 1.95f, 0.1f, 0.85f, 0.12f, 0.08f, cfg.trunkColor, slices = 6, rotZ = -0.62f)
        addEllipsoid(0f, 3.35f, 0f, 1.72f, 1.45f, 1.62f, cfg.treeColorA, stacks = 6, slices = 10, topShade = 1.06f, bottomShade = 0.76f)
        addEllipsoid(-0.98f, 2.98f, 0.48f, 1.08f, 0.96f, 1.02f, cfg.treeColorB, stacks = 5, slices = 8, bottomShade = 0.78f)
        addEllipsoid(1.02f, 3.12f, -0.45f, 1.10f, 0.95f, 1.04f, cfg.treeColorB, stacks = 5, slices = 8, bottomShade = 0.78f)
        addEllipsoid(-0.35f, 3.15f, -0.92f, 0.98f, 0.85f, 0.92f, cfg.treeColorA, stacks = 5, slices = 7, bottomShade = 0.78f)
        addEllipsoid(0.18f, 4.30f, 0.22f, 1.08f, 0.86f, 1.02f, cfg.treeColorB, stacks = 5, slices = 8, topShade = 1.12f)
      }
      PropKind.ROCK -> {
        addEllipsoid(0f, 0.42f, 0f, 1.22f, 0.84f, 1.02f, cfg.rockColor, stacks = 5, slices = 7)
        addEllipsoid(0.80f, 0.25f, 0.36f, 0.70f, 0.52f, 0.62f, cfg.rockColor, stacks = 4, slices = 6, topShade = 1.08f)
        addEllipsoid(-0.72f, 0.26f, -0.32f, 0.62f, 0.46f, 0.56f, cfg.rockColor, stacks = 4, slices = 6, bottomShade = 0.74f)
        addEllipsoid(0.12f, 0.88f, 0.08f, 0.52f, 0.14f, 0.46f, cfg.treeColorB, stacks = 4, slices = 6) // lush moss cap
        addEllipsoid(0.55f, 0.10f, -0.58f, 0.22f, 0.14f, 0.20f, cfg.rockColor, stacks = 4, slices = 5) // cozy base pebble
      }
      PropKind.BUSH -> {
        addEllipsoid(0f, 0.38f, 0f, 0.78f, 0.52f, 0.72f, cfg.treeColorA, stacks = 5, slices = 8, bottomShade = 0.75f)
        addEllipsoid(-0.48f, 0.30f, 0.24f, 0.50f, 0.39f, 0.48f, cfg.treeColorB, stacks = 4, slices = 7)
        addEllipsoid(0.50f, 0.32f, -0.22f, 0.52f, 0.40f, 0.48f, cfg.treeColorB, stacks = 4, slices = 7)
        val accent = cfg.flowerColors[0]
        val accent2 = cfg.flowerColors.getOrElse(1) { accent }
        addEllipsoid(-0.24f, 0.66f, 0.28f, 0.09f, 0.09f, 0.09f, accent, stacks = 4, slices = 5)
        addEllipsoid(0.28f, 0.60f, -0.16f, 0.09f, 0.09f, 0.09f, accent2, stacks = 4, slices = 5)
        addEllipsoid(0.05f, 0.78f, 0.08f, 0.08f, 0.08f, 0.08f, accent, stacks = 4, slices = 5)
      }
      PropKind.CHICKEN_COOP -> {
        addSoftBox(0f, 1.05f, 0f, 3.2f, 2.0f, 2.4f, 0xC94F41)
        addSoftBox(0f, 2.35f, 0.68f, 3.65f, 0.22f, 1.72f, 0x7A4730, rotX = 0.48f)
        addSoftBox(0f, 2.35f, -0.68f, 3.65f, 0.22f, 1.72f, 0x7A4730, rotX = -0.48f)
        addSoftBox(0f, 2.95f, 0f, 3.72f, 0.16f, 0.28f, 0x5E3524) // ridge beam
        addSoftBox(0f, 0.8f, 1.21f, 0.82f, 1.05f, 0.08f, 0x3A261B)
        addSoftBox(0f, 0.8f, 1.22f, 0.96f, 0.12f, 0.10f, 0xFAF1E1)
        addSoftBox(0f, 0.22f, 1.75f, 0.68f, 0.10f, 1.25f, 0xD6AD72, rotX = 0.36f)
        addSoftBox(-0.95f, 1.25f, 1.22f, 0.58f, 0.58f, 0.08f, 0xFFE99A) // warm glowing window!
        addSoftBox(-0.95f, 1.25f, 1.23f, 0.66f, 0.08f, 0.10f, 0xFAF1E1)
        addSoftBox(-0.95f, 1.25f, 1.23f, 0.08f, 0.66f, 0.10f, 0xFAF1E1)
        addEllipsoid(1.18f, 0.42f, 1.48f, 0.34f, 0.42f, 0.28f, 0xD6BB8A, stacks = 5, slices = 7) // grain sack
      }
      PropKind.HAY_BALE -> {
        addTaperedCylinder(0f, 0.55f, 0f, 1.28f, 0.60f, 0.60f, 0xEFC862, slices = 12, rotZ = (PI * 0.5).toFloat())
        addTaperedCylinder(0.28f, 0.55f, 0f, 0.09f, 0.62f, 0.62f, 0xA67237, slices = 10, rotZ = (PI * 0.5).toFloat())
        addTaperedCylinder(-0.28f, 0.55f, 0f, 0.09f, 0.62f, 0.62f, 0xA67237, slices = 10, rotZ = (PI * 0.5).toFloat())
      }
      PropKind.BARN_DISTANT -> {
        addSoftBox(0f, 2.8f, 0f, 8.6f, 5.4f, 6.2f, 0xBE473D)
        addSoftBox(0f, 6.1f, 1.65f, 9.4f, 0.42f, 4.3f, 0x543D34, rotX = 0.52f)
        addSoftBox(0f, 6.1f, -1.65f, 9.4f, 0.42f, 4.3f, 0x543D34, rotX = -0.52f)
        addSoftBox(0f, 1.9f, 3.12f, 2.8f, 3.4f, 0.14f, 0xF9F3E7)
        addSoftBox(0f, 1.9f, 3.18f, 2.3f, 2.9f, 0.14f, 0xBE473D)
        addSoftBox(0f, 1.9f, 3.24f, 0.18f, 3.4f, 0.14f, 0xF9F3E7, rotZ = 0.72f)
        addSoftBox(0f, 1.9f, 3.24f, 0.18f, 3.4f, 0.14f, 0xF9F3E7, rotZ = -0.72f)
        addSoftBox(0f, 4.45f, 3.12f, 1.3f, 1.15f, 0.14f, 0xFFE69A) // warm lit hay-loft window!
        addTaperedCylinder(5.4f, 0f, -0.5f, 7.6f, 1.52f, 1.52f, 0xD6D8DC, slices = 12)
        addEllipsoid(5.4f, 7.6f, -0.5f, 1.55f, 1.35f, 1.55f, 0x9FA7B0, stacks = 6, slices = 10)
        addTaperedCylinder(0f, 7.0f, 0f, 1.15f, 0.08f, 0.04f, 0xD6AD4B, slices = 6) // weathervane spire
      }
      PropKind.WATER_TROUGH -> {
        addSoftBox(0f, 0.42f, 0f, 2.15f, 0.80f, 1.08f, 0x996B45)
        addSoftBox(0f, 0.76f, 0f, 1.88f, 0.18f, 0.84f, 0x5ECBE0)
        addSoftBox(-0.98f, 0.42f, 0.46f, 0.18f, 0.90f, 0.18f, 0x6E4B2E)
        addSoftBox(0.98f, 0.42f, -0.46f, 0.18f, 0.90f, 0.18f, 0x6E4B2E)
      }
      PropKind.REED_CLUSTER -> {
        for (i in 0 until 7) {
          val ox = cos(i * 1.05f) * 0.30f
          val oz = sin(i * 1.05f) * 0.30f
          val h = 1.08f + (i % 3) * 0.32f
          addTaperedCylinder(ox, -0.1f, oz, h, 0.040f, 0.024f, 0x5E9648, slices = 5, rotZ = (i - 3) * 0.08f)
          if (i % 2 == 0) addEllipsoid(ox + (i - 3) * 0.04f, h - 0.18f, oz, 0.075f, 0.22f, 0.075f, 0x73492D, stacks = 5, slices = 6)
        }
      }
      PropKind.LILY_PAD -> {
        addDisc(0f, 0f, 0f, 0.68f, 0x52AD58, slices = 12)
        addEllipsoid(0.18f, 0.08f, 0.12f, 0.18f, 0.12f, 0.18f, 0xFBBFD0, stacks = 4, slices = 6)
        addEllipsoid(0.18f, 0.14f, 0.12f, 0.08f, 0.06f, 0.08f, 0xFFE37A, stacks = 4, slices = 5)
      }
      PropKind.WOOD_LOG -> {
        addTaperedCylinder(0f, 0.30f, 0f, 2.6f, 0.34f, 0.29f, 0x755237, slices = 9, rotZ = (PI * 0.5).toFloat())
        addEllipsoid(-0.22f, 0.58f, 0f, 0.28f, 0.12f, 0.26f, 0x6AA84B, stacks = 4, slices = 6)
        addEllipsoid(0.44f, 0.54f, 0.08f, 0.18f, 0.09f, 0.17f, 0x7CC055, stacks = 4, slices = 5)
      }
      PropKind.FENCE_POST_RUN -> {
        addSoftBox(-3.8f, 0.60f, 0f, 0.28f, 1.38f, 0.28f, 0xA87C4F)
        addSoftBox(-3.8f, 1.32f, 0f, 0.34f, 0.10f, 0.34f, 0xC69766)
        addSoftBox(3.8f, 0.60f, 0f, 0.28f, 1.38f, 0.28f, 0xA87C4F)
        addSoftBox(3.8f, 1.32f, 0f, 0.34f, 0.10f, 0.34f, 0xC69766)
        addSoftBox(0f, 0.45f, 0f, 7.6f, 0.17f, 0.15f, 0xC69766)
        addSoftBox(0f, 0.96f, 0f, 7.6f, 0.17f, 0.15f, 0xC69766)
      }
      PropKind.MUSHROOM_CLUSTER -> {
        addTaperedCylinder(0f, 0f, 0f, 0.30f, 0.075f, 0.058f, 0xF5ECDC, slices = 7)
        addEllipsoid(0f, 0.32f, 0f, 0.22f, 0.13f, 0.22f, 0xE25B4A, stacks = 5, slices = 8)
        addEllipsoid(-0.08f, 0.41f, 0.06f, 0.048f, 0.03f, 0.048f, 0xFFF8EB, stacks = 4, slices = 5)
        addEllipsoid(0.09f, 0.38f, -0.05f, 0.042f, 0.025f, 0.042f, 0xFFF8EB, stacks = 4, slices = 5)
        addTaperedCylinder(0.22f, 0f, 0.10f, 0.19f, 0.055f, 0.042f, 0xF5ECDC, slices = 6)
        addEllipsoid(0.22f, 0.21f, 0.10f, 0.14f, 0.09f, 0.14f, 0xE87A4A, stacks = 4, slices = 6)
      }
      PropKind.SUNFLOWER -> {
        addTaperedCylinder(0f, 0f, 0f, 1.48f, 0.058f, 0.044f, 0x5B9443, slices = 6)
        addEllipsoid(-0.18f, 0.65f, 0f, 0.22f, 0.05f, 0.13f, 0x6AA84B, stacks = 4, slices = 6, rotZ = 0.45f)
        addEllipsoid(0.18f, 0.85f, 0.05f, 0.20f, 0.05f, 0.12f, 0x6AA84B, stacks = 4, slices = 6, rotZ = -0.4f)
        addEllipsoid(0f, 1.50f, 0.08f, 0.32f, 0.32f, 0.085f, 0xFFD23F, stacks = 5, slices = 10)
        addEllipsoid(0f, 1.50f, 0.13f, 0.18f, 0.18f, 0.08f, 0x5C3A24, stacks = 5, slices = 8)
      }
      PropKind.SIGNPOST -> {
        addTaperedCylinder(0f, 0f, 0f, 1.58f, 0.095f, 0.082f, 0x8F633F, slices = 7)
        addSoftBox(0.18f, 1.25f, 0f, 0.98f, 0.28f, 0.09f, 0xC99E68, rotZ = 0.06f)
        addSoftBox(-0.14f, 0.92f, 0f, 0.84f, 0.24f, 0.09f, 0xB88B56, rotZ = -0.05f)
        addSoftBox(0.56f, 1.06f, 0f, 0.16f, 0.22f, 0.16f, 0xFFE890)
        addSoftBox(0.56f, 1.19f, 0f, 0.20f, 0.04f, 0.20f, 0x4A3A2E)
      }
      PropKind.STEPPING_STONE -> {
        addEllipsoid(0f, 0.02f, 0f, 0.44f, 0.075f, 0.38f, 0xC5BEB0, stacks = 4, slices = 6)
        addEllipsoid(0.32f, 0.01f, 0.22f, 0.24f, 0.055f, 0.20f, 0xB8B0A0, stacks = 4, slices = 5)
      }
      PropKind.WOODEN_CRATE -> {
        addSoftBox(0f, 0.38f, 0f, 0.78f, 0.76f, 0.78f, 0xB8834D)
        addSoftBox(0f, 0.38f, 0.40f, 0.82f, 0.12f, 0.06f, 0x8A5B32, rotZ = 0.65f)
        addTaperedCylinder(0.62f, 0f, 0.18f, 0.86f, 0.28f, 0.25f, 0x9E6B3E, slices = 9)
        addTaperedCylinder(0.62f, 0.20f, 0.18f, 0.06f, 0.29f, 0.29f, 0x4A4644, slices = 9)
        addTaperedCylinder(0.62f, 0.62f, 0.18f, 0.06f, 0.27f, 0.27f, 0x4A4644, slices = 9)
      }
      PropKind.CAMP_LANTERN -> {
        addTaperedCylinder(0f, 0f, 0f, 1.95f, 0.075f, 0.055f, 0x6E4C32, slices = 7)
        addSoftBox(0.24f, 1.88f, 0f, 0.56f, 0.08f, 0.08f, 0x6E4C32)
        addSoftBox(0.46f, 1.62f, 0f, 0.20f, 0.28f, 0.20f, 0xFFEA96) // cozy warm lantern glow
        addSoftBox(0.46f, 1.78f, 0f, 0.26f, 0.05f, 0.26f, 0x3D3530)
        addSoftBox(0.46f, 1.46f, 0f, 0.24f, 0.05f, 0.24f, 0x3D3530)
      }
      PropKind.DISTANT_MOUNTAIN -> {
        // Soft painterly layered background hill silhouette
        addCone(0f, 0f, 0f, 14.5f, 13.5f, cfg.groundAccentHex, slices = 9, topShade = 1.15f, bottomShade = 0.78f)
        addCone(5.5f, -0.4f, 2.2f, 10.5f, 9.8f, cfg.treeColorA, slices = 8, topShade = 1.1f, bottomShade = 0.76f)
        addCone(-4.5f, -0.5f, -1.8f, 8.8f, 8.2f, cfg.groundSlopeHex, slices = 8, topShade = 1.08f, bottomShade = 0.78f)
      }
    }
  }.build()
}
