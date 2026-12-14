package io.github.neoramm.deltaenchants.api

/**
 * Determines how an enchantment's triggers are evaluated during gameplay.
 *
 * @property key configuration identifier used in enchantment definitions
 */
enum class Activation(val key: String) {
  /**
   * Enchantment is active continuously while worn or held in a matching equipment slot.
   */
  EQUIPMENT("equipment"),

  /**
   * Enchantment is resolved from the item directly involved in the triggering event, such as a
   * fired bow or thrown trident, rather than the holder's current equipment.
   */
  EVENT_ITEM("event-item"),
}
