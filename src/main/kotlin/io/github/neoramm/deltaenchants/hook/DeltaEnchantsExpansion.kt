package io.github.neoramm.deltaenchants.hook

import io.github.neoramm.deltaenchants.apply.EnchantApplication
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.item.EquipmentScan
import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.plugin.Plugin

class DeltaEnchantsExpansion(
  private val plugin: Plugin,
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val application: EnchantApplication,
) : PlaceholderExpansion() {

  override fun getIdentifier(): String = "deltaenchants"

  override fun getAuthor(): String = plugin.pluginMeta.authors.joinToString(", ")

  override fun getVersion(): String = plugin.pluginMeta.version

  override fun persist(): Boolean = true

  override fun onRequest(offline: OfflinePlayer?, params: String): String? {
    if (params == "count") {
      return catalog.size.toString()
    }
    details(params)?.let { return it }
    val player = offline?.player ?: return null
    return when {
      params == "limit" -> application.limit(player).toString()
      params == "held_count" -> (items.active(player.inventory.itemInMainHand)?.count ?: 0).toString()
      params == "held_total" -> player.inventory.itemInMainHand.enchantments.size.toString()
      params.startsWith("held_") -> level(player, EquipmentSlot.HAND, params.removePrefix("held_"))
      params.startsWith("slot_") -> {
        val rest = params.removePrefix("slot_")
        val slot = SLOTS.entries.firstOrNull { rest.startsWith(it.key + "_") } ?: return null
        level(player, slot.value, rest.removePrefix(slot.key + "_"))
      }

      params.startsWith("level_") -> {
        val enchant = catalog.find(params.removePrefix("level_")) ?: return null
        val scan = EquipmentScan()
        scan.fill(player, items)
        scan.level(enchant).toString()
      }

      else -> null
    }
  }

  private fun details(params: String): String? {
    val (field, id) = FIELDS.firstOrNull { params.startsWith("${it}_") }?.let { it to params.removePrefix("${it}_") }
      ?: return null
    val enchant = catalog.find(id) ?: return null
    return when (field) {
      "name" -> enchant.display.plainName
      "max" -> enchant.maxLevel.toString()
      "rarity" -> enchant.definition.rarity.name
      "type" -> enchant.rules.type.name
      else -> null
    }
  }

  private fun level(player: Player, slot: EquipmentSlot, id: String): String? {
    val enchant = catalog.find(id) ?: return null
    val item = player.inventory.getItem(slot)
    return (items.active(item)?.level(enchant) ?: 0).toString()
  }

  companion object {

    private val FIELDS = listOf("name", "max", "rarity", "type")
    private val SLOTS = linkedMapOf(
      "mainhand" to EquipmentSlot.HAND,
      "offhand" to EquipmentSlot.OFF_HAND,
      "head" to EquipmentSlot.HEAD,
      "chest" to EquipmentSlot.CHEST,
      "legs" to EquipmentSlot.LEGS,
      "feet" to EquipmentSlot.FEET,
    )
  }
}

object PlaceholderHook {

  fun register(
    plugin: Plugin,
    catalog: EnchantCatalog,
    items: EnchantedItems,
    application: EnchantApplication
  ): () -> Unit {
    val expansion = DeltaEnchantsExpansion(plugin, catalog, items, application)
    expansion.register()
    return { expansion.unregister() }
  }
}
