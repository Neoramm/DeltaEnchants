package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.triggerengine.paper.item.CompositeExternalItemRegistry
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.*

class Gifts(private val specs: ItemSpecs) {

  fun create(id: String, amount: Int, viewer: Player?): ItemStack? {
    val raw = id.trim()
    val lower = raw.lowercase(Locale.ROOT)
    if (':' in lower && !lower.startsWith("minecraft:")) {
      val registry = CompositeExternalItemRegistry.current().orElse(null) ?: return null
      val item = registry.resolve(raw, specs.context(viewer)).orElse(null)?.clone() ?: return null
      item.amount = amount.coerceIn(1, item.maxStackSize)
      return item
    }
    val material = SpecialItems.material(raw) ?: return null
    return ItemStack.of(material, amount.coerceIn(1, material.maxStackSize))
  }

  fun give(player: Player, item: ItemStack) {
    player.inventory.addItem(item).values.forEach { player.world.dropItem(player.location, it) }
  }
}
