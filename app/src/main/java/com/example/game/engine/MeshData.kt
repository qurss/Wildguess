package com.example.game.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * Interleaved vertex layout: pos(3) + normal(3) + color(3) = 9 floats (36 bytes).
 * Supports crisp rounded low-poly aesthetics with zero texture bloat & fast VBO uploads.
 */
class MeshData(
  val vertices: FloatArray,
  val indices: IntArray,
) {
  val vertexCount: Int get() = vertices.size / STRIDE_FLOATS
  val indexCount: Int get() = indices.size

  companion object {
    const val STRIDE_FLOATS = 9
    const val STRIDE_BYTES = STRIDE_FLOATS * 4
  }
}

class GpuMesh(meshData: MeshData) {
  val vao: Int
  private val vbo: Int
  private val ebo: Int
  val indexCount: Int = meshData.indexCount

  init {
    val vaoArr = IntArray(1)
    val bufArr = IntArray(2)
    GLES30.glGenVertexArrays(1, vaoArr, 0)
    GLES30.glGenBuffers(2, bufArr, 0)
    vao = vaoArr[0]
    vbo = bufArr[0]
    ebo = bufArr[1]

    GLES30.glBindVertexArray(vao)

    val vBuf: FloatBuffer = ByteBuffer.allocateDirect(meshData.vertices.size * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer()
      .put(meshData.vertices)
    vBuf.position(0)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, meshData.vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)

    val iBuf: IntBuffer = ByteBuffer.allocateDirect(meshData.indices.size * 4)
      .order(ByteOrder.nativeOrder())
      .asIntBuffer()
      .put(meshData.indices)
    iBuf.position(0)
    GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
    GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, meshData.indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

    // layout(location=0) position
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 0)
    // layout(location=1) normal
    GLES30.glEnableVertexAttribArray(1)
    GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 12)
    // layout(location=2) color
    GLES30.glEnableVertexAttribArray(2)
    GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 24)

    GLES30.glBindVertexArray(0)
  }

  fun draw() {
    GLES30.glBindVertexArray(vao)
    GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
  }

  fun release() {
    GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    GLES30.glDeleteBuffers(2, intArrayOf(vbo, ebo), 0)
  }
}

object Shaders {
  const val LIT_VERTEX = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;

uniform mat4 uMvp;
uniform mat4 uModel;
uniform float uTime;
uniform float uSwayAmp;

out vec3 vWorldPos;
out vec3 vNormal;
out vec3 vColor;

void main() {
  vec3 pos = aPos;
  if (uSwayAmp > 0.0) {
    float sway = sin(uTime * 1.9 + aPos.x * 1.3 + aPos.z * 1.1) * uSwayAmp;
    pos.x += sway * max(0.0, aPos.y);
    pos.z += sway * 0.6 * max(0.0, aPos.y);
  }
  vec4 world = uModel * vec4(pos, 1.0);
  vWorldPos = world.xyz;
  vNormal = normalize(mat3(uModel) * aNormal);
  vColor = aColor;
  gl_Position = uMvp * vec4(pos, 1.0);
}
"""

  const val LIT_FRAGMENT = """#version 300 es
precision mediump float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec3 vColor;

uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyColor;
uniform vec3 uGroundBounce;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uCamPos;
uniform vec3 uTint;
uniform float uAlpha;
uniform float uRimStrength;

out vec4 fragColor;

void main() {
  vec3 n = normalize(vNormal);
  vec3 sun = normalize(uSunDir);
  vec3 viewDir = normalize(uCamPos - vWorldPos);

  // Soft wrap diffuse for charming toy/storybook rounded low-poly feel
  float ndl = dot(n, sun);
  float wrap = clamp((ndl + 0.42) / 1.42, 0.0, 1.0);
  float hemi = n.y * 0.5 + 0.5;

  // Warm-cool split shading: sunlit faces glow golden, shadow faces tilt softly cool sage/blue
  vec3 shadowTint = mix(uGroundBounce * 0.92, uSkyColor * 0.88, hemi);
  vec3 ambient = shadowTint * 0.56;
  vec3 direct = uSunColor * (wrap * wrap * 0.45 + wrap * 0.35);

  // Gentle crisp specular highlight (eyes, beaks, metal scope, water rims)
  vec3 halfVec = normalize(sun + viewDir);
  float spec = pow(max(dot(n, halfVec), 0.0), 22.0) * 0.16;

  // Soft warm Fresnel rim bounce to pop silhouettes cleanly off lush backgrounds
  float rim = pow(1.0 - max(dot(n, viewDir), 0.0), 2.8) * uRimStrength;

  // Subtle vibrant meadow micro-contrast on large world surfaces
  float micro = 0.96 + 0.04 * sin(vWorldPos.x * 0.85) * cos(vWorldPos.z * 0.78);

  vec3 base = vColor * uTint * micro;
  vec3 col = base * (ambient + direct) + uSunColor * spec + mix(uSkyColor, uSunColor, 0.35) * rim;

  // Subtle warm vibrance lift
  float lum = dot(col, vec3(0.299, 0.587, 0.114));
  col = mix(vec3(lum), col, 1.12);

  float dist = length(vWorldPos - uCamPos);
  float fog = clamp((dist - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, 1.0);
  col = mix(col, uFogColor, fog * fog);

  fragColor = vec4(col, uAlpha);
}
"""

  const val WATER_VERTEX = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;

uniform mat4 uMvp;
uniform mat4 uModel;
uniform float uTime;

out vec3 vWorldPos;
out vec3 vNormal;
out vec3 vColor;
out float vWave;

void main() {
  vec3 pos = aPos;
  float w1 = sin(pos.x * 0.85 + uTime * 1.9) * cos(pos.z * 0.72 - uTime * 1.4);
  float w2 = sin((pos.x + pos.z) * 1.35 + uTime * 2.5) * 0.45;
  float wave = (w1 + w2) * 0.045;
  pos.y += wave;

  vec4 world = uModel * vec4(pos, 1.0);
  vWorldPos = world.xyz;
  vNormal = normalize(vec3(-cos(pos.x * 0.85 + uTime * 1.9) * 0.09, 1.0, sin(pos.z * 0.72 - uTime * 1.4) * 0.09));
  vColor = aColor;
  vWave = wave;
  gl_Position = uMvp * vec4(pos, 1.0);
}
"""

  const val WATER_FRAGMENT = """#version 300 es
precision mediump float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec3 vColor;
in float vWave;

uniform vec3 uSunDir;
uniform vec3 uSkyColor;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uCamPos;
uniform float uTime;

out vec4 fragColor;

void main() {
  vec3 n = normalize(vNormal);
  vec3 v = normalize(uCamPos - vWorldPos);
  vec3 h = normalize(normalize(uSunDir) + v);
  float fresnel = pow(1.0 - max(dot(n, v), 0.0), 3.2);
  float glint = pow(max(dot(n, h), 0.0), 42.0) * 0.65;
  float shimmer = smoothstep(0.025, 0.055, vWave) * 0.16;

  vec3 baseCol = mix(vColor, uSkyColor * 1.05, fresnel * 0.48) + vec3(shimmer + glint);
  float dist = length(vWorldPos - uCamPos);
  float fog = clamp((dist - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, 1.0);
  baseCol = mix(baseCol, uFogColor, fog * fog);

  fragColor = vec4(baseCol, 0.80);
}
"""

  const val SKY_VERTEX = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uMvp;
out vec3 vDir;
void main() {
  vDir = normalize(aPos);
  gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

  const val SKY_FRAGMENT = """#version 300 es
precision mediump float;
in vec3 vDir;
uniform vec3 uZenith;
uniform vec3 uHorizon;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
out vec4 fragColor;
void main() {
  float t = clamp(pow(max(vDir.y, 0.0), 0.65), 0.0, 1.0);
  vec3 col = mix(uHorizon, uZenith, t);
  float sunAmt = max(dot(normalize(vDir), normalize(uSunDir)), 0.0);
  col += uSunColor * pow(sunAmt, 24.0) * 0.25;
  col += vec3(1.0, 0.98, 0.9) * smoothstep(0.996, 0.999, sunAmt) * 0.7;
  fragColor = vec4(col, 1.0);
}
"""

  const val SHADOW_VERTEX = """#version 300 es
layout(location = 0) in vec3 aPos;
uniform mat4 uMvp;
out vec2 vUv;
void main() {
  vUv = aPos.xz * 2.0;
  gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

  const val SHADOW_FRAGMENT = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform float uOpacity;
out vec4 fragColor;
void main() {
  float d = length(vUv);
  float a = smoothstep(1.0, 0.15, d) * uOpacity;
  if (a < 0.01) discard;
  fragColor = vec4(0.11, 0.16, 0.10, a);
}
"""

  fun compileProgram(vsSrc: String, fsSrc: String): Int {
    val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
    val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
    val prog = GLES30.glCreateProgram()
    GLES30.glAttachShader(prog, vs)
    GLES30.glAttachShader(prog, fs)
    GLES30.glLinkProgram(prog)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    return prog
  }

  private fun compileShader(type: Int, src: String): Int {
    val shader = GLES30.glCreateShader(type)
    GLES30.glShaderSource(shader, src)
    GLES30.glCompileShader(shader)
    return shader
  }
}
