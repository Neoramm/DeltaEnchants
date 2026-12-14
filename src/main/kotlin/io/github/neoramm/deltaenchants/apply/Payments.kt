package io.github.neoramm.deltaenchants.apply

import io.github.neoramm.deltaenchants.definition.ApplyPrice
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.triggerengine.paper.economy.Wallets
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import org.bukkit.GameMode
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

class Payments(private val wallets: Wallets) {

  fun affordable(player: Player, price: ApplyPrice): Boolean {
    if (price.free() || player.gameMode == GameMode.CREATIVE) {
      return true
    }
    if (price.money > 0 && !wallets.has(player, price.money)) {
      return false
    }
    if (price.levels > 0 && player.level < price.levels) {
      return false
    }
    if (price.exp > 0 && player.calculateTotalExperiencePoints() < price.exp) {
      return false
    }
    return price.items.all { (material, amount) -> player.inventory.containsAtLeast(ItemStack.of(material), amount) }
  }

  fun charge(player: Player, price: ApplyPrice) {
    if (price.free() || player.gameMode == GameMode.CREATIVE) {
      return
    }
    if (price.money > 0) {
      wallets.withdraw(player, price.money)
    }
    if (price.levels > 0) {
      player.level -= price.levels
    }
    if (price.exp > 0) {
      player.setExperienceLevelAndProgress((player.calculateTotalExperiencePoints() - price.exp).coerceAtLeast(0))
    }
    price.items.forEach { (material, amount) -> player.inventory.removeItem(ItemStack.of(material, amount)) }
  }

  fun describe(price: ApplyPrice, messages: Messages): Component {
    val parts = ArrayList<Component>()
    if (price.money > 0) {
      val amount =
        if (price.money == Math.floor(price.money)) price.money.toLong().toString() else "%.2f".format(price.money)
      parts += messages.get("price-money", "amount" to Component.text(amount))
    }
    if (price.levels > 0) {
      parts += messages.get("price-levels", "amount" to Component.text(price.levels))
    }
    if (price.exp > 0) {
      parts += messages.get("price-exp", "amount" to Component.text(price.exp))
    }
    price.items.forEach { (material, amount) ->
      parts += messages.get(
        "price-item",
        "amount" to Component.text(amount),
        "name" to Component.translatable(material.translationKey())
      )
    }
    if (parts.isEmpty()) {
      return messages.get("price-free")
    }
    return Component.join(JoinConfiguration.separator(Component.text(", ")), parts)
  }
}
