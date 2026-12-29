package com.example.game.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Builds clean, smooth-shaded rounded low-poly geometry (ellipsoids, tapered capsules,
 * rounded boxes, cones, cylinders, beveled puffs) into a single vertex-colored MeshData.
 */
class MeshBuilder {
  private val verts = ArrayList<Float>(1024)
  private val inds = ArrayList<Int>(2048)

  private fun pushVertex(
    px: Float, py: Float, pz: Float,
    nx: Float, ny: Float, nz: Float,
    r: Float, g: Float, b: Float,
  ): Int {
    val idx = verts.size / MeshData.STRIDE_FLOATS
    val nl = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
    verts.add(px); verts.add(py); verts.add(pz)
    verts.add(nx / nl); verts.add(ny / nl); verts.add(nz / nl)
    verts.add(r); verts.add(g); verts.add(b)
    return idx
  }

  private fun pushTri(a: Int, b: Int, c: Int) {
    inds.add(a); inds.add(b); inds.add(c)
  }

  /** Helper to unpack 0xRRGGBB into floats. */
  fun rgb(hex: Int): Triple<Float, Float, Float> {
    val r = ((hex shr 16) and 0xFF) / 255f
    val g = ((hex shr 8) and 0xFF) / 255f
    val b = (hex and 0xFF) / 255f
    return Triple(r, g, b)
  }

  /**
   * Soft rounded ellipsoid with smooth outward normals (looks adorable & plump in low-poly!).
   * Optional rotation around X/Y/Z in radians.
   */
  fun addEllipsoid(
    cx: Float, cy: Float, cz: Float,
    rx: Float, ry: Float, rz: Float,
    colorHex: Int,
    stacks: Int = 7,
    slices: Int = 10,
    rotX: Float = 0f,
    rotY: Float = 0f,
    rotZ: Float = 0f,
    topShade: Float = 1.0f,
    bottomShade: Float = 0.88f,
  ) {
    val (cr, cg, cb) = rgb(colorHex)
    val base = verts.size / MeshData.STRIDE_FLOATS
    for (i in 0..stacks) {
      val v = i.toFloat() / stacks
      val phi = v * PI.toFloat()
      val sinP = sin(phi)
      val cosP = cos(phi)
      val shade = bottomShade + (topShade - bottomShade) * ((cosP + 1f) * 0.5f)
      for (j in 0..slices) {
        val u = j.toFloat() / slices
        val theta = u * (2f * PI.toFloat())
        val lx = sinP * cos(theta)
        val ly = cosP
        val lz = sinP * sin(theta)

        val p = rotateVec(lx * rx, ly * ry, lz * rz, rotX, rotY, rotZ)
        val n = rotateVec(lx / rx.coerceAtLeast(1e-4f), ly / ry.coerceAtLeast(1e-4f), lz / rz.coerceAtLeast(1e-4f), rotX, rotY, rotZ)
        pushVertex(cx + p.first, cy + p.second, cz + p.third, n.first, n.second, n.third, cr * shade, cg * shade, cb * shade)
      }
    }
    val row = slices + 1
    for (i in 0 until stacks) {
      for (j in 0 until slices) {
        val a = base + i * row + j
        val b = a + row
        pushTri(a, b, a + 1)
        pushTri(a + 1, b, b + 1)
      }
    }
  }

  /**
   * Tapered vertical cylinder/frustum with rounded end caps — ideal for legs, necks, tree trunks, hats, horns.
   */
  fun addTaperedCylinder(
    cx: Float, bottomY: Float, cz: Float,
    height: Float,
    bottomRadius: Float,
    topRadius: Float,
    colorHex: Int,
    slices: Int = 10,
    rotX: Float = 0f,
    rotY: Float = 0f,
    rotZ: Float = 0f,
    capTop: Boolean = true,
    capBottom: Boolean = true,
    topShade: Float = 1.04f,
    bottomShade: Float = 0.86f,
  ) {
    val (cr, cg, cb) = rgb(colorHex)
    val base = verts.size / MeshData.STRIDE_FLOATS
    for (i in 0..1) {
      val rad = if (i == 0) bottomRadius else topRadius
      val ly = if (i == 0) 0f else height
      val sh = if (i == 0) bottomShade else topShade
      for (j in 0..slices) {
        val theta = j.toFloat() / slices * 2f * PI.toFloat()
        val dx = cos(theta)
        val dz = sin(theta)
        val p = rotateVec(dx * rad, ly, dz * rad, rotX, rotY, rotZ)
        val slopeY = (bottomRadius - topRadius) / height.coerceAtLeast(0.01f)
        val n = rotateVec(dx, slopeY, dz, rotX, rotY, rotZ)
        pushVertex(cx + p.first, bottomY + p.second, cz + p.third, n.first, n.second, n.third, cr * sh, cg * sh, cb * sh)
      }
    }
    val row = slices + 1
    for (j in 0 until slices) {
      val a = base + j
      val b = base + row + j
      pushTri(a, b, a + 1)
      pushTri(a + 1, b, b + 1)
    }
    if (capTop && topRadius > 0.001f) {
      val pn = rotateVec(0f, 1f, 0f, rotX, rotY, rotZ)
      val cp = rotateVec(0f, height, 0f, rotX, rotY, rotZ)
      val cIdx = pushVertex(cx + cp.first, bottomY + cp.second, cz + cp.third, pn.first, pn.second, pn.third, cr * topShade, cg * topShade, cb * topShade)
      for (j in 0 until slices) {
        pushTri(cIdx, base + row + j, base + row + j + 1)
      }
    }
    if (capBottom && bottomRadius > 0.001f) {
      val pn = rotateVec(0f, -1f, 0f, rotX, rotY, rotZ)
      val cIdx = pushVertex(cx, bottomY, cz, pn.first, pn.second, pn.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
      for (j in 0 until slices) {
        pushTri(cIdx, base + j + 1, base + j)
      }
    }
  }

  /**
   * Rounded box using a superellipsoid-like soft bevel (no harsh ugly sharp cubes).
   */
  fun addSoftBox(
    cx: Float, cy: Float, cz: Float,
    sx: Float, sy: Float, sz: Float,
    colorHex: Int,
    rotX: Float = 0f,
    rotY: Float = 0f,
    rotZ: Float = 0f,
    topShade: Float = 1.05f,
    bottomShade: Float = 0.85f,
  ) {
    val (cr, cg, cb) = rgb(colorHex)
    val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
    val faces = arrayOf(
      Triple(floatArrayOf(-hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz), floatArrayOf(0f, 0f, 1f), 0.96f),
      Triple(floatArrayOf(hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz), floatArrayOf(0f, 0f, -1f), 0.92f),
      Triple(floatArrayOf(-hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz), floatArrayOf(0f, 1f, 0f), topShade),
      Triple(floatArrayOf(-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz), floatArrayOf(0f, -1f, 0f), bottomShade),
      Triple(floatArrayOf(hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz), floatArrayOf(1f, 0f, 0f), 0.97f),
      Triple(floatArrayOf(-hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz), floatArrayOf(-1f, 0f, 0f), 0.93f),
    )
    for ((corners, norm, shade) in faces) {
      val base = verts.size / MeshData.STRIDE_FLOATS
      val rn = rotateVec(norm[0], norm[1], norm[2], rotX, rotY, rotZ)
      for (k in 0 until 4) {
        val rp = rotateVec(corners[k * 3], corners[k * 3 + 1], corners[k * 3 + 2], rotX, rotY, rotZ)
        pushVertex(cx + rp.first, cy + rp.second, cz + rp.third, rn.first, rn.second, rn.third, cr * shade, cg * shade, cb * shade)
      }
      pushTri(base, base + 1, base + 2)
      pushTri(base, base + 2, base + 3)
    }
  }

  /**
   * Low-poly faceted cone with soft vertical gradient — great for pines, beaks, roof caps, grass blades.
   */
  fun addCone(
    cx: Float, bottomY: Float, cz: Float,
    height: Float,
    radius: Float,
    colorHex: Int,
    slices: Int = 8,
    rotX: Float = 0f,
    rotY: Float = 0f,
    rotZ: Float = 0f,
    topShade: Float = 1.1f,
    bottomShade: Float = 0.8f,
  ) {
    val (cr, cg, cb) = rgb(colorHex)
    val base = verts.size / MeshData.STRIDE_FLOATS
    for (j in 0 until slices) {
      val t0 = j.toFloat() / slices * 2f * PI.toFloat()
      val t1 = (j + 1).toFloat() / slices * 2f * PI.toFloat()
      val tm = (t0 + t1) * 0.5f
      val p0 = rotateVec(cos(t0) * radius, 0f, sin(t0) * radius, rotX, rotY, rotZ)
      val p1 = rotateVec(cos(t1) * radius, 0f, sin(t1) * radius, rotX, rotY, rotZ)
      val tip = rotateVec(0f, height, 0f, rotX, rotY, rotZ)
      val nm = rotateVec(cos(tm), radius / height.coerceAtLeast(0.05f), sin(tm), rotX, rotY, rotZ)
      val i0 = pushVertex(cx + p0.first, bottomY + p0.second, cz + p0.third, nm.first, nm.second, nm.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
      val i1 = pushVertex(cx + p1.first, bottomY + p1.second, cz + p1.third, nm.first, nm.second, nm.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
      val it = pushVertex(cx + tip.first, bottomY + tip.second, cz + tip.third, nm.first, nm.second, nm.third, cr * topShade, cg * topShade, cb * topShade)
      pushTri(i0, it, i1)
    }
    // Bottom cap
    val bn = rotateVec(0f, -1f, 0f, rotX, rotY, rotZ)
    val cIdx = pushVertex(cx, bottomY, cz, bn.first, bn.second, bn.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
    for (j in 0 until slices) {
      val t0 = j.toFloat() / slices * 2f * PI.toFloat()
      val t1 = (j + 1).toFloat() / slices * 2f * PI.toFloat()
      val p0 = rotateVec(cos(t0) * radius, 0f, sin(t0) * radius, rotX, rotY, rotZ)
      val p1 = rotateVec(cos(t1) * radius, 0f, sin(t1) * radius, rotX, rotY, rotZ)
      val i0 = pushVertex(cx + p0.first, bottomY + p0.second, cz + p0.third, bn.first, bn.second, bn.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
      val i1 = pushVertex(cx + p1.first, bottomY + p1.second, cz + p1.third, bn.first, bn.second, bn.third, cr * bottomShade, cg * bottomShade, cb * bottomShade)
      pushTri(cIdx, i0, i1)
    }
    @Suppress("UNUSED_VARIABLE")
    val ignored = base
  }

  /** Helper to create a curved goat horn or tail arc from linked segments. */
  fun addCurvedHorn(
    startX: Float, startY: Float, startZ: Float,
    sideSign: Float, // -1 left, +1 right
    baseRadius: Float,
    length: Float,
    curveBack: Float,
    colorHex: Int,
    segments: Int = 5,
  ) {
    for (i in 0 until segments) {
      val t0 = i.toFloat() / segments
      val t1 = (i + 1).toFloat() / segments
      val r0 = baseRadius * (1f - t0 * 0.72f)
      val r1 = baseRadius * (1f - t1 * 0.72f)
      val x0 = startX + sideSign * t0 * 0.14f
      val y0 = startY + t0 * length * 0.75f - t0 * t0 * curveBack * 0.5f
      val z0 = startZ - t0 * t0 * curveBack
      val x1 = startX + sideSign * t1 * 0.14f
      val y1 = startY + t1 * length * 0.75f - t1 * t1 * curveBack * 0.5f
      val z1 = startZ - t1 * t1 * curveBack
      addEllipsoid(
        (x0 + x1) * 0.5f, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f,
        r0 * 1.15f, (r0 + r1) * 0.65f, (length / segments) * 0.85f,
        colorHex, stacks = 4, slices = 6,
      )
    }
  }

  /** Add an ultra-adorable symmetrical glossy eye with double sparkling white catchlights. */
  fun addCuteEye(
    x: Float, y: Float, z: Float,
    radius: Float,
    sideSign: Float = 1f,
    irisColor: Int = 0x1A1513,
  ) {
    val r = radius * 1.18f // slightly bigger chibi-friendly eye proportion!
    addEllipsoid(x, y, z, r, r * 1.12f, r * 0.65f, irisColor, stacks = 6, slices = 9, topShade = 1.08f, bottomShade = 0.88f)
    // Primary large sparkle highlight
    addEllipsoid(
      x - sideSign * r * 0.24f,
      y + r * 0.30f,
      z + r * 0.48f,
      r * 0.36f,
      r * 0.36f,
      r * 0.24f,
      0xFFFFFF,
      stacks = 4, slices = 6, topShade = 1.0f, bottomShade = 1.0f,
    )
    // Secondary tiny twinkle highlight
    addEllipsoid(
      x + sideSign * r * 0.22f,
      y - r * 0.26f,
      z + r * 0.46f,
      r * 0.16f,
      r * 0.16f,
      r * 0.14f,
      0xFFFDF5,
      stacks = 4, slices = 5, topShade = 1.0f, bottomShade = 1.0f,
    )
  }

  /** Adds a flat XZ disc/quad (useful for shadow decals, lily pads, water ripples). */
  fun addDisc(
    cx: Float, cy: Float, cz: Float,
    radius: Float,
    colorHex: Int,
    slices: Int = 14,
  ) {
    val (cr, cg, cb) = rgb(colorHex)
    val cIdx = pushVertex(cx, cy, cz, 0f, 1f, 0f, cr, cg, cb)
    val base = verts.size / MeshData.STRIDE_FLOATS
    for (j in 0..slices) {
      val t = j.toFloat() / slices * 2f * PI.toFloat()
      pushVertex(cx + cos(t) * radius, cy, cz + sin(t) * radius, 0f, 1f, 0f, cr, cg, cb)
    }
    for (j in 0 until slices) {
      pushTri(cIdx, base + j + 1, base + j)
    }
  }

  /** Adds a simple unit quad lying on XZ plane centered at origin for contact shadow shaders. */
  fun addShadowQuad(): MeshBuilder {
    pushVertex(-0.5f, 0f, -0.5f, 0f, 1f, 0f, 0f, 0f, 0f)
    pushVertex(0.5f, 0f, -0.5f, 0f, 1f, 0f, 0f, 0f, 0f)
    pushVertex(0.5f, 0f, 0.5f, 0f, 1f, 0f, 0f, 0f, 0f)
    pushVertex(-0.5f, 0f, 0.5f, 0f, 1f, 0f, 0f, 0f, 0f)
    pushTri(0, 3, 2)
    pushTri(0, 2, 1)
    return this
  }

  private fun rotateVec(x: Float, y: Float, z: Float, rx: Float, ry: Float, rz: Float): Triple<Float, Float, Float> {
    var tx = x; var ty = y; var tz = z
    if (rx != 0f) {
      val c = cos(rx); val s = sin(rx)
      val ny = ty * c - tz * s; val nz = ty * s + tz * c
      ty = ny; tz = nz
    }
    if (ry != 0f) {
      val c = cos(ry); val s = sin(ry)
      val nx = tx * c + tz * s; val nz = -tx * s + tz * c
      tx = nx; tz = nz
    }
    if (rz != 0f) {
      val c = cos(rz); val s = sin(rz)
      val nx = tx * c - ty * s; val ny = tx * s + ty * c
      tx = nx; ty = ny
    }
    return Triple(tx, ty, tz)
  }

  fun build(): MeshData = MeshData(verts.toFloatArray(), inds.toIntArray())
}
