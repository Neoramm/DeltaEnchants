package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.triggerengine.core.placeholder.PlaceholderStore
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent

class PlaceholderPreloader(private val store: PlaceholderStore, private val items: () -> EnchantedItems) : Listener {

  @EventHandler(priority = EventPriority.MONITOR)
  fun onJoin(event: PlayerJoinEvent) {
    val inventory = event.player.inventory
    val cache = items()
    for (stack in inventory.contents) {
      if (stack == null || stack.isEmpty) {
        continue
      }
      for ((enchant, id) in cache.instances(CraftItemStack.unwrap(stack))) {
        store.preload(EnchantHolder.placeholderKey(enchant.id), id)
      }
    }
  }
}
