package com.example.game.core

import kotlin.random.Random

/**
 * Shuffled-bag species selector that guarantees the same animal species
 * never appears in two consecutive rounds, even across bag reshuffles.
 */
class RoundSelector(
  private val random: Random = Random.Default,
  private val allSpecies: List<AnimalSpecies> = AnimalSpecies.entries,
) {
  private val bag = ArrayDeque<AnimalSpecies>()
  var lastSelected: AnimalSpecies? = null
    private set

  fun nextSpecies(): AnimalSpecies {
    if (bag.isEmpty()) {
      refillBag()
    }
    val next = bag.removeFirst()
    lastSelected = next
    return next
  }

  private fun refillBag() {
    val shuffled = allSpecies.shuffled(random).toMutableList()
    if (shuffled.size > 1 && lastSelected != null && shuffled.first() == lastSelected) {
      val swapIndex = 1 + random.nextInt(shuffled.size - 1)
      val tmp = shuffled[0]
      shuffled[0] = shuffled[swapIndex]
      shuffled[swapIndex] = tmp
    }
    bag.addAll(shuffled)
  }

  fun nextMapSeed(): Long = random.nextLong()
}
