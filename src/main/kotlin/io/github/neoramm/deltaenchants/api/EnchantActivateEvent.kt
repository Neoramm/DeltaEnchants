package io.github.neoramm.deltaenchants.api

import org.bukkit.Bukkit
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.HandlerList
import org.bukkit.event.player.PlayerEvent

/**
 * Fired before a custom enchantment trigger executes for a player.
 *
 * Cancelling this event prevents the enchantment's trigger actions from running for that
 * activation.
 *
 * @property enchantment Paper enchantment instance being activated
 * @property level effective enchantment level on the triggering item
 * @property trigger identifier of the trigger type that initiated activation
 */
class EnchantActivateEvent(
  player: Player,
  val enchantment: Enchantment,
  val level: Int,
  val trigger: String,
) : PlayerEvent(player, !Bukkit.isPrimaryThread()), Cancellable {

  private var cancelled = false

  override fun isCancelled(): Boolean = cancelled

  override fun setCancelled(cancel: Boolean) {
    cancelled = cancel
  }

  override fun getHandlers(): HandlerList = HANDLERS

  companion object {

    private val HANDLERS = HandlerList()

    @JvmStatic
    fun getHandlerList(): HandlerList = HANDLERS

    fun listened(): Boolean = HANDLERS.registeredListeners.isNotEmpty()
  }
}
