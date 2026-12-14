package io.github.neoramm.deltaenchants.display

import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.persistence.PersistentDataType
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class DescriptionToggles : Listener {

  private val hidden: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

  fun shows(viewer: UUID?): Boolean = viewer == null || viewer !in hidden

  fun toggle(player: Player): Boolean {
    val showing = !shows(player.uniqueId)
    if (showing) {
      hidden -= player.uniqueId
      player.persistentDataContainer.remove(KEY)
    } else {
      hidden += player.uniqueId
      player.persistentDataContainer.set(KEY, PersistentDataType.BOOLEAN, true)
    }
    player.updateInventory()
    return showing
  }

  @EventHandler(priority = EventPriority.LOWEST)
  fun onJoin(event: PlayerJoinEvent) {
    if (event.player.persistentDataContainer.has(KEY)) {
      hidden += event.player.uniqueId
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onQuit(event: PlayerQuitEvent) {
    hidden -= event.player.uniqueId
  }

  companion object {

    val KEY = NamespacedKey("deltaenchants", "hide_descriptions")
  }
}
