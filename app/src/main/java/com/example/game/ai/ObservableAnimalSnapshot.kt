package com.example.game.ai

import com.example.game.core.AnimalAction
import com.example.game.core.AnimalEntity

/**
 * STRICT ZERO-KNOWLEDGE BOUNDARY:
 * This read-only snapshot is the ONLY representation of any animal that HunterAI ever sees.
 * It intentionally omits player identity, control source, input vectors, or unique IDs.
 * Every animal (human or AI) is indistinguishable except by observable behavior in the world.
 */
data class ObservableAnimalSnapshot(
  val entityKey: Int,
  val x: Float,
  val y: Float,
  val z: Float,
  val yaw: Float,
  val speed: Float,
  val action: AnimalAction,
  val actionDuration: Float,
  val isInWater: Boolean,
  val animPhase: Float,
)

fun AnimalEntity.toObservableSnapshot(): ObservableAnimalSnapshot {
  val speed = kotlin.math.hypot(vx, vz)
  return ObservableAnimalSnapshot(
    entityKey = entityKey,
    x = x,
    y = y,
    z = z,
    yaw = yaw,
    speed = speed,
    action = action,
    actionDuration = actionTime,
    isInWater = isInWater,
    animPhase = animPhase,
  )
}
