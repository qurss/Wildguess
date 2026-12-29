package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.game.core.AnimalSpecies
import com.example.game.world.BiomeAudioProfile
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class SfxType {
  SHOT,
  POOF_HIT,
  MISS_THUD,
  VICTORY,
  DEFEAT,
  ACTION_SOFT,
  ANIMAL_CALL,
  STEP_GRASS,
  STEP_WATER,
  SCOPE_TOGGLE,
  SCORE_TICK,
  ALERT_PING,
}

private class ActiveTone(
  val startFreq: Float,
  val endFreq: Float,
  val durationSec: Float,
  val volume: Float,
  val waveform: Int, // 0 warm plucked harp, 1 soft triangle, 2 filtered noise, 3 vibrato voice, 4 bell chime
  var elapsed: Float = 0f,
  var phase: Float = 0f,
  val sendReverb: Float = 0.35f,
)

/**
 * Warm, lush zero-asset AudioTrack synthesizer with:
 * - Soft acoustic chord progressions + gentle harmonic pad per biome
 * - Short feedback echo/reverb line for sunlit open-air depth
 * - Richer multi-harmonic animal calls, bird songs, grass footsteps, splashes & crisp SFX
 */
class AudioEngine {
  private val sampleRate = 22050
  @Volatile private var running = false
  @Volatile private var paused = false
  @Volatile var isMuted: Boolean = false
  @Volatile private var currentProfile: BiomeAudioProfile = BiomeAudioProfile.MEADOW
  @Volatile private var currentSpecies: AnimalSpecies = AnimalSpecies.SHEEP
  private var workerThread: Thread? = null
  private val pendingSfx = ConcurrentLinkedQueue<ActiveTone>()

  // Cozy warm chord progressions (root + 3rd + 5th + 7th/9th) per habitat
  private val progressions = mapOf(
    BiomeAudioProfile.MEADOW to arrayOf(
      floatArrayOf(261.63f, 329.63f, 392.00f, 493.88f), // Cmaj7
      floatArrayOf(220.00f, 261.63f, 329.63f, 392.00f), // Am7
      floatArrayOf(174.61f, 220.00f, 261.63f, 329.63f), // Fmaj7
      floatArrayOf(196.00f, 246.94f, 293.66f, 392.00f), // G
    ),
    BiomeAudioProfile.HIGHLANDS to arrayOf(
      floatArrayOf(220.00f, 261.63f, 329.63f, 440.00f), // Am
      floatArrayOf(174.61f, 220.00f, 261.63f, 349.23f), // F
      floatArrayOf(196.00f, 246.94f, 293.66f, 392.00f), // G
      floatArrayOf(164.81f, 196.00f, 246.94f, 329.63f), // Em
    ),
    BiomeAudioProfile.PASTURE to arrayOf(
      floatArrayOf(293.66f, 369.99f, 440.00f, 554.37f), // Dmaj7
      floatArrayOf(246.94f, 293.66f, 369.99f, 440.00f), // Bm7
      floatArrayOf(196.00f, 246.94f, 293.66f, 369.99f), // Gmaj7
      floatArrayOf(220.00f, 277.18f, 329.63f, 440.00f), // A
    ),
    BiomeAudioProfile.FARM to arrayOf(
      floatArrayOf(329.63f, 415.30f, 493.88f, 659.25f), // E
      floatArrayOf(277.18f, 329.63f, 415.30f, 493.88f), // C#m7
      floatArrayOf(220.00f, 277.18f, 329.63f, 415.30f), // Amaj7
      floatArrayOf(246.94f, 311.13f, 369.99f, 493.88f), // B
    ),
    BiomeAudioProfile.POND to arrayOf(
      floatArrayOf(246.94f, 293.66f, 369.99f, 440.00f), // Bm7
      floatArrayOf(196.00f, 246.94f, 293.66f, 369.99f), // Gmaj7
      floatArrayOf(293.66f, 369.99f, 440.00f, 587.33f), // D
      floatArrayOf(185.00f, 220.00f, 277.18f, 369.99f), // F#m7
    ),
    BiomeAudioProfile.GLADE to arrayOf(
      floatArrayOf(196.00f, 246.94f, 293.66f, 369.99f), // Gmaj7
      floatArrayOf(164.81f, 196.00f, 246.94f, 293.66f), // Em7
      floatArrayOf(261.63f, 329.63f, 392.00f, 493.88f), // Cmaj7
      floatArrayOf(220.00f, 261.63f, 329.63f, 392.00f), // Am7
    ),
  )

  fun start() {
    if (running) return
    running = true
    workerThread = thread(name = "WildguiseAudio", isDaemon = true) { runLoop() }
  }

  fun setBiome(species: AnimalSpecies, profile: BiomeAudioProfile) {
    currentSpecies = species
    currentProfile = profile
  }

  fun setPaused(isPaused: Boolean) {
    paused = isPaused
  }

  fun toggleMute(): Boolean {
    isMuted = !isMuted
    return isMuted
  }

  fun playSfx(type: SfxType) {
    if (isMuted) return
    when (type) {
      SfxType.SHOT -> {
        pendingSfx.add(ActiveTone(195f, 38f, 0.24f, 0.36f, waveform = 2, sendReverb = 0.45f))
        pendingSfx.add(ActiveTone(480f, 92f, 0.14f, 0.24f, waveform = 1, sendReverb = 0.30f))
        pendingSfx.add(ActiveTone(920f, 320f, 0.06f, 0.12f, waveform = 0, sendReverb = 0.20f))
      }
      SfxType.POOF_HIT -> {
        pendingSfx.add(ActiveTone(380f, 140f, 0.28f, 0.22f, waveform = 2, sendReverb = 0.30f))
        pendingSfx.add(ActiveTone(523.25f, 783.99f, 0.22f, 0.16f, waveform = 4, sendReverb = 0.55f))
        pendingSfx.add(ActiveTone(659.25f, 987.77f, 0.24f, 0.14f, waveform = 4, elapsed = -0.06f, sendReverb = 0.55f))
      }
      SfxType.MISS_THUD -> {
        pendingSfx.add(ActiveTone(165f, 82f, 0.20f, 0.20f, waveform = 1, sendReverb = 0.20f))
      }
      SfxType.ACTION_SOFT -> {
        pendingSfx.add(ActiveTone(360f, 520f, 0.11f, 0.10f, waveform = 0, sendReverb = 0.30f))
      }
      SfxType.SCOPE_TOGGLE -> {
        pendingSfx.add(ActiveTone(620f, 880f, 0.07f, 0.08f, waveform = 0, sendReverb = 0.15f))
      }
      SfxType.STEP_GRASS -> {
        pendingSfx.add(ActiveTone(120f, 85f, 0.065f, 0.048f, waveform = 2, sendReverb = 0.05f))
      }
      SfxType.STEP_WATER -> {
        pendingSfx.add(ActiveTone(560f, 240f, 0.11f, 0.065f, waveform = 2, sendReverb = 0.25f))
        pendingSfx.add(ActiveTone(420f, 680f, 0.08f, 0.04f, waveform = 0, sendReverb = 0.25f))
      }
      SfxType.ANIMAL_CALL -> enqueueAnimalCall(currentSpecies)
      SfxType.VICTORY -> {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f)
        notes.forEachIndexed { idx, f ->
          pendingSfx.add(ActiveTone(f, f, 0.65f, 0.17f, waveform = 4, elapsed = -idx * 0.11f, sendReverb = 0.65f))
        }
      }
      SfxType.SCORE_TICK -> {
        pendingSfx.add(ActiveTone(783.99f, 783.99f, 0.24f, 0.14f, waveform = 4, sendReverb = 0.55f))
        pendingSfx.add(ActiveTone(1046.50f, 1046.50f, 0.34f, 0.16f, waveform = 4, elapsed = -0.07f, sendReverb = 0.62f))
      }
      SfxType.ALERT_PING -> {
        pendingSfx.add(ActiveTone(150f, 118f, 0.14f, 0.11f, waveform = 1, sendReverb = 0.20f))
        pendingSfx.add(ActiveTone(142f, 110f, 0.14f, 0.09f, waveform = 1, elapsed = -0.18f, sendReverb = 0.20f))
      }
      SfxType.DEFEAT -> {
        val notes = floatArrayOf(349.23f, 329.63f, 261.63f, 196.00f)
        notes.forEachIndexed { idx, f ->
          pendingSfx.add(ActiveTone(f, f * 0.985f, 0.60f, 0.16f, waveform = 0, elapsed = -idx * 0.18f, sendReverb = 0.55f))
        }
      }
    }
  }

  private fun enqueueAnimalCall(species: AnimalSpecies) {
    when (species) {
      AnimalSpecies.SHEEP -> {
        pendingSfx.add(ActiveTone(330f, 275f, 0.44f, 0.075f, waveform = 3, sendReverb = 0.48f))
      }
      AnimalSpecies.GOAT -> {
        pendingSfx.add(ActiveTone(470f, 395f, 0.38f, 0.068f, waveform = 3, sendReverb = 0.55f))
      }
      AnimalSpecies.COW -> {
        pendingSfx.add(ActiveTone(138f, 114f, 0.88f, 0.092f, waveform = 1, sendReverb = 0.50f))
        pendingSfx.add(ActiveTone(276f, 228f, 0.82f, 0.036f, waveform = 0, sendReverb = 0.50f))
      }
      AnimalSpecies.CHICKEN -> {
        pendingSfx.add(ActiveTone(760f, 980f, 0.08f, 0.060f, waveform = 1, sendReverb = 0.25f))
        pendingSfx.add(ActiveTone(690f, 850f, 0.09f, 0.055f, waveform = 1, elapsed = -0.10f, sendReverb = 0.25f))
        pendingSfx.add(ActiveTone(620f, 760f, 0.07f, 0.045f, waveform = 1, elapsed = -0.21f, sendReverb = 0.25f))
      }
      AnimalSpecies.DUCK -> {
        pendingSfx.add(ActiveTone(560f, 360f, 0.13f, 0.078f, waveform = 3, sendReverb = 0.38f))
        pendingSfx.add(ActiveTone(520f, 330f, 0.12f, 0.068f, waveform = 3, elapsed = -0.18f, sendReverb = 0.38f))
      }
      AnimalSpecies.DEER -> {
        pendingSfx.add(ActiveTone(860f, 640f, 0.36f, 0.058f, waveform = 4, sendReverb = 0.65f))
      }
    }
  }

  fun release() {
    running = false
    workerThread?.interrupt()
    workerThread = null
  }

  private fun runLoop() {
    val chunkSamples = 1024
    val minBuf = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(chunkSamples * 4)

    val track = try {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        )
        .setBufferSizeInBytes(minBuf)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    } catch (_: Throwable) {
      return
    }

    val pcm = ShortArray(chunkSamples)
    val delayLen = (sampleRate * 0.27f).toInt() // Warm open-meadow 270ms echo tap
    val delayBuf = FloatArray(delayLen)
    var delayIdx = 0

    val activeTones = ArrayList<ActiveTone>(24)
    val rng = Random(42)
    var lpNoise = 0f
    var lpWater = 0f
    var lpEcho = 0f
    var padPhase = 0f
    var padFreq = 130.81f
    var time = 0f
    var chordIdx = 0
    var arpStep = 0
    var nextChordAt = 0.0f
    var nextPluckAt = 0.2f
    var nextBirdAt = 2.6f
    var nextAnimalAt = 5.5f
    var masterGain = 0f
    val dt = 1f / sampleRate

    try {
      track.play()
      while (running) {
        while (true) {
          val t = pendingSfx.poll() ?: break
          if (activeTones.size < 26) activeTones.add(t)
        }

        val targetGain = if (isMuted || paused) 0f else 1f
        val profile = currentProfile
        val prog = progressions[profile] ?: progressions.getValue(BiomeAudioProfile.MEADOW)

        for (i in 0 until chunkSamples) {
          time += dt
          masterGain += (targetGain - masterGain) * 0.0045f

          // Advance warm acoustic chord progression every ~4.4s
          if (time >= nextChordAt) {
            chordIdx = (chordIdx + 1) % prog.size
            arpStep = 0
            nextChordAt = time + 4.4f
          }
          val chord = prog[chordIdx]
          val targetPad = chord[0] * 0.5f
          padFreq += (targetPad - padFreq) * 0.0004f
          padPhase += padFreq * dt * 2f * PI.toFloat()
          val warmPad = (sin(padPhase) * 0.65f + sin(padPhase * 2f) * 0.25f) * 0.028f

          // Gentle fingerpicked harp/kalimba arpeggio melody
          if (time >= nextPluckAt) {
            val note = chord[arpStep % chord.size] * (if (arpStep % 5 == 4) 2f else 1f)
            if (activeTones.size < 22) {
              activeTones.add(ActiveTone(note, note, 1.55f, 0.052f, waveform = 0, sendReverb = 0.52f))
            }
            arpStep++
            val beatBase = if (profile == BiomeAudioProfile.FARM) 0.52f else 0.72f
            nextPluckAt = time + beatBase + rng.nextFloat() * 0.28f
          }

          // Cheerful soft meadow birds
          if (time >= nextBirdAt && profile != BiomeAudioProfile.HIGHLANDS) {
            val bf = 1750f + rng.nextFloat() * 920f
            if (activeTones.size < 24) {
              activeTones.add(ActiveTone(bf, bf * 1.28f, 0.10f, 0.020f, waveform = 0, sendReverb = 0.60f))
              activeTones.add(ActiveTone(bf * 1.22f, bf * 0.90f, 0.11f, 0.017f, waveform = 0, elapsed = -0.13f, sendReverb = 0.60f))
            }
            nextBirdAt = time + 3.2f + rng.nextFloat() * 4.5f
          }

          // Natural distant species call
          if (time >= nextAnimalAt) {
            enqueueAnimalCall(currentSpecies)
            nextAnimalAt = time + 7.2f + rng.nextFloat() * 6.8f
          }

          // Warm breeze noise
          val white = rng.nextFloat() * 2f - 1f
          val windCutoff = when (profile) {
            BiomeAudioProfile.HIGHLANDS -> 0.042f
            BiomeAudioProfile.GLADE -> 0.028f
            else -> 0.022f
          }
          lpNoise += (white - lpNoise) * windCutoff
          val windVol = when (profile) {
            BiomeAudioProfile.HIGHLANDS -> 0.070f
            BiomeAudioProfile.POND -> 0.030f
            else -> 0.040f
          }
          val windMod = 0.62f + 0.38f * sin(time * 0.42f)
          var dry = lpNoise * windVol * windMod + warmPad
          var reverbSend = 0f

          if (profile == BiomeAudioProfile.POND) {
            lpWater += (white - lpWater) * 0.08f
            dry += lpWater * 0.048f * (0.5f + 0.5f * sin(time * 1.15f))
          }

          var k = activeTones.size - 1
          while (k >= 0) {
            val tone = activeTones[k]
            tone.elapsed += dt
            if (tone.elapsed >= 0f) {
              val progress = (tone.elapsed / tone.durationSec).coerceIn(0f, 1f)
              val freq = tone.startFreq + (tone.endFreq - tone.startFreq) * progress
              tone.phase += freq * dt * 2f * PI.toFloat()
              val env = when (tone.waveform) {
                2 -> exp(-progress * 9.0f)
                4 -> (progress * 32f).coerceAtMost(1f) * exp(-progress * 3.0f)
                else -> (progress * 26f).coerceAtMost(1f) * exp(-progress * 3.8f)
              }
              val osc = when (tone.waveform) {
                0 -> sin(tone.phase) * 0.72f + sin(tone.phase * 2f) * 0.22f + sin(tone.phase * 3f) * 0.06f
                1 -> (2f / PI.toFloat()) * asin(sin(tone.phase))
                2 -> rng.nextFloat() * 2f - 1f
                4 -> sin(tone.phase) * 0.68f + sin(tone.phase * 2.0f) * 0.24f + sin(tone.phase * 3.98f) * 0.08f
                else -> sin(tone.phase) * (0.62f + 0.38f * sin(tone.elapsed * 48f))
              }
              val s = osc * tone.volume * env
              dry += s
              reverbSend += s * tone.sendReverb
              if (tone.elapsed >= tone.durationSec) {
                activeTones.removeAt(k)
              }
            }
            k--
          }

          // Soft warm low-pass echo line
          val delayed = delayBuf[delayIdx]
          lpEcho += (delayed - lpEcho) * 0.28f
          delayBuf[delayIdx] = (reverbSend + lpEcho * 0.34f).coerceIn(-0.8f, 0.8f)
          delayIdx = (delayIdx + 1) % delayLen

          val mix = ((dry + lpEcho * 0.36f) * masterGain).coerceIn(-0.92f, 0.92f)
          pcm[i] = (mix * 32767f).toInt().toShort()
        }
        track.write(pcm, 0, chunkSamples)
      }
    } catch (_: Throwable) {
      // Safe silent shutdown
    } finally {
      try {
        track.stop()
        track.release()
      } catch (_: Throwable) {
      }
    }
  }
}
