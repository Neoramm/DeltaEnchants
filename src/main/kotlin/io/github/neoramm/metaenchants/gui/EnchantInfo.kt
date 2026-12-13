package io.github.neoramm.metaenchants.gui

import io.github.neoramm.metaenchants.definition.Channel
import io.github.neoramm.metaenchants.enchant.MetaEnchant
import io.github.neoramm.metaenchants.message.StaticTexts
import net.kyori.adventure.text.Component

object EnchantInfo {

  fun values(enchant: MetaEnchant): Array<Pair<String, Component>> {
    val definition = enchant.definition
    val rarity = definition.rarity
    val obtain = Channel.entries.filter { it in definition.obtain }
      .joinToString(", ") { channel -> label(channel, enchant.rules.chances[channel.source] ?: 100.0) }
    return arrayOf(
      "name" to enchant.display.name,
      "id" to Component.text(definition.key.asString()),
      "rarity" to StaticTexts.render(rarity.color + rarity.name),
      "max_level" to Component.text(definition.maxLevel),
      "weight" to Component.text(definition.weight),
      "anvil_cost" to Component.text(definition.anvilCost),
      "slots" to Component.text(definition.slots.joinToString(", ") { it.key }),
      "items" to Component.text(definition.supportedItems.joinToString(", ")),
      "incompatible" to Component.text(definition.incompatible.ifEmpty { listOf("-") }.joinToString(", ")),
      "obtain" to Component.text(obtain.ifEmpty { "commands only" }),
      "treasure" to Component.text(if (definition.treasure) "yes" else "no"),
      "curse" to Component.text(if (definition.curse) "yes" else "no"),
    )
  }

  fun lines(enchant: MetaEnchant, templates: List<String>): List<Component> {
    val values = values(enchant)
    return templates.map { StaticTexts.replace(StaticTexts.lore(it), *values) }
  }

  private fun label(channel: Channel, chance: Double): String {
    if (chance >= 100.0) return channel.label
    val value = if (chance == Math.floor(chance)) chance.toInt().toString() else chance.toString()
    return "${channel.label} ($value%)"
  }
}
