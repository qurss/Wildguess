package com.example.game.engine

import com.example.game.core.AnimalSpecies
import com.example.game.world.HunterOutfit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Articulated rounded low-poly rig for any animal species.
 * Every animal of the species (player + all NPCs) renders with the EXACT same meshes
 * so there is zero visual difference.
 */
class AnimalRigMeshes(
  val body: GpuMesh,
  val head: GpuMesh,
  val headPivotY: Float,
  val headPivotZ: Float,
  val legFL: GpuMesh,
  val legFR: GpuMesh,
  val legBL: GpuMesh,
  val legBR: GpuMesh,
  val legPivotY: Float,
  val legOffsetX: Float,
  val legFrontZ: Float,
  val legBackZ: Float,
  val tail: GpuMesh,
  val tailPivotY: Float,
  val tailPivotZ: Float,
  val isBipedWithWings: Boolean,
  val wingOffsetX: Float,
  val wingPivotY: Float,
  val wingPivotZ: Float,
  val shadowScale: Float,
  val groundOffset: Float,
  val puffColorRgb: FloatArray,
) {
  fun release() {
    body.release(); head.release()
    legFL.release(); legFR.release(); legBL.release(); legBR.release()
    tail.release()
  }
}

class HunterRigMeshes(
  val torso: GpuMesh,
  val head: GpuMesh,
  val legL: GpuMesh,
  val legR: GpuMesh,
  val armsWithRifle: GpuMesh,
) {
  fun release() {
    torso.release(); head.release(); legL.release(); legR.release(); armsWithRifle.release()
  }
}

object AnimalMeshLibrary {

  fun createAnimalRig(species: AnimalSpecies): AnimalRigMeshes = when (species) {
    AnimalSpecies.SHEEP -> buildSheepRig()
    AnimalSpecies.GOAT -> buildGoatRig()
    AnimalSpecies.COW -> buildCowRig()
    AnimalSpecies.CHICKEN -> buildChickenRig()
    AnimalSpecies.DUCK -> buildDuckRig()
    AnimalSpecies.DEER -> buildDeerRig()
  }

  private fun buildSheepRig(): AnimalRigMeshes {
    val woolLight = 0xFAF5E8
    val woolMid = 0xEFE7D3
    val woolWarm = 0xE7DCC4
    val skinDark = 0x4A403A
    val cheekPink = 0xF1A9A6
    val hoof = 0x352D29

    // Plump sculpted fluffy wool cloud (30+ overlapping organic tufts, NOT a single sphere!)
    val body = MeshBuilder().apply {
      addEllipsoid(0f, 0.72f, 0f, 0.44f, 0.36f, 0.56f, woolMid, stacks = 7, slices = 10)
      val puffs = arrayOf(
        // Upper dorsal cloud tufts
        floatArrayOf(0f, 1.01f, 0.08f, 0.25f, 0.20f, 0.26f),
        floatArrayOf(-0.22f, 0.96f, 0.22f, 0.22f, 0.19f, 0.22f),
        floatArrayOf(0.22f, 0.96f, 0.22f, 0.22f, 0.19f, 0.22f),
        floatArrayOf(-0.25f, 0.95f, -0.06f, 0.23f, 0.20f, 0.24f),
        floatArrayOf(0.25f, 0.95f, -0.06f, 0.23f, 0.20f, 0.24f),
        floatArrayOf(-0.18f, 0.92f, -0.32f, 0.22f, 0.19f, 0.22f),
        floatArrayOf(0.18f, 0.92f, -0.32f, 0.22f, 0.19f, 0.22f),
        floatArrayOf(0f, 0.95f, -0.36f, 0.24f, 0.21f, 0.22f),
        // Sides
        floatArrayOf(-0.39f, 0.74f, 0.24f, 0.19f, 0.22f, 0.22f),
        floatArrayOf(0.39f, 0.74f, 0.24f, 0.19f, 0.22f, 0.22f),
        floatArrayOf(-0.42f, 0.70f, -0.05f, 0.20f, 0.24f, 0.25f),
        floatArrayOf(0.42f, 0.70f, -0.05f, 0.20f, 0.24f, 0.25f),
        floatArrayOf(-0.36f, 0.68f, -0.34f, 0.20f, 0.22f, 0.22f),
        floatArrayOf(0.36f, 0.68f, -0.34f, 0.20f, 0.22f, 0.22f),
        // Chest fluff ruff
        floatArrayOf(0f, 0.78f, 0.50f, 0.30f, 0.24f, 0.20f),
        floatArrayOf(-0.20f, 0.75f, 0.44f, 0.20f, 0.20f, 0.18f),
        floatArrayOf(0.20f, 0.75f, 0.44f, 0.20f, 0.20f, 0.18f),
        // Underbelly & rear fluff
        floatArrayOf(0f, 0.54f, 0.14f, 0.32f, 0.16f, 0.32f),
        floatArrayOf(0f, 0.56f, -0.22f, 0.32f, 0.17f, 0.28f),
        floatArrayOf(0f, 0.70f, -0.54f, 0.26f, 0.24f, 0.19f),
      )
      for ((idx, p) in puffs.withIndex()) {
        val c = when (idx % 3) { 0 -> woolLight; 1 -> woolMid; else -> woolWarm }
        addEllipsoid(p[0], p[1], p[2], p[3], p[4], p[5], c, stacks = 5, slices = 7, bottomShade = 0.85f)
      }
      // Neck bridge hidden inside wool collar
      addTaperedCylinder(0f, 0.68f, 0.40f, 0.24f, 0.18f, 0.15f, woolMid, slices = 8, rotX = 0.35f)
    }.build()

    // Adorable symmetrical sheep head with floppy ears, wool crown puff, rosy cheeks & sparkling eyes
    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.04f, 0.16f, 0.20f, 0.18f, 0.24f, skinDark, stacks = 7, slices = 10)
      // Cute muzzle tip + tiny pink nose + rosy smile dots
      addEllipsoid(0f, -0.02f, 0.34f, 0.125f, 0.105f, 0.105f, 0x5E514A, stacks = 5, slices = 8)
      addEllipsoid(0f, 0.015f, 0.425f, 0.044f, 0.030f, 0.026f, 0xF59EA4, stacks = 4, slices = 6)
      // Extra fluffy cloud bangs curling over forehead
      addEllipsoid(0f, 0.21f, 0.12f, 0.20f, 0.13f, 0.19f, woolLight, stacks = 5, slices = 7)
      addEllipsoid(-0.12f, 0.19f, 0.17f, 0.115f, 0.10f, 0.115f, woolLight, stacks = 4, slices = 6)
      addEllipsoid(0.12f, 0.19f, 0.17f, 0.115f, 0.10f, 0.115f, woolMid, stacks = 4, slices = 6)
      addEllipsoid(0f, 0.18f, 0.25f, 0.095f, 0.075f, 0.09f, woolLight, stacks = 4, slices = 6)
      // Symmetrical floppy ears
      addEllipsoid(-0.24f, 0.05f, 0.06f, 0.15f, 0.070f, 0.085f, skinDark, stacks = 5, slices = 7, rotZ = 0.40f, rotY = -0.25f)
      addEllipsoid(0.24f, 0.05f, 0.06f, 0.15f, 0.070f, 0.085f, skinDark, stacks = 5, slices = 7, rotZ = -0.40f, rotY = 0.25f)
      addEllipsoid(-0.23f, 0.04f, 0.085f, 0.098f, 0.040f, 0.045f, cheekPink, stacks = 4, slices = 6, rotZ = 0.40f)
      addEllipsoid(0.23f, 0.04f, 0.085f, 0.098f, 0.040f, 0.045f, cheekPink, stacks = 4, slices = 6, rotZ = -0.40f)
      // Sparkling eyes
      addCuteEye(-0.125f, 0.065f, 0.31f, 0.050f, -1f)
      addCuteEye(0.125f, 0.065f, 0.31f, 0.050f, 1f)
      // Soft rosy cheek blush
      addEllipsoid(-0.16f, -0.02f, 0.29f, 0.056f, 0.036f, 0.028f, cheekPink, stacks = 4, slices = 6)
      addEllipsoid(0.16f, -0.02f, 0.29f, 0.056f, 0.036f, 0.028f, cheekPink, stacks = 4, slices = 6)
    }.build()

    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.44f, 0f, 0.44f, 0.068f, 0.092f, skinDark, slices = 8)
      addTaperedCylinder(0f, -0.48f, 0f, 0.08f, 0.072f, 0.068f, hoof, slices = 8)
    }.build())

    val tail = MeshBuilder().apply {
      addEllipsoid(0f, -0.04f, -0.10f, 0.12f, 0.13f, 0.14f, woolLight, stacks = 5, slices = 7)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 0.88f, headPivotZ = 0.48f,
      legFL = makeLeg(), legFR = makeLeg(), legBL = makeLeg(), legBR = makeLeg(),
      legPivotY = 0.48f, legOffsetX = 0.20f, legFrontZ = 0.30f, legBackZ = -0.32f,
      tail = GpuMesh(tail), tailPivotY = 0.72f, tailPivotZ = -0.58f,
      isBipedWithWings = false, wingOffsetX = 0f, wingPivotY = 0f, wingPivotZ = 0f,
      shadowScale = 1.15f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(0.96f, 0.94f, 0.89f),
    )
  }

  private fun buildGoatRig(): AnimalRigMeshes {
    val coat = 0xE8DFCC
    val coatLight = 0xF5EFE1
    val coatTan = 0xC6A984
    val hornColor = 0x6F5D4D
    val hoof = 0x3A312C

    val body = MeshBuilder().apply {
      addEllipsoid(0f, 0.76f, 0f, 0.29f, 0.28f, 0.56f, coat, stacks = 7, slices = 10)
      addEllipsoid(0f, 0.78f, 0.32f, 0.24f, 0.26f, 0.24f, coatTan, stacks = 6, slices = 9)
      addEllipsoid(0f, 0.65f, 0.04f, 0.23f, 0.16f, 0.42f, coatLight, stacks = 5, slices = 8)
      // Sturdy highland neck
      addTaperedCylinder(0f, 0.76f, 0.38f, 0.44f, 0.17f, 0.13f, coatTan, slices = 8, rotX = 0.36f)
      // Subtle shoulder tuft
      addEllipsoid(0f, 0.98f, 0.28f, 0.13f, 0.10f, 0.22f, coatLight, stacks = 5, slices = 7)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.04f, 0.16f, 0.16f, 0.16f, 0.25f, coat, stacks = 7, slices = 10)
      addEllipsoid(0f, -0.02f, 0.35f, 0.10f, 0.09f, 0.10f, coatLight, stacks = 5, slices = 8)
      addEllipsoid(0f, 0.01f, 0.43f, 0.04f, 0.028f, 0.02f, 0x504038, stacks = 4, slices = 6)
      // Iconic cute goat beard tuft!
      addCone(0f, -0.22f, 0.29f, 0.18f, 0.055f, coatLight, slices = 6, rotX = 3.0f)
      // Swept curved highland horns
      addCurvedHorn(-0.08f, 0.17f, 0.10f, -1f, 0.046f, 0.36f, 0.26f, hornColor)
      addCurvedHorn(0.08f, 0.17f, 0.10f, 1f, 0.046f, 0.36f, 0.26f, hornColor)
      // Alert side ears
      addEllipsoid(-0.20f, 0.08f, 0.08f, 0.13f, 0.048f, 0.06f, coatTan, stacks = 5, slices = 7, rotZ = 0.25f)
      addEllipsoid(0.20f, 0.08f, 0.08f, 0.13f, 0.048f, 0.06f, coatTan, stacks = 5, slices = 7, rotZ = -0.25f)
      // Friendly amber eyes + cute blush + pink nose
      addEllipsoid(0f, 0.01f, 0.435f, 0.042f, 0.028f, 0.022f, 0xF0A6A4, stacks = 4, slices = 6)
      addCuteEye(-0.115f, 0.075f, 0.275f, 0.045f, -1f, 0x2B2016)
      addCuteEye(0.115f, 0.075f, 0.275f, 0.045f, 1f, 0x2B2016)
      addEllipsoid(-0.135f, -0.01f, 0.27f, 0.042f, 0.026f, 0.022f, 0xF2B1AE, stacks = 4, slices = 5)
      addEllipsoid(0.135f, -0.01f, 0.27f, 0.042f, 0.026f, 0.022f, 0xF2B1AE, stacks = 4, slices = 5)
    }.build()

    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.52f, 0f, 0.54f, 0.055f, 0.082f, coatTan, slices = 8)
      addTaperedCylinder(0f, -0.56f, 0f, 0.08f, 0.060f, 0.056f, hoof, slices = 8)
    }.build())

    val tail = MeshBuilder().apply {
      addCone(0f, 0f, -0.05f, 0.22f, 0.06f, coatLight, slices = 6, rotX = -0.85f)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 1.08f, headPivotZ = 0.48f,
      legFL = makeLeg(), legFR = makeLeg(), legBL = makeLeg(), legBR = makeLeg(),
      legPivotY = 0.56f, legOffsetX = 0.17f, legFrontZ = 0.34f, legBackZ = -0.34f,
      tail = GpuMesh(tail), tailPivotY = 0.86f, tailPivotZ = -0.52f,
      isBipedWithWings = false, wingOffsetX = 0f, wingPivotY = 0f, wingPivotZ = 0f,
      shadowScale = 1.05f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(0.91f, 0.87f, 0.78f),
    )
  }

  private fun buildCowRig(): AnimalRigMeshes {
    val white = 0xFAF6EE
    val spotBrown = 0x5C4030
    val spotDark = 0x3D2D24
    val muzzlePink = 0xEFAFB2
    val horn = 0xE5D8B8
    val hoof = 0x362C27

    val body = MeshBuilder().apply {
      addEllipsoid(0f, 1.06f, 0f, 0.52f, 0.46f, 0.86f, white, stacks = 8, slices = 12)
      // Organic cow patches protruding gently for clean depth
      addEllipsoid(-0.28f, 1.15f, 0.20f, 0.27f, 0.28f, 0.34f, spotBrown, stacks = 6, slices = 9)
      addEllipsoid(0.30f, 1.04f, -0.26f, 0.25f, 0.30f, 0.32f, spotDark, stacks = 6, slices = 9)
      addEllipsoid(0.22f, 1.28f, 0.38f, 0.20f, 0.20f, 0.24f, spotBrown, stacks = 5, slices = 8)
      addEllipsoid(-0.20f, 0.92f, -0.52f, 0.24f, 0.20f, 0.20f, spotDark, stacks = 5, slices = 8)
      // Soft pink udder
      addEllipsoid(0f, 0.64f, -0.34f, 0.16f, 0.11f, 0.18f, muzzlePink, stacks = 5, slices = 7)
      // Strong neck & chest dewlap + cute alpine cowbell!
      addTaperedCylinder(0f, 0.92f, 0.62f, 0.44f, 0.28f, 0.24f, white, slices = 9, rotX = 0.48f)
      addEllipsoid(0f, 0.96f, 0.72f, 0.24f, 0.045f, 0.24f, 0xC94F41, stacks = 4, slices = 9, rotX = 0.35f)
      addTaperedCylinder(0f, 0.80f, 0.89f, 0.14f, 0.068f, 0.048f, 0xF4C442, slices = 8)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.04f, 0.18f, 0.26f, 0.25f, 0.30f, white, stacks = 7, slices = 10)
      // Patch around left eye
      addEllipsoid(-0.14f, 0.08f, 0.26f, 0.13f, 0.13f, 0.12f, spotBrown, stacks = 5, slices = 7)
      // Cute wide soft pink cow snout
      addEllipsoid(0f, -0.08f, 0.42f, 0.21f, 0.13f, 0.14f, muzzlePink, stacks = 6, slices = 9)
      addEllipsoid(-0.07f, -0.06f, 0.54f, 0.032f, 0.025f, 0.02f, 0x7A4B50, stacks = 4, slices = 5)
      addEllipsoid(0.07f, -0.06f, 0.54f, 0.032f, 0.025f, 0.02f, 0x7A4B50, stacks = 4, slices = 5)
      // Wide ears & small friendly horns
      addEllipsoid(-0.34f, 0.12f, 0.06f, 0.17f, 0.075f, 0.09f, spotBrown, stacks = 5, slices = 7, rotZ = 0.20f)
      addEllipsoid(0.34f, 0.12f, 0.06f, 0.17f, 0.075f, 0.09f, white, stacks = 5, slices = 7, rotZ = -0.20f)
      addCurvedHorn(-0.17f, 0.22f, 0.08f, -1f, 0.042f, 0.22f, 0.08f, horn, segments = 4)
      addCurvedHorn(0.17f, 0.22f, 0.08f, 1f, 0.042f, 0.22f, 0.08f, horn, segments = 4)
      // Big warm eyes + sweet rosy cheeks
      addCuteEye(-0.175f, 0.085f, 0.365f, 0.058f, -1f)
      addCuteEye(0.175f, 0.085f, 0.365f, 0.058f, 1f)
      addEllipsoid(-0.20f, -0.02f, 0.34f, 0.055f, 0.032f, 0.025f, 0xF4B4B8, stacks = 4, slices = 5)
      addEllipsoid(0.20f, -0.02f, 0.34f, 0.055f, 0.032f, 0.025f, 0xF4B4B8, stacks = 4, slices = 5)
    }.build()

    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.60f, 0f, 0.62f, 0.090f, 0.128f, white, slices = 8)
      addTaperedCylinder(0f, -0.68f, 0f, 0.10f, 0.096f, 0.090f, hoof, slices = 8)
    }.build())

    val tail = MeshBuilder().apply {
      addTaperedCylinder(0f, -0.52f, -0.02f, 0.54f, 0.032f, 0.042f, white, slices = 6)
      addEllipsoid(0f, -0.55f, -0.02f, 0.075f, 0.12f, 0.075f, spotDark, stacks = 5, slices = 7)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 1.24f, headPivotZ = 0.78f,
      legFL = makeLeg(), legFR = makeLeg(), legBL = makeLeg(), legBR = makeLeg(),
      legPivotY = 0.68f, legOffsetX = 0.30f, legFrontZ = 0.54f, legBackZ = -0.54f,
      tail = GpuMesh(tail), tailPivotY = 1.15f, tailPivotZ = -0.82f,
      isBipedWithWings = false, wingOffsetX = 0f, wingPivotY = 0f, wingPivotZ = 0f,
      shadowScale = 1.75f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(0.95f, 0.90f, 0.80f),
    )
  }

  private fun buildChickenRig(): AnimalRigMeshes {
    val featherLight = 0xFFF9EC
    val featherWarm = 0xF1E4C6
    val combRed = 0xE24B42
    val beakGold = 0xF4A732
    val legOrange = 0xE69B38

    val body = MeshBuilder().apply {
      addEllipsoid(0f, 0.42f, 0f, 0.24f, 0.23f, 0.29f, featherLight, stacks = 7, slices = 10)
      addEllipsoid(0f, 0.46f, 0.14f, 0.21f, 0.20f, 0.18f, featherWarm, stacks = 6, slices = 8)
      // Cute breast feathers
      addEllipsoid(0f, 0.35f, 0.22f, 0.16f, 0.15f, 0.11f, featherLight, stacks = 5, slices = 7)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.13f, 0.04f, 0.14f, 0.15f, 0.14f, featherLight, stacks = 7, slices = 9)
      // Three-lobed cute red comb
      addEllipsoid(0f, 0.28f, 0.04f, 0.036f, 0.068f, 0.068f, combRed, stacks = 5, slices = 6)
      addEllipsoid(0f, 0.27f, -0.03f, 0.034f, 0.056f, 0.052f, combRed, stacks = 5, slices = 6)
      addEllipsoid(0f, 0.26f, 0.10f, 0.030f, 0.050f, 0.045f, combRed, stacks = 5, slices = 6)
      // Golden beak
      addCone(0f, 0.11f, 0.15f, 0.14f, 0.048f, beakGold, slices = 6, rotX = (PI * 0.5).toFloat())
      // Cute little red wattle
      addEllipsoid(0f, 0.04f, 0.16f, 0.032f, 0.048f, 0.034f, combRed, stacks = 4, slices = 6)
      // Side eyes + sweet rosy blush cheeks
      addCuteEye(-0.105f, 0.155f, 0.12f, 0.031f, -1f)
      addCuteEye(0.105f, 0.155f, 0.12f, 0.031f, 1f)
      addEllipsoid(-0.12f, 0.10f, 0.11f, 0.034f, 0.022f, 0.020f, 0xF5ABA8, stacks = 4, slices = 5)
      addEllipsoid(0.12f, 0.10f, 0.11f, 0.034f, 0.022f, 0.020f, 0xF5ABA8, stacks = 4, slices = 5)
    }.build()

    // Biped legs stored in legFL, legFR; wings stored in legBL, legBR!
    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.22f, 0f, 0.24f, 0.022f, 0.030f, legOrange, slices = 6)
      // Three cute toes
      addSoftBox(0f, -0.22f, 0.06f, 0.024f, 0.018f, 0.12f, legOrange)
      addSoftBox(-0.04f, -0.22f, 0.04f, 0.020f, 0.018f, 0.09f, legOrange, rotY = -0.5f)
      addSoftBox(0.04f, -0.22f, 0.04f, 0.020f, 0.018f, 0.09f, legOrange, rotY = 0.5f)
    }.build())

    fun makeWing(side: Float): GpuMesh = GpuMesh(MeshBuilder().apply {
      addEllipsoid(side * 0.04f, -0.05f, -0.04f, 0.065f, 0.12f, 0.19f, featherWarm, stacks = 5, slices = 7, rotX = 0.18f)
    }.build())

    val tail = MeshBuilder().apply {
      addEllipsoid(0f, 0.08f, -0.08f, 0.09f, 0.14f, 0.11f, featherWarm, stacks = 5, slices = 7, rotX = -0.5f)
      addEllipsoid(-0.05f, 0.12f, -0.10f, 0.05f, 0.11f, 0.08f, featherLight, stacks = 4, slices = 6, rotX = -0.5f)
      addEllipsoid(0.05f, 0.12f, -0.10f, 0.05f, 0.11f, 0.08f, featherLight, stacks = 4, slices = 6, rotX = -0.5f)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 0.56f, headPivotZ = 0.18f,
      legFL = makeLeg(), legFR = makeLeg(),
      legBL = makeWing(-1f), legBR = makeWing(1f),
      legPivotY = 0.24f, legOffsetX = 0.095f, legFrontZ = 0.02f, legBackZ = 0f,
      tail = GpuMesh(tail), tailPivotY = 0.52f, tailPivotZ = -0.26f,
      isBipedWithWings = true, wingOffsetX = 0.22f, wingPivotY = 0.48f, wingPivotZ = 0.02f,
      shadowScale = 0.62f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(1.0f, 0.96f, 0.85f),
    )
  }

  private fun buildDuckRig(): AnimalRigMeshes {
    val mallardGreen = 0x267554
    val breastWarm = 0x8F5A3E
    val bodyGrey = 0xDAD5C9
    val neckRing = 0xF7F5EE
    val billGold = 0xF3AF32
    val footOrange = 0xEE8B2E

    val body = MeshBuilder().apply {
      addEllipsoid(0f, 0.34f, -0.02f, 0.24f, 0.18f, 0.36f, bodyGrey, stacks = 7, slices = 10)
      addEllipsoid(0f, 0.37f, 0.22f, 0.21f, 0.17f, 0.18f, breastWarm, stacks = 6, slices = 9)
      addTaperedCylinder(0f, 0.44f, 0.23f, 0.16f, 0.12f, 0.105f, breastWarm, slices = 8)
      // Cute white mallard collar ring
      addEllipsoid(0f, 0.54f, 0.23f, 0.12f, 0.032f, 0.12f, neckRing, stacks = 4, slices = 8)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.12f, 0.03f, 0.135f, 0.125f, 0.155f, mallardGreen, stacks = 7, slices = 10)
      // Wide charming rounded duck bill
      addEllipsoid(0f, 0.09f, 0.21f, 0.095f, 0.042f, 0.12f, billGold, stacks = 5, slices = 8)
      addEllipsoid(0f, 0.10f, 0.30f, 0.068f, 0.026f, 0.04f, 0xD48F22, stacks = 4, slices = 6)
      addCuteEye(-0.105f, 0.155f, 0.115f, 0.033f, -1f)
      addCuteEye(0.105f, 0.155f, 0.115f, 0.033f, 1f)
      addEllipsoid(-0.115f, 0.105f, 0.13f, 0.032f, 0.020f, 0.020f, 0xF4B0AE, stacks = 4, slices = 5)
      addEllipsoid(0.115f, 0.105f, 0.13f, 0.032f, 0.020f, 0.020f, 0xF4B0AE, stacks = 4, slices = 5)
    }.build()

    fun makeWebFoot(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.18f, 0f, 0.20f, 0.022f, 0.028f, footOrange, slices = 6)
      addEllipsoid(0f, -0.19f, 0.06f, 0.068f, 0.018f, 0.088f, footOrange, stacks = 4, slices = 6)
    }.build())

    fun makeWing(side: Float): GpuMesh = GpuMesh(MeshBuilder().apply {
      addEllipsoid(side * 0.04f, -0.02f, -0.04f, 0.055f, 0.10f, 0.24f, 0x9E988C, stacks = 5, slices = 7)
      // Tiny blue speculum accent feather
      addEllipsoid(side * 0.075f, -0.02f, -0.06f, 0.026f, 0.05f, 0.09f, 0x2F6E9E, stacks = 4, slices = 6)
    }.build())

    val tail = MeshBuilder().apply {
      addCone(0f, 0.02f, -0.05f, 0.18f, 0.08f, 0x56544F, slices = 6, rotX = -1.0f)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 0.56f, headPivotZ = 0.22f,
      legFL = makeWebFoot(), legFR = makeWebFoot(),
      legBL = makeWing(-1f), legBR = makeWing(1f),
      legPivotY = 0.20f, legOffsetX = 0.10f, legFrontZ = 0.0f, legBackZ = 0f,
      tail = GpuMesh(tail), tailPivotY = 0.40f, tailPivotZ = -0.34f,
      isBipedWithWings = true, wingOffsetX = 0.23f, wingPivotY = 0.40f, wingPivotZ = -0.02f,
      shadowScale = 0.72f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(0.85f, 0.94f, 0.94f),
    )
  }

  private fun buildDeerRig(): AnimalRigMeshes {
    val fawn = 0xC69362
    val fawnLight = 0xE5C69D
    val bellyCream = 0xF5ECDC
    val spotWhite = 0xFAF3E3
    val antler = 0x6E533E
    val hoof = 0x352B25

    val body = MeshBuilder().apply {
      addEllipsoid(0f, 0.92f, 0f, 0.30f, 0.30f, 0.62f, fawn, stacks = 7, slices = 10)
      addEllipsoid(0f, 0.80f, 0.04f, 0.24f, 0.18f, 0.48f, bellyCream, stacks = 5, slices = 8)
      // Cute dorsal cream spots
      addEllipsoid(-0.16f, 1.12f, 0.16f, 0.06f, 0.04f, 0.07f, spotWhite, stacks = 4, slices = 6)
      addEllipsoid(0.18f, 1.10f, 0.02f, 0.06f, 0.04f, 0.07f, spotWhite, stacks = 4, slices = 6)
      addEllipsoid(-0.14f, 1.09f, -0.18f, 0.06f, 0.04f, 0.07f, spotWhite, stacks = 4, slices = 6)
      addEllipsoid(0.15f, 1.11f, -0.30f, 0.06f, 0.04f, 0.07f, spotWhite, stacks = 4, slices = 6)
      // Graceful long neck
      addTaperedCylinder(0f, 0.95f, 0.42f, 0.52f, 0.17f, 0.125f, fawn, slices = 9, rotX = 0.28f)
      addEllipsoid(0f, 1.10f, 0.55f, 0.12f, 0.22f, 0.10f, bellyCream, stacks = 5, slices = 7)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.08f, 0.14f, 0.16f, 0.155f, 0.22f, fawn, stacks = 7, slices = 10)
      addEllipsoid(0f, 0.02f, 0.34f, 0.095f, 0.082f, 0.11f, fawnLight, stacks = 5, slices = 8)
      addEllipsoid(0f, 0.05f, 0.43f, 0.042f, 0.030f, 0.026f, 0x2F231E, stacks = 4, slices = 6) // dark nose
      // Tall alert woodland ears
      addEllipsoid(-0.18f, 0.18f, 0.04f, 0.14f, 0.055f, 0.065f, fawn, stacks = 5, slices = 7, rotZ = 0.65f, rotY = -0.18f)
      addEllipsoid(0.18f, 0.18f, 0.04f, 0.14f, 0.055f, 0.065f, fawn, stacks = 5, slices = 7, rotZ = -0.65f, rotY = 0.18f)
      addEllipsoid(-0.18f, 0.18f, 0.06f, 0.09f, 0.032f, 0.035f, bellyCream, stacks = 4, slices = 6, rotZ = 0.65f)
      addEllipsoid(0.18f, 0.18f, 0.06f, 0.09f, 0.032f, 0.035f, bellyCream, stacks = 4, slices = 6, rotZ = -0.65f)
      // Charming delicate antlers
      addCurvedHorn(-0.07f, 0.22f, 0.08f, -1f, 0.028f, 0.36f, 0.10f, antler, segments = 4)
      addCurvedHorn(0.07f, 0.22f, 0.08f, 1f, 0.028f, 0.36f, 0.10f, antler, segments = 4)
      addTaperedCylinder(-0.13f, 0.36f, 0.08f, 0.16f, 0.018f, 0.008f, antler, slices = 5, rotZ = 0.72f)
      addTaperedCylinder(0.13f, 0.36f, 0.08f, 0.16f, 0.018f, 0.008f, antler, slices = 5, rotZ = -0.72f)
      // Big expressive eyes + adorable rosy cheeks
      addCuteEye(-0.115f, 0.115f, 0.265f, 0.050f, -1f, 0x221A16)
      addCuteEye(0.115f, 0.115f, 0.265f, 0.050f, 1f, 0x221A16)
      addEllipsoid(-0.135f, 0.03f, 0.25f, 0.044f, 0.028f, 0.024f, 0xF4ABA8, stacks = 4, slices = 5)
      addEllipsoid(0.135f, 0.03f, 0.25f, 0.044f, 0.028f, 0.024f, 0xF4ABA8, stacks = 4, slices = 5)
    }.build()

    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.68f, 0f, 0.70f, 0.048f, 0.078f, fawn, slices = 8)
      addTaperedCylinder(0f, -0.74f, 0f, 0.09f, 0.052f, 0.048f, hoof, slices = 8)
    }.build())

    val tail = MeshBuilder().apply {
      addEllipsoid(0f, 0.05f, -0.08f, 0.095f, 0.13f, 0.085f, bellyCream, stacks = 5, slices = 7, rotX = -0.4f)
    }.build()

    return AnimalRigMeshes(
      body = GpuMesh(body), head = GpuMesh(head),
      headPivotY = 1.38f, headPivotZ = 0.54f,
      legFL = makeLeg(), legFR = makeLeg(), legBL = makeLeg(), legBR = makeLeg(),
      legPivotY = 0.74f, legOffsetX = 0.18f, legFrontZ = 0.40f, legBackZ = -0.40f,
      tail = GpuMesh(tail), tailPivotY = 1.00f, tailPivotZ = -0.58f,
      isBipedWithWings = false, wingOffsetX = 0f, wingPivotY = 0f, wingPivotZ = 0f,
      shadowScale = 1.25f, groundOffset = 0f,
      puffColorRgb = floatArrayOf(0.92f, 0.80f, 0.63f),
    )
  }

  /**
   * Stylized charming human hunter whose clothing & hat adapt to each map!
   */
  fun createHunterRig(outfit: HunterOutfit): HunterRigMeshes {
    val skin = 0xECC5A3
    val wood = 0x7A4B2A
    val metal = 0x3F464E
    val brass = 0xD6AD4B

    val torso = MeshBuilder().apply {
      // Coat body
      addTaperedCylinder(0f, 0.76f, 0f, 0.68f, 0.28f, 0.30f, outfit.coatHex, slices = 10)
      // Vest overlay
      addTaperedCylinder(0f, 0.86f, 0.01f, 0.52f, 0.295f, 0.305f, outfit.vestHex, slices = 10)
      // Scarf collar
      addEllipsoid(0f, 1.44f, 0.02f, 0.24f, 0.08f, 0.22f, outfit.scarfHex, stacks = 5, slices = 9)
      // Backpack + cozy rolled blanket + brass canteen pouch
      addSoftBox(0f, 1.15f, -0.28f, 0.40f, 0.46f, 0.22f, outfit.packHex)
      addSoftBox(0f, 1.32f, -0.34f, 0.34f, 0.14f, 0.14f, outfit.hatBandHex)
      addTaperedCylinder(-0.18f, 1.44f, -0.28f, 0.36f, 0.075f, 0.075f, 0xC8A570, slices = 8, rotZ = -1.57f)
      addEllipsoid(0.28f, 0.96f, -0.10f, 0.09f, 0.12f, 0.09f, brass, stacks = 4, slices = 6)
      // Rounded shoulder epaulets for stronger silhouette
      addEllipsoid(-0.30f, 1.38f, 0.02f, 0.13f, 0.09f, 0.14f, outfit.coatHex, stacks = 4, slices = 7)
      addEllipsoid(0.30f, 1.38f, 0.02f, 0.13f, 0.09f, 0.14f, outfit.coatHex, stacks = 4, slices = 7)
      // Belt
      addTaperedCylinder(0f, 0.82f, 0f, 0.10f, 0.295f, 0.295f, outfit.bootHex, slices = 10)
      addSoftBox(0f, 0.87f, 0.29f, 0.12f, 0.09f, 0.04f, brass)
    }.build()

    val head = MeshBuilder().apply {
      addEllipsoid(0f, 0.22f, 0f, 0.21f, 0.23f, 0.21f, skin, stacks = 7, slices = 10)
      // Cute stylized nose & mustache/beard hint
      addEllipsoid(0f, 0.20f, 0.20f, 0.045f, 0.04f, 0.05f, 0xDFAC89, stacks = 4, slices = 6)
      addEllipsoid(0f, 0.10f, 0.14f, 0.14f, 0.08f, 0.11f, 0x624630, stacks = 5, slices = 7)
      // Friendly keen eyes
      addCuteEye(-0.08f, 0.26f, 0.18f, 0.032f, -1f, 0x22201E)
      addCuteEye(0.08f, 0.26f, 0.18f, 0.032f, 1f, 0x22201E)
      // Wide-brim explorer hat matching biome + jauntily tucked feather!
      addTaperedCylinder(0f, 0.34f, 0f, 0.045f, 0.44f, 0.38f, outfit.hatHex, slices = 12)
      addTaperedCylinder(0f, 0.38f, 0f, 0.21f, 0.235f, 0.195f, outfit.hatHex, slices = 10)
      addTaperedCylinder(0f, 0.38f, 0f, 0.058f, 0.24f, 0.235f, outfit.hatBandHex, slices = 10)
      addEllipsoid(0.24f, 0.48f, -0.05f, 0.035f, 0.15f, 0.065f, 0xE65C4B, stacks = 4, slices = 6, rotZ = -0.35f)
    }.build()

    fun makeLeg(): GpuMesh = GpuMesh(MeshBuilder().apply {
      addTaperedCylinder(0f, -0.56f, 0f, 0.58f, 0.095f, 0.125f, outfit.pantsHex, slices = 8)
      addTaperedCylinder(0f, -0.76f, 0.02f, 0.24f, 0.10f, 0.098f, outfit.bootHex, slices = 8)
      addSoftBox(0f, -0.72f, 0.08f, 0.15f, 0.10f, 0.22f, outfit.bootHex)
    }.build())

    // Arms + stylized spotting/tranquilizer rifle with brass scope (pivoted at shoulder)
    val arms = MeshBuilder().apply {
      // Right arm
      addTaperedCylinder(0.28f, -0.06f, 0.22f, 0.48f, 0.072f, 0.088f, outfit.coatHex, slices = 7, rotX = 1.45f, rotZ = -0.15f)
      addEllipsoid(0.18f, -0.03f, 0.44f, 0.068f, 0.065f, 0.068f, skin, stacks = 4, slices = 6)
      // Left arm supporting rifle foregrip
      addTaperedCylinder(-0.28f, -0.04f, 0.26f, 0.56f, 0.070f, 0.086f, outfit.coatHex, slices = 7, rotX = 1.48f, rotZ = 0.28f)
      addEllipsoid(0.05f, -0.01f, 0.72f, 0.065f, 0.062f, 0.065f, skin, stacks = 4, slices = 6)
      // Wooden rifle stock & receiver
      addSoftBox(0.12f, 0.02f, 0.42f, 0.085f, 0.13f, 0.56f, wood)
      // Barrel & tip
      addTaperedCylinder(0.12f, 0.04f, 0.65f, 0.78f, 0.032f, 0.026f, metal, slices = 8, rotX = (PI * 0.5).toFloat())
      // Brass optical scope on top
      addTaperedCylinder(0.12f, 0.13f, 0.40f, 0.34f, 0.038f, 0.042f, brass, slices = 8, rotX = (PI * 0.5).toFloat())
      addEllipsoid(0.12f, 0.13f, 0.74f, 0.038f, 0.038f, 0.015f, 0x7ED7F2, stacks = 4, slices = 6) // cyan glass lens glint
    }.build()

    return HunterRigMeshes(
      torso = GpuMesh(torso),
      head = GpuMesh(head),
      legL = makeLeg(),
      legR = makeLeg(),
      armsWithRifle = GpuMesh(arms),
    )
  }
}
