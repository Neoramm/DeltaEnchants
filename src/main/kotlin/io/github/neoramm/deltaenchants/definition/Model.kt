package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.config.ConfigNode
import net.kyori.adventure.key.Key

/**
 * Enchanting-table cost of a level: base for level 1
 * plus an increment per additional level, as in vanilla.
 */
data class EnchantCost(val base: Int, val perLevel: Int)

/**
 * Configurable enchantment category providing default color, weight and
 * obtain channels for the enchantments using it.
 */
data class Rarity(
  val id: String,
  val name: String,
  val color: String,
  val weight: Int,
  val anvilCost: Int,
  val minCost: EnchantCost,
  val maxCost: EnchantCost,
  val obtain: Set<Channel>,
  val treasure: Boolean,
  val order: Int,
)

/**
 * Enchantment data living in the vanilla registry, so it
 * only changes on restart: levels, weights, items, slots and tags.
 */
data class EnchantDefinition(
  val id: String,
  val key: Key,
  val name: String,
  val rarity: Rarity,
  val maxLevel: Int,
  val weight: Int,
  val anvilCost: Int,
  val minCost: EnchantCost,
  val maxCost: EnchantCost,
  val supportedItems: List<String>,
  val primaryItems: List<String>?,
  val slots: List<SlotGroup>,
  val incompatible: List<String>,
  val obtain: Set<Channel>,
  val treasure: Boolean,
  val curse: Boolean,
  val stack: StackMode,
) {

  /**
   * Formatted name text already colored with its rarity, used as
   * the enchantment description in the vanilla registry.
   */
  fun coloredName(): String = rarity.color + name
}

/**
 * Result of reading rarities.yml and the enchants folder: rarities
 * in order and valid enchantments indexed by id.
 */
data class Definitions(
  val rarities: Map<String, Rarity>,
  val enchants: Map<String, EnchantDefinition>,
  val nodes: Map<String, ConfigNode> = emptyMap(),
)
