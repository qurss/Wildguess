package com.example.game.core

object GameConfig {
  const val ROUND_DURATION_SECONDS = 180f
  const val MAP_HALF_SIZE = 32f
  const val PLAYABLE_RADIUS = 27.5f
  const val FIXED_DT_MAX = 0.05f

  // AI Hunter physics & perception constants (strictly equal for all animals)
  const val HUNTER_PATROL_SPEED = 2.55f
  const val HUNTER_APPROACH_SPEED = 3.25f
  const val HUNTER_STALK_SPEED = 2.15f
  const val HUNTER_VIEW_DISTANCE = 29f
  const val HUNTER_CLOSE_SENSE_DISTANCE = 6.5f
  const val HUNTER_PATROL_HALF_FOV_RAD = 1.05f
  const val HUNTER_FOCUS_HALF_FOV_RAD = 0.65f
  const val HUNTER_AIM_DURATION = 2.35f
  const val HUNTER_COOLDOWN_DURATION = 3.8f
  const val HUNTER_SUSPICION_THRESHOLD = 1.0f
  const val HUNTER_MIN_SHOT_COOLDOWN = 9f

  // Grazing risk-reward scoring loop
  const val GRAZE_POINT_INTERVAL_SECONDS = 10f
  const val WIN_BONUS_ANIMAL = 5
  const val HUNTER_GRAZE_SUSPICION_BASE = 0.34f
  const val HUNTER_GRAZE_SUSPICION_MAX = 0.56f

  // Player Hunter Mode constants
  const val HUNTER_MODE_WALK_SPEED = 3.6f
  const val HUNTER_MODE_RUN_SPEED = 6.2f
  const val HUNTER_MODE_AMMO = 3
  const val HUNTER_MODE_FIRE_COOLDOWN = 0.75f

  const val PROJECTILE_SPEED = 46f
  const val PROJECTILE_MAX_DIST = 42f
}
