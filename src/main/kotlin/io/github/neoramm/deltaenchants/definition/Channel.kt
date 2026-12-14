package io.github.neoramm.deltaenchants.definition

import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys
import io.papermc.paper.registry.tag.TagKey
import org.bukkit.enchantments.Enchantment

/**
 * Gameplay source through which an enchantment can be obtained and its corresponding Paper
 * enchantment registry tags.
 *
 * @property key configuration identifier used in `obtain` sections
 * @property label human-readable channel name used in menus and messages
 * @property source matching roll [Source]
 * @property tags Paper enchantment tag keys populated when this channel is enabled
 */
enum class Channel(val key: String, val label: String, val source: Source, val tags: List<TagKey<Enchantment>>) {
  ENCHANTING_TABLE(
    "enchanting-table", "enchanting table", Source.ENCHANTING_TABLE,
    listOf(EnchantmentTagKeys.IN_ENCHANTING_TABLE)
  ),
  VILLAGERS(
    "villagers", "villagers", Source.VILLAGERS, listOf(
      EnchantmentTagKeys.TRADEABLE,
      EnchantmentTagKeys.TRADES_DESERT_COMMON,
      EnchantmentTagKeys.TRADES_JUNGLE_COMMON,
      EnchantmentTagKeys.TRADES_PLAINS_COMMON,
      EnchantmentTagKeys.TRADES_SAVANNA_COMMON,
      EnchantmentTagKeys.TRADES_SNOW_COMMON,
      EnchantmentTagKeys.TRADES_SWAMP_COMMON,
      EnchantmentTagKeys.TRADES_TAIGA_COMMON,
    )
  ),
  LOOT("loot", "structure chests", Source.LOOT, listOf(EnchantmentTagKeys.ON_RANDOM_LOOT)),
  FISHING("fishing", "fishing", Source.FISHING, listOf(EnchantmentTagKeys.ON_RANDOM_LOOT)),
  MOB_EQUIPMENT(
    "mob-equipment", "mob equipment", Source.MOB_EQUIPMENT,
    listOf(EnchantmentTagKeys.ON_MOB_SPAWN_EQUIPMENT)
  ),
  TRADED_EQUIPMENT(
    "traded-equipment", "traded equipment", Source.TRADED_EQUIPMENT,
    listOf(EnchantmentTagKeys.ON_TRADED_EQUIPMENT)
  );

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    /**
     * Returns the channel matching [key] case-sensitively, or `null` if unknown.
     */
    fun find(key: String): Channel? = entries.firstOrNull { it.key == key }
  }
}
