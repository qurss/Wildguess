package com.example.game.engine

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.core.AnimalAction
import com.example.game.core.AnimalEntity
import com.example.game.core.GameMode
import com.example.game.core.GamePhase
import com.example.game.core.GameSimulation
import com.example.game.core.HunterEntity
import com.example.game.core.HudSnapshot
import com.example.game.world.PropKind
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class GameRenderer(
  private val sim: GameSimulation,
  private val onHudUpdate: (HudSnapshot) -> Unit,
) : GLSurfaceView.Renderer {

  private var litProg = 0
  private var waterProg = 0
  private var skyProg = 0
  private var shadowProg = 0

  private var envMeshes: EnvironmentMeshSet? = null
  private var animalRig: AnimalRigMeshes? = null
  private var hunterRig: HunterRigMeshes? = null
  private var puffSphereMesh: GpuMesh? = null
  private var loadedMapVersion = -1
  private var surfaceAspect = 16f / 9f
  private var currentFov = 52f

  private val projMat = FloatArray(16)
  private val viewMat = FloatArray(16)
  private val vpMat = FloatArray(16)
  private val modelMat = FloatArray(16)
  private val torsoMat = FloatArray(16)
  private val childMat = FloatArray(16)
  private val mvpMat = FloatArray(16)

  private var smoothCamX = 0f; private var smoothCamY = 4f; private var smoothCamZ = 10f
  private var smoothLookX = 0f; private var smoothLookY = 1f; private var smoothLookZ = 0f
  private var cameraInit = false

  private var lastFrameNanos = 0L
  private var hudAccumSec = 0f

  private var uLitMvp = 0; private var uLitModel = 0; private var uLitTime = 0; private var uLitSway = 0
  private var uLitSunDir = 0; private var uLitSunCol = 0; private var uLitSkyCol = 0; private var uLitGroundBounce = 0
  private var uLitFogCol = 0; private var uLitFogStart = 0; private var uLitFogEnd = 0
  private var uLitCamPos = 0; private var uLitTint = 0; private var uLitAlpha = 0; private var uLitRim = 0

  private var uWatMvp = 0; private var uWatModel = 0; private var uWatTime = 0
  private var uWatSunDir = 0; private var uWatSkyCol = 0; private var uWatFogCol = 0
  private var uWatFogStart = 0; private var uWatFogEnd = 0; private var uWatCamPos = 0

  private var uSkyMvp = 0; private var uSkyZenith = 0; private var uSkyHorizon = 0; private var uSkySunDir = 0; private var uSkySunCol = 0
  private var uShadMvp = 0; private var uShadOpacity = 0

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glEnable(GLES30.GL_CULL_FACE)
    GLES30.glCullFace(GLES30.GL_BACK)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

    litProg = Shaders.compileProgram(Shaders.LIT_VERTEX, Shaders.LIT_FRAGMENT)
    waterProg = Shaders.compileProgram(Shaders.WATER_VERTEX, Shaders.WATER_FRAGMENT)
    skyProg = Shaders.compileProgram(Shaders.SKY_VERTEX, Shaders.SKY_FRAGMENT)
    shadowProg = Shaders.compileProgram(Shaders.SHADOW_VERTEX, Shaders.SHADOW_FRAGMENT)

    cacheUniformLocations()

    puffSphereMesh = GpuMesh(MeshBuilder().apply {
      addEllipsoid(0f, 0f, 0f, 1f, 1f, 1f, 0xFFFFFF, stacks = 5, slices = 7, topShade = 1.05f, bottomShade = 0.88f)
    }.build())

    loadedMapVersion = -1
    ensureWorldMeshesLoaded()
    lastFrameNanos = System.nanoTime()
  }

  private fun cacheUniformLocations() {
    uLitMvp = GLES30.glGetUniformLocation(litProg, "uMvp")
    uLitModel = GLES30.glGetUniformLocation(litProg, "uModel")
    uLitTime = GLES30.glGetUniformLocation(litProg, "uTime")
    uLitSway = GLES30.glGetUniformLocation(litProg, "uSwayAmp")
    uLitSunDir = GLES30.glGetUniformLocation(litProg, "uSunDir")
    uLitSunCol = GLES30.glGetUniformLocation(litProg, "uSunColor")
    uLitSkyCol = GLES30.glGetUniformLocation(litProg, "uSkyColor")
    uLitGroundBounce = GLES30.glGetUniformLocation(litProg, "uGroundBounce")
    uLitFogCol = GLES30.glGetUniformLocation(litProg, "uFogColor")
    uLitFogStart = GLES30.glGetUniformLocation(litProg, "uFogStart")
    uLitFogEnd = GLES30.glGetUniformLocation(litProg, "uFogEnd")
    uLitCamPos = GLES30.glGetUniformLocation(litProg, "uCamPos")
    uLitTint = GLES30.glGetUniformLocation(litProg, "uTint")
    uLitAlpha = GLES30.glGetUniformLocation(litProg, "uAlpha")
    uLitRim = GLES30.glGetUniformLocation(litProg, "uRimStrength")

    uWatMvp = GLES30.glGetUniformLocation(waterProg, "uMvp")
    uWatModel = GLES30.glGetUniformLocation(waterProg, "uModel")
    uWatTime = GLES30.glGetUniformLocation(waterProg, "uTime")
    uWatSunDir = GLES30.glGetUniformLocation(waterProg, "uSunDir")
    uWatSkyCol = GLES30.glGetUniformLocation(waterProg, "uSkyColor")
    uWatFogCol = GLES30.glGetUniformLocation(waterProg, "uFogColor")
    uWatFogStart = GLES30.glGetUniformLocation(waterProg, "uFogStart")
    uWatFogEnd = GLES30.glGetUniformLocation(waterProg, "uFogEnd")
    uWatCamPos = GLES30.glGetUniformLocation(waterProg, "uCamPos")

    uSkyMvp = GLES30.glGetUniformLocation(skyProg, "uMvp")
    uSkyZenith = GLES30.glGetUniformLocation(skyProg, "uZenith")
    uSkyHorizon = GLES30.glGetUniformLocation(skyProg, "uHorizon")
    uSkySunDir = GLES30.glGetUniformLocation(skyProg, "uSunDir")
    uSkySunCol = GLES30.glGetUniformLocation(skyProg, "uSunColor")

    uShadMvp = GLES30.glGetUniformLocation(shadowProg, "uMvp")
    uShadOpacity = GLES30.glGetUniformLocation(shadowProg, "uOpacity")
  }

  private fun ensureWorldMeshesLoaded() {
    val targetVersion = sim.mapVersion
    if (loadedMapVersion == targetVersion) return

    envMeshes?.release()
    animalRig?.release()
    hunterRig?.release()

    synchronized(sim.worldLock) {
      envMeshes = EnvironmentMeshLibrary.buildForMap(sim.map)
      animalRig = AnimalMeshLibrary.createAnimalRig(sim.currentSpecies)
      hunterRig = AnimalMeshLibrary.createHunterRig(sim.map.config.hunterOutfit)
      loadedMapVersion = sim.mapVersion
      cameraInit = false
    }
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    GLES30.glViewport(0, 0, width, height)
    surfaceAspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
    Matrix.perspectiveM(projMat, 0, currentFov, surfaceAspect, 0.25f, 165f)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.nanoTime()
    val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
    lastFrameNanos = now

    sim.step(dt)
    ensureWorldMeshesLoaded()

    val env = envMeshes ?: return
    val aRig = animalRig ?: return
    val hRig = hunterRig ?: return

    hudAccumSec += dt
    if (hudAccumSec >= 0.06f) {
      hudAccumSec = 0f
      onHudUpdate(sim.toHudSnapshot())
    }

    val cfg = sim.map.config
    updateCamera(dt)

    // Dynamic smooth FOV zoom when player uses scope in Hunter Mode
    val targetFov = if (sim.mode == GameMode.HUNTER) 52f - sim.scopeBlend * 26f else 52f
    if (abs(targetFov - currentFov) > 0.05f) {
      currentFov += (targetFov - currentFov) * (dt * 12f).coerceIn(0f, 1f)
      Matrix.perspectiveM(projMat, 0, currentFov, surfaceAspect, 0.25f, 165f)
    }

    GLES30.glClearColor(cfg.fogColorRgb[0], cfg.fogColorRgb[1], cfg.fogColorRgb[2], 1f)
    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

    Matrix.setLookAtM(viewMat, 0, smoothCamX, smoothCamY, smoothCamZ, smoothLookX, smoothLookY, smoothLookZ, 0f, 1f, 0f)
    Matrix.multiplyMM(vpMat, 0, projMat, 0, viewMat, 0)

    // 1. Warm golden sky dome
    GLES30.glDepthMask(false)
    GLES30.glDisable(GLES30.GL_CULL_FACE)
    GLES30.glUseProgram(skyProg)
    Matrix.setIdentityM(modelMat, 0)
    Matrix.translateM(modelMat, 0, smoothCamX, smoothCamY, smoothCamZ)
    Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
    GLES30.glUniformMatrix4fv(uSkyMvp, 1, false, mvpMat, 0)
    GLES30.glUniform3fv(uSkyZenith, 1, cfg.skyZenithRgb, 0)
    GLES30.glUniform3fv(uSkyHorizon, 1, cfg.skyHorizonRgb, 0)
    GLES30.glUniform3fv(uSkySunDir, 1, cfg.sunDir, 0)
    GLES30.glUniform3fv(uSkySunCol, 1, cfg.sunColorRgb, 0)
    env.skySphere.draw()
    GLES30.glDepthMask(true)
    GLES30.glEnable(GLES30.GL_CULL_FACE)

    // 2. Lit pass
    GLES30.glUseProgram(litProg)
    GLES30.glUniform1f(uLitTime, sim.worldTime)
    GLES30.glUniform3fv(uLitSunDir, 1, cfg.sunDir, 0)
    GLES30.glUniform3fv(uLitSunCol, 1, cfg.sunColorRgb, 0)
    GLES30.glUniform3fv(uLitSkyCol, 1, cfg.ambientSkyRgb, 0)
    GLES30.glUniform3fv(uLitGroundBounce, 1, cfg.groundBounceRgb, 0)
    GLES30.glUniform3fv(uLitFogCol, 1, cfg.fogColorRgb, 0)
    GLES30.glUniform1f(uLitFogStart, cfg.fogStart)
    GLES30.glUniform1f(uLitFogEnd, cfg.fogEnd)
    GLES30.glUniform3f(uLitCamPos, smoothCamX, smoothCamY, smoothCamZ)
    GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
    GLES30.glUniform1f(uLitAlpha, 1f)
    GLES30.glUniform1f(uLitSway, 0f)
    GLES30.glUniform1f(uLitRim, 0.16f)

    Matrix.setIdentityM(modelMat, 0)
    drawLit(env.terrain, modelMat)

    synchronized(sim.worldLock) {
      // Fluffy clouds
      GLES30.glUniform1f(uLitRim, 0.28f)
      for (c in sim.map.clouds) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, c.x, c.y, c.z)
        Matrix.scaleM(modelMat, 0, c.scale, c.scale * 0.85f, c.scale)
        drawLit(env.cloudMesh, modelMat)
      }

      // Rich habitat props (trees, rocks, coop, barn, hay, mushrooms, sunflowers, signposts, stepping stones)
      GLES30.glUniform1f(uLitRim, 0.12f)
      for (prop in sim.map.props) {
        val mesh = env.propMeshes[prop.kind] ?: continue
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, prop.x, prop.y, prop.z)
        Matrix.rotateM(modelMat, 0, prop.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMat, 0, prop.scale, prop.scale, prop.scale)
        val sway = when (prop.kind) {
          PropKind.REED_CLUSTER -> 0.085f
          PropKind.SUNFLOWER -> 0.045f
          PropKind.PINE_TREE, PropKind.ROUND_TREE -> 0.015f
          else -> 0f
        }
        val rim = when (prop.kind) {
          PropKind.CAMP_LANTERN -> 0.62f
          PropKind.DISTANT_MOUNTAIN -> 0.08f
          else -> 0.12f
        }
        GLES30.glUniform1f(uLitRim, rim)
        GLES30.glUniform1f(uLitSway, sway)
        drawLit(mesh, modelMat)
      }

      // Lush swaying meadow grass tufts!
      GLES30.glUniform1f(uLitSway, 0.075f)
      for (g in sim.map.grassTufts) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, g.x, g.y, g.z)
        Matrix.rotateM(modelMat, 0, g.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMat, 0, g.scale, g.scale, g.scale)
        GLES30.glUniform3f(
          uLitTint,
          ((g.colorHex shr 16) and 0xFF) / 255f,
          ((g.colorHex shr 8) and 0xFF) / 255f,
          (g.colorHex and 0xFF) / 255f,
        )
        drawLit(env.grassTuftMesh, modelMat)
      }

      // Abundant multi-bloom wildflowers
      GLES30.glUniform1f(uLitSway, 0.065f)
      for (f in sim.map.flowers) {
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, f.x, f.y, f.z)
        Matrix.rotateM(modelMat, 0, f.yaw * (180f / PI.toFloat()), 0f, 1f, 0f)
        Matrix.scaleM(modelMat, 0, f.scale, f.scale, f.scale)
        GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
        drawLit(env.flowerStemMesh, modelMat)
        GLES30.glUniform3f(
          uLitTint,
          ((f.colorHex shr 16) and 0xFF) / 255f,
          ((f.colorHex shr 8) and 0xFF) / 255f,
          (f.colorHex and 0xFF) / 255f,
        )
        drawLit(env.flowerMeshWhite, modelMat)
      }
      GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
      GLES30.glUniform1f(uLitSway, 0f)

      // 3. Soft contact blob shadows
      GLES30.glDepthMask(false)
      GLES30.glUseProgram(shadowProg)
      for (a in sim.animals) {
        if (!a.alive) continue
        if (cfg.hasWater && a.isInWater) continue
        val groundY = sim.map.terrainHeight(a.x, a.z)
        drawShadow(env.shadowQuad, a.x, groundY + 0.03f, a.z, aRig.shadowScale * (1f - a.hopHeight * 0.28f), 0.30f)
      }
      if (!(sim.mode == GameMode.HUNTER && sim.scopeBlend > 0.7f)) {
        drawShadow(env.shadowQuad, sim.hunter.x, sim.hunter.y + 0.03f, sim.hunter.z, 1.35f, 0.36f)
      }
      for (prop in sim.map.props) {
        val sr = when (prop.kind) {
          PropKind.PINE_TREE, PropKind.ROUND_TREE -> 2.9f * prop.scale
          PropKind.ROCK -> 2.1f * prop.scale
          PropKind.HAY_BALE -> 1.85f * prop.scale
          else -> 0f
        }
        if (sr > 0f) drawShadow(env.shadowQuad, prop.x, prop.y + 0.03f, prop.z, sr, 0.22f)
      }
      GLES30.glDepthMask(true)

      // 4. Articulated ultra-cute animals (100% identical rendering across all animals!)
      GLES30.glUseProgram(litProg)
      GLES30.glUniform1f(uLitRim, 0.26f)
      GLES30.glUniform1f(uLitSway, 0f)
      GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
      for (a in sim.animals) {
        drawAnimal(a, aRig)
      }

      // 5. Hunter (hidden when fully zoomed inside scope in Hunter Mode!)
      if (!(sim.mode == GameMode.HUNTER && sim.scopeBlend > 0.72f)) {
        drawHunter(sim.hunter, hRig)
      }

      // 6. Expanding duck water wake rings & calm resting sage rings
      GLES30.glDepthMask(false)
      for (pt in sim.particles) {
        if (!pt.isWaterRing && !pt.isCalmRing) continue
        val t = (pt.age / pt.maxAge).coerceIn(0f, 1f)
        val sc = if (pt.isCalmRing) 0.95f + t * 1.9f else 0.7f + t * 2.1f
        Matrix.setIdentityM(modelMat, 0)
        Matrix.translateM(modelMat, 0, pt.x, pt.y, pt.z)
        Matrix.scaleM(modelMat, 0, sc, 1f, sc)
        if (pt.isCalmRing) {
          GLES30.glUniform3f(uLitTint, pt.r, pt.g, pt.b)
          GLES30.glUniform1f(uLitAlpha, (1f - t) * 0.44f)
        } else {
          GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
          GLES30.glUniform1f(uLitAlpha, (1f - t) * 0.55f)
        }
        drawLit(env.waterRingMesh, modelMat)
      }

      // 7. Projectiles, golden pollen motes, butterflies, sleep Zzz orbs & fluffy impact puffs
      puffSphereMesh?.let { sphere ->
        GLES30.glUniform1f(uLitRim, 0.38f)
        for (pr in sim.projectiles) {
          Matrix.setIdentityM(modelMat, 0)
          Matrix.translateM(modelMat, 0, pr.x, pr.y, pr.z)
          Matrix.scaleM(modelMat, 0, 0.14f, 0.14f, 0.34f)
          GLES30.glUniform3f(uLitTint, 1.0f, 0.90f, 0.36f)
          GLES30.glUniform1f(uLitAlpha, 1f)
          drawLit(sphere, modelMat)
        }
        for (pt in sim.particles) {
          if (pt.isWaterRing || pt.isCalmRing) continue
          val life = (1f - (pt.age / pt.maxAge)).coerceIn(0f, 1f)
          if (pt.isButterfly) {
            val flap = sin(sim.worldTime * 19f + pt.x * 2f)
            val alpha = sin(life * PI.toFloat()).coerceAtLeast(0f) * 0.92f
            GLES30.glUniform3f(uLitTint, pt.r, pt.g, pt.b)
            GLES30.glUniform1f(uLitAlpha, alpha)
            // Left & right fluttering wing pair
            for (side in -1..1 step 2) {
              Matrix.setIdentityM(modelMat, 0)
              Matrix.translateM(modelMat, 0, pt.x + side * pt.size * 0.55f, pt.y, pt.z)
              Matrix.rotateM(modelMat, 0, side * (25f + flap * 38f), 0f, 0f, 1f)
              Matrix.scaleM(modelMat, 0, pt.size * 0.95f, pt.size * 0.22f, pt.size * 1.15f)
              drawLit(sphere, modelMat)
            }
            continue
          }
          if (pt.isSleepOrb) {
            val riseScale = 0.65f + (1f - life) * 0.95f
            val sz = pt.size * riseScale
            val alpha = sin(life * PI.toFloat()).coerceAtLeast(0f) * 0.85f
            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, pt.x, pt.y, pt.z)
            Matrix.scaleM(modelMat, 0, sz, sz, sz)
            GLES30.glUniform3f(uLitTint, pt.r, pt.g, pt.b)
            GLES30.glUniform1f(uLitAlpha, alpha)
            drawLit(sphere, modelMat)
            continue
          }
          val sz = if (pt.isAmbientMote) pt.size * sin(life * PI.toFloat()).coerceAtLeast(0f) else pt.size * (0.45f + 0.85f * life)
          val alpha = if (pt.isAmbientMote) sin(life * PI.toFloat()) * 0.72f else life
          Matrix.setIdentityM(modelMat, 0)
          Matrix.translateM(modelMat, 0, pt.x, pt.y, pt.z)
          Matrix.scaleM(modelMat, 0, sz, sz, sz)
          GLES30.glUniform3f(uLitTint, pt.r, pt.g, pt.b)
          GLES30.glUniform1f(uLitAlpha, alpha)
          drawLit(sphere, modelMat)
        }
        GLES30.glUniform1f(uLitAlpha, 1f)
        GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
      }
      GLES30.glDepthMask(true)
    }

    // 8. Rippling translucent Duck Pond water
    env.water?.let { water ->
      GLES30.glDepthMask(false)
      GLES30.glUseProgram(waterProg)
      Matrix.setIdentityM(modelMat, 0)
      Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
      GLES30.glUniformMatrix4fv(uWatMvp, 1, false, mvpMat, 0)
      GLES30.glUniformMatrix4fv(uWatModel, 1, false, modelMat, 0)
      GLES30.glUniform1f(uWatTime, sim.worldTime)
      GLES30.glUniform3fv(uWatSunDir, 1, cfg.sunDir, 0)
      GLES30.glUniform3fv(uWatSkyCol, 1, cfg.ambientSkyRgb, 0)
      GLES30.glUniform3fv(uWatFogCol, 1, cfg.fogColorRgb, 0)
      GLES30.glUniform1f(uWatFogStart, cfg.fogStart)
      GLES30.glUniform1f(uWatFogEnd, cfg.fogEnd)
      GLES30.glUniform3f(uWatCamPos, smoothCamX, smoothCamY, smoothCamZ)
      water.draw()
      GLES30.glDepthMask(true)
    }
  }

  private fun drawLit(mesh: GpuMesh, model: FloatArray) {
    Matrix.multiplyMM(mvpMat, 0, vpMat, 0, model, 0)
    GLES30.glUniformMatrix4fv(uLitMvp, 1, false, mvpMat, 0)
    GLES30.glUniformMatrix4fv(uLitModel, 1, false, model, 0)
    mesh.draw()
  }

  private fun drawShadow(mesh: GpuMesh, x: Float, y: Float, z: Float, scale: Float, opacity: Float) {
    Matrix.setIdentityM(modelMat, 0)
    Matrix.translateM(modelMat, 0, x, y, z)
    Matrix.scaleM(modelMat, 0, scale, 1f, scale)
    Matrix.multiplyMM(mvpMat, 0, vpMat, 0, modelMat, 0)
    GLES30.glUniformMatrix4fv(uShadMvp, 1, false, mvpMat, 0)
    GLES30.glUniform1f(uShadOpacity, opacity)
    mesh.draw()
  }

  private fun drawAnimal(a: AnimalEntity, rig: AnimalRigMeshes) {
    if (!a.alive && a.hitPopTimer > 0.42f) return

    val deg = (180f / PI.toFloat())
    val gb = a.gaitBlend.coerceIn(0f, 1.35f)
    val rb = a.runBlend.coerceIn(0f, 1f)
    val sit = a.bodySit.coerceIn(0f, 1f)
    val waterDip = if (a.isInWater) -0.18f else 0f

    // Clean hit reaction: quick startled hop & soft puff deflate (no goofy spinning!)
    val popScale = if (!a.alive) {
      val t = (a.hitPopTimer / 0.42f).coerceIn(0f, 1f)
      (1f + sin(t * PI.toFloat()) * 0.20f) * (1f - t)
    } else 1f
    val popLift = if (!a.alive) {
      val t = (a.hitPopTimer / 0.42f).coerceIn(0f, 1f)
      sin(t * PI.toFloat()) * 0.35f
    } else 0f

    // Ground-locked vertical displacement: gentle stride rise proportional to leg length (zero pogo bounce!)
    val legLen = rig.legPivotY.coerceAtLeast(0.18f)
    val walkBob = abs(sin(a.animPhase)) * (legLen * 0.055f) * gb * (1f - rb)
    val gallopArc = maxOf(0f, sin(a.animPhase)) * (legLen * 0.22f) * rb
    val swimBob = if (a.isInWater) sin(sim.worldTime * 3.0f + a.entityKey) * 0.025f else 0f
    val sitDrop = sit * (if (rig.isBipedWithWings) legLen * 0.86f else legLen * 0.72f)

    // Rigid root matrix (NO non-uniform scaling here -> legs & head NEVER shear or detach!)
    Matrix.setIdentityM(modelMat, 0)
    Matrix.translateM(modelMat, 0, a.x, a.y + walkBob + gallopArc + swimBob + a.hopHeight + waterDip - sitDrop + popLift, a.z)
    Matrix.rotateM(modelMat, 0, a.yaw * deg, 0f, 1f, 0f)
    if (popScale != 1f) Matrix.scaleM(modelMat, 0, popScale, popScale, popScale)

    // Gentle body roll (subtle duck/chicken waddle + turn bank)
    val waddle = if (rig.isBipedWithWings) sin(a.animPhase) * 4.5f * gb else sin(a.animPhase) * 1.4f * gb
    val rollDeg = waddle - (a.turnBank * deg) + (a.sleepCurl * (if (a.entityKey % 2 == 0) 6.5f else -6.5f))
    if (abs(rollDeg) > 0.05f) Matrix.rotateM(modelMat, 0, rollDeg, 0f, 0f, 1f)
    if (abs(a.bodyPitch) > 0.05f) Matrix.rotateM(modelMat, 0, a.bodyPitch, 1f, 0f, 0f)

    // Torso ONLY gets subtle breathing + squash/stretch around body center
    val breathScale = 1f + sin(a.breathPhase) * (if (a.sleepCurl > 0.5f) 0.032f else 0.018f)
    val torsoSy = a.squashY * breathScale
    val torsoSxz = 1f / kotlin.math.sqrt(a.squashY.coerceAtLeast(0.85f))
    System.arraycopy(modelMat, 0, torsoMat, 0, 16)
    Matrix.translateM(torsoMat, 0, 0f, rig.headPivotY * 0.65f, 0f)
    Matrix.scaleM(torsoMat, 0, torsoSxz, torsoSy, torsoSxz)
    Matrix.translateM(torsoMat, 0, 0f, -rig.headPivotY * 0.65f, 0f)
    drawLit(rig.body, torsoMat)

    // Head: real neck drop toward grass during GRAZE + cozy sideways sleep curl during SLEEP!
    System.arraycopy(modelMat, 0, childMat, 0, 16)
    val curlSide = if (a.entityKey % 2 == 0) 1f else -1f
    val grazeForwardZ = a.headDropY * 0.24f - a.sleepCurl * 0.08f
    val walkHeadBobY = sin(a.animPhase * 2f) * (legLen * 0.045f) * gb
    val sleepBreathDip = if (a.sleepCurl > 0.2f) sin(a.breathPhase) * 0.025f * a.sleepCurl else 0f
    Matrix.translateM(
      childMat, 0,
      a.sleepCurl * 0.14f * curlSide,
      rig.headPivotY - a.headDropY + walkHeadBobY + sleepBreathDip,
      rig.headPivotZ + grazeForwardZ,
    )
    val idleLookYaw = if (gb < 0.15f && a.action != AnimalAction.GRAZE && a.action != AnimalAction.SLEEP) {
      sin(sim.worldTime * 0.65f + a.entityKey * 1.7f) * 14f
    } else 0f
    val idleLookPitch = if (gb < 0.15f && a.action == AnimalAction.IDLE) {
      sin(sim.worldTime * 0.9f + a.entityKey) * 4.5f
    } else 0f
    val sleepYawDeg = a.sleepCurl * 42f * curlSide
    val sleepRollDeg = a.sleepCurl * 18f * curlSide
    // Counter-stabilize head slightly against gallop body pitch so animals look natural!
    val headPitchDeg = a.headDip * 52f + idleLookPitch - a.bodyPitch * 0.55f + (sin(a.animPhase * 2f) * 3.5f * gb)
    val cutePerkTilt = sin(a.earTwitch * PI.toFloat()) * 6.5f * curlSide
    Matrix.rotateM(childMat, 0, idleLookYaw + sleepYawDeg, 0f, 1f, 0f)
    Matrix.rotateM(childMat, 0, headPitchDeg, 1f, 0f, 0f)
    val totalRoll = cutePerkTilt + sleepRollDeg
    if (abs(totalRoll) > 0.05f) Matrix.rotateM(childMat, 0, totalRoll, 0f, 0f, 1f)
    drawLit(rig.head, childMat)

    // Tail: real side-to-side Z pendulum swish + joyful lift when running
    System.arraycopy(modelMat, 0, childMat, 0, 16)
    Matrix.translateM(childMat, 0, 0f, rig.tailPivotY, rig.tailPivotZ)
    val wagDeg = sin(a.tailPhase + a.entityKey * 0.7f) * (14f + rb * 16f)
    val tailLift = rb * -24f
    if (tailLift != 0f) Matrix.rotateM(childMat, 0, tailLift, 1f, 0f, 0f)
    Matrix.rotateM(childMat, 0, wagDeg, 0f, 0f, 1f)
    drawLit(rig.tail, childMat)

    // Articulated ground-locked legs / wings
    if (rig.isBipedWithWings) {
      val strideAmp = (28f + rb * 16f) * gb
      val swimKick = if (a.isInWater) sin(sim.worldTime * 8.5f + a.entityKey) * 26f + 42f else 0f
      val legLPitch = if (a.isInWater) swimKick else sin(a.animPhase) * strideAmp + sit * 78f
      val legRPitch = if (a.isInWater) -swimKick + 84f else -sin(a.animPhase) * strideAmp + sit * 78f
      drawLimb(modelMat, rig.legFL, -rig.legOffsetX, rig.legPivotY, rig.legFrontZ, legLPitch, 0f)
      drawLimb(modelMat, rig.legFR, rig.legOffsetX, rig.legPivotY, rig.legFrontZ, legRPitch, 0f)

      val flapDeg = when {
        a.action == AnimalAction.SPECIAL -> abs(sin(sim.worldTime * 22f)) * 58f
        rb > 0.25f -> abs(sin(a.animPhase * 1.4f)) * 34f * rb
        else -> 3f + sin(a.breathPhase) * 2.2f
      }
      drawLimb(modelMat, rig.legBL, -rig.wingOffsetX, rig.wingPivotY, rig.wingPivotZ, 0f, -flapDeg)
      drawLimb(modelMat, rig.legBR, rig.wingOffsetX, rig.wingPivotY, rig.wingPivotZ, 0f, flapDeg)
    } else {
      // Blend smoothly between diagonal 4-beat trot (WALK) and bounding gallop (RUN)!
      val trotAmp = 29f * gb
      val gallopAmp = 42f * gb
      val flTrot = sin(a.animPhase) * trotAmp
      val frTrot = -sin(a.animPhase) * trotAmp
      val blTrot = -sin(a.animPhase) * trotAmp
      val brTrot = sin(a.animPhase) * trotAmp

      val flGal = sin(a.animPhase) * gallopAmp
      val frGal = sin(a.animPhase + 0.35f) * gallopAmp
      val blGal = sin(a.animPhase + PI.toFloat()) * gallopAmp
      val brGal = sin(a.animPhase + PI.toFloat() + 0.35f) * gallopAmp

      // Proper tucked sleep/rest fold: front legs fold back under chest (+76°), hind legs forward (-76°)
      val frontTuck = sit * 76f
      val backTuck = -sit * 76f
      val tuckLift = sit * (legLen * 0.08f)

      drawLimb(modelMat, rig.legFL, -rig.legOffsetX, rig.legPivotY + tuckLift, rig.legFrontZ, flTrot * (1f - rb) + flGal * rb + frontTuck, 0f)
      drawLimb(modelMat, rig.legFR, rig.legOffsetX, rig.legPivotY + tuckLift, rig.legFrontZ, frTrot * (1f - rb) + frGal * rb + frontTuck, 0f)
      drawLimb(modelMat, rig.legBL, -rig.legOffsetX, rig.legPivotY + tuckLift, rig.legBackZ, blTrot * (1f - rb) + blGal * rb + backTuck, 0f)
      drawLimb(modelMat, rig.legBR, rig.legOffsetX, rig.legPivotY + tuckLift, rig.legBackZ, brTrot * (1f - rb) + brGal * rb + backTuck, 0f)
    }
  }

  private fun drawLimb(parent: FloatArray, mesh: GpuMesh, ox: Float, oy: Float, oz: Float, pitchX: Float, rollZ: Float) {
    System.arraycopy(parent, 0, childMat, 0, 16)
    Matrix.translateM(childMat, 0, ox, oy, oz)
    if (pitchX != 0f) Matrix.rotateM(childMat, 0, pitchX, 1f, 0f, 0f)
    if (rollZ != 0f) Matrix.rotateM(childMat, 0, rollZ, 0f, 0f, 1f)
    drawLit(mesh, childMat)
  }

  private fun drawHunter(h: HunterEntity, rig: HunterRigMeshes) {
    val deg = (180f / PI.toFloat())
    val speed = hypot(h.vx, h.vz)
    val mb = (speed / 2.6f).coerceIn(0f, 1.2f)
    val bob = abs(sin(h.walkPhase)) * 0.052f * mb + sin(sim.worldTime * 1.9f) * 0.012f * (1f - mb)
    val crouch = h.aimProgress * 0.09f

    Matrix.setIdentityM(modelMat, 0)
    Matrix.translateM(modelMat, 0, h.x, h.y + bob - crouch, h.z)
    Matrix.rotateM(modelMat, 0, h.yaw * deg, 0f, 1f, 0f)
    // Natural forward lean when walking & torso counter-twist
    val leanDeg = 3.5f * mb + h.aimProgress * 5f
    val twistDeg = sin(h.walkPhase) * 4.5f * mb
    Matrix.rotateM(modelMat, 0, twistDeg, 0f, 1f, 0f)
    Matrix.rotateM(modelMat, 0, leanDeg, 1f, 0f, 0f)
    drawLit(rig.torso, modelMat)

    System.arraycopy(modelMat, 0, childMat, 0, 16)
    Matrix.translateM(childMat, 0, 0f, 1.46f, 0f)
    Matrix.rotateM(childMat, 0, h.lookYawOffset * deg - twistDeg * 0.6f, 0f, 1f, 0f)
    Matrix.rotateM(childMat, 0, -leanDeg * 0.5f, 1f, 0f, 0f)
    drawLit(rig.head, childMat)

    // Legs remain aligned under root without torso lean
    Matrix.setIdentityM(torsoMat, 0)
    Matrix.translateM(torsoMat, 0, h.x, h.y + bob - crouch, h.z)
    Matrix.rotateM(torsoMat, 0, h.yaw * deg, 0f, 1f, 0f)
    val stride = sin(h.walkPhase) * 32f * mb
    drawLimb(torsoMat, rig.legL, -0.15f, 0.76f, 0f, stride, 0f)
    drawLimb(torsoMat, rig.legR, 0.15f, 0.76f, 0f, -stride, 0f)

    // Rifle arms smoothly track target pitch & crisp kickback recoil
    System.arraycopy(modelMat, 0, childMat, 0, 16)
    val recoilKick = h.recoilTimer * 0.16f
    Matrix.translateM(childMat, 0, 0f, 1.32f + h.aimProgress * 0.04f, 0.08f - recoilKick)
    val lowerAngle = (1f - h.aimProgress) * 26f + (h.aimPitch * deg * h.aimProgress) - (h.recoilTimer * 24f)
    Matrix.rotateM(childMat, 0, lowerAngle, 1f, 0f, 0f)
    drawLit(rig.armsWithRifle, childMat)

    if (h.muzzleFlashTimer > 0f) {
      puffSphereMesh?.let { sphere ->
        Matrix.translateM(childMat, 0, 0.12f, 0.04f, 1.15f)
        val fs = 0.24f * (h.muzzleFlashTimer / 0.14f)
        Matrix.scaleM(childMat, 0, fs, fs, fs)
        GLES30.glUniform3f(uLitTint, 1f, 0.92f, 0.50f)
        drawLit(sphere, childMat)
        GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
      }
    }

    // Diegetic 3D floating suspicion/aim gem above hunter in Animal Mode!
    if (sim.mode == GameMode.ANIMAL && h.alertLevel > 0.28f) {
      puffSphereMesh?.let { sphere ->
        val pulse = 1f + sin(sim.worldTime * (if (h.alertLevel > 0.85f) 14f else 5f)) * 0.18f
        val r = if (h.alertLevel > 0.85f) 0.96f else 0.98f
        val g = if (h.alertLevel > 0.85f) 0.34f else 0.78f
        val b = if (h.alertLevel > 0.85f) 0.28f else 0.22f
        val gemSize = (0.11f + h.alertLevel * 0.08f) * pulse
        Matrix.setIdentityM(childMat, 0)
        Matrix.translateM(childMat, 0, h.x, h.y + 2.32f + sin(sim.worldTime * 3.8f) * 0.06f, h.z)
        Matrix.scaleM(childMat, 0, gemSize, gemSize * (if (h.alertLevel > 0.85f) 1.55f else 1.1f), gemSize)
        GLES30.glUniform3f(uLitTint, r, g, b)
        GLES30.glUniform1f(uLitRim, 0.5f)
        drawLit(sphere, childMat)
        GLES30.glUniform3f(uLitTint, 1f, 1f, 1f)
        GLES30.glUniform1f(uLitRim, 0.26f)
      }
    }
  }

  private fun updateCamera(dt: Float) {
    val sp = sim.currentSpecies
    val targetX: Float; val targetY: Float; val targetZ: Float
    val lookX: Float; val lookY: Float; val lookZ: Float

    val player = sim.getPlayerAnimal()
    when {
      sim.phase == GamePhase.TITLE -> {
        val orbitR = 13.0f
        targetX = sin(sim.cameraYaw) * orbitR
        targetZ = cos(sim.cameraYaw) * orbitR
        targetY = sim.map.terrainHeight(targetX, targetZ) + 4.9f
        lookX = 0f; lookY = sim.map.waterSurfaceOrGroundY(0f, 0f) + 0.95f; lookZ = 0f
      }
      sim.mode == GameMode.HUNTER -> {
        val h = sim.hunter
        val fwdX = -sin(sim.cameraYaw); val fwdZ = -cos(sim.cameraYaw)
        val rightX = cos(sim.cameraYaw); val rightZ = -sin(sim.cameraYaw)
        val sb = sim.scopeBlend
        val dist = 5.4f * (1f - sb) + 0.15f * sb
        val shoulder = 0.72f * (1f - sb)
        val eyeY = h.y + 1.56f + (1f - sb) * 0.65f
        targetX = h.x - fwdX * dist + rightX * shoulder
        targetZ = h.z - fwdZ * dist + rightZ * shoulder
        targetY = maxOf(eyeY + sin(sim.cameraPitch) * dist * 0.65f, sim.map.terrainHeight(targetX, targetZ) + 1.25f)
        lookX = h.x + fwdX * 18f
        lookY = h.y + 1.45f - sin(sim.cameraPitch) * 14f
        lookZ = h.z + fwdZ * 18f
      }
      player != null -> {
        val dist = sp.cameraDistance
        val horizDist = dist * cos(sim.cameraPitch)
        val vertOffset = dist * sin(sim.cameraPitch) + sp.cameraHeight * 0.45f
        targetX = player.x + sin(sim.cameraYaw) * horizDist
        targetZ = player.z + cos(sim.cameraYaw) * horizDist
        targetY = maxOf(player.y + vertOffset, sim.map.terrainHeight(targetX, targetZ) + 1.3f)
        lookX = player.x; lookY = player.y + sp.eyeHeight * 0.78f; lookZ = player.z
      }
      else -> {
        targetX = 0f; targetY = 5f; targetZ = 10f; lookX = 0f; lookY = 1f; lookZ = 0f
      }
    }

    if (!cameraInit) {
      smoothCamX = targetX; smoothCamY = targetY; smoothCamZ = targetZ
      smoothLookX = lookX; smoothLookY = lookY; smoothLookZ = lookZ
      cameraInit = true
    } else {
      val k = (dt * (if (sim.mode == GameMode.HUNTER) 14f else 9f)).coerceIn(0f, 1f)
      smoothCamX += (targetX - smoothCamX) * k
      smoothCamY += (targetY - smoothCamY) * k
      smoothCamZ += (targetZ - smoothCamZ) * k
      smoothLookX += (lookX - smoothLookX) * k
      smoothLookY += (lookY - smoothLookY) * k
      smoothLookZ += (lookZ - smoothLookZ) * k
    }

    if (sim.screenShake > 0f) {
      val s = sim.screenShake * 0.25f
      smoothCamX += sin(sim.worldTime * 57f) * s
      smoothCamY += cos(sim.worldTime * 49f) * s * 0.7f
    }
  }
}
