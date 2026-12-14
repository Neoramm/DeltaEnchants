package io.github.neoramm.deltaenchants.definition

/**
 * Determines how enchantment levels combine when multiple equipped items carry the same
 * enchantment.
 *
 * @property key configuration identifier
 */
enum class StackMode(val key: String) {
  /** Uses only the highest level found across matching active slots. */
  HIGHEST("highest"),

  /** Sums levels across all matching active slots. */
  SUM("sum");

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    /** Returns the stacking mode matching [key] case-sensitively, or `null` if unknown. */
    fun find(key: String): StackMode? = entries.firstOrNull { it.key == key }
  }
}
