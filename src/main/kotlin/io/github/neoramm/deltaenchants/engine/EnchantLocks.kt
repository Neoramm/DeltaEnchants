package io.github.neoramm.deltaenchants.engine

import java.util.*
import java.util.concurrent.ConcurrentHashMap

class EnchantLocks {

  private val locks = ConcurrentHashMap<UUID, ConcurrentHashMap<String, Long>>()

  fun lock(player: UUID, enchant: String, ticks: Long) {
    val until = System.nanoTime() + ticks * NANOS_PER_TICK
    locks.computeIfAbsent(player) { ConcurrentHashMap() }.merge(enchant, until, ::maxOf)
  }

  fun locked(player: UUID, enchant: String): Boolean {
    if (locks.isEmpty()) {
      return false
    }
    val held = locks[player] ?: return false
    return active(held, enchant) || active(held, ALL)
  }

  fun forget(player: UUID) {
    locks.remove(player)
  }

  private fun active(held: ConcurrentHashMap<String, Long>, enchant: String): Boolean {
    val until = held[enchant] ?: return false
    if (System.nanoTime() - until >= 0) {
      held.remove(enchant, until)
      return false
    }
    return true
  }

  companion object {

    const val ALL = "all"
    private const val NANOS_PER_TICK = 50_000_000L
  }
}
