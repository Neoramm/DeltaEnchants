package io.github.neoramm.deltaenchants.apply

import io.github.neoramm.deltaenchants.definition.ApplyPrice
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.Settings
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.minecraft.core.component.DataComponents
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCreativeEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.plugin.Plugin
import java.util.concurrent.ThreadLocalRandom
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class DragAndDrop(
  private val plugin: Plugin,
  private val catalog: EnchantCatalog,
  private val application: EnchantApplication,
  private val books: Books,
  private val payments: Payments,
  private val settings: () -> Settings,
  private val protector: (Player, ItemStack) -> Boolean = { _, _ -> false },
) : Listener {

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onClick(event: InventoryClickEvent) {
    val current = settings()
    if (!current.apply.dragAndDrop || event is InventoryCreativeEvent) {
      return
    }
    val player = event.whoClicked as? Player ?: return
    if (event.click != ClickType.LEFT && event.click != ClickType.RIGHT || event.clickedInventory !is PlayerInventory) {
      return
    }
    val cursor = event.cursor
    val clicked = event.currentItem ?: return
    if (cursor.type != Material.ENCHANTED_BOOK || clicked.isEmpty || clicked.type == Material.ENCHANTED_BOOK
      || clicked.type == Material.BOOK
    ) {
      return
    }
    val stored = CraftItemStack.unwrap(cursor).get(DataComponents.STORED_ENCHANTMENTS) ?: return
    if (stored.isEmpty || stored.keySet().any { catalog.find(it.value())?.rules?.dragAndDrop == false }) {
      return
    }
    event.isCancelled = true
    val messages = current.messages
    val target = CraftItemStack.unwrap(clicked).copy()
    val plans = ArrayList<EnchantApplication.Plan>()
    for (entry in stored.entrySet()) {
      when (val verdict = application.check(player, target, entry.key, entry.intValue)) {
        is EnchantApplication.Denied -> {
          deny(player, messages, verdict)
          return
        }

        is EnchantApplication.Allowed -> {
          plans += verdict.plan
          application.apply(target, verdict.plan)
        }
      }
    }
    val price = total(stored.entrySet().map { it.key.value() to it.intValue })
    if (!payments.affordable(player, price)) {
      messages.send(player, "apply-price", "price" to payments.describe(price, messages))
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return
    }
    payments.charge(player, price)
    val rates = if (current.apply.rates) books.rates(cursor) else null
    consumeBook(event, cursor)
    val random = ThreadLocalRandom.current()
    if (rates != null && random.nextInt(100) >= rates.success) {
      if (random.nextInt(100) < rates.destroy && !protector(player, clicked)) {
        event.currentItem = null
        messages.send(player, "apply-destroyed", "item" to clicked.effectiveName())
        player.playSound(player, Sound.ENTITY_ITEM_BREAK, 1f, 1f)
      } else {
        messages.send(player, "apply-failed", "item" to clicked.effectiveName())
        player.playSound(player, Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f)
      }
      resync(player)
      return
    }
    event.currentItem = CraftItemStack.asCraftMirror(target)
    val names = plans.map { EnchantApplication.name(it.holder, it.level) }
    messages.send(
      player,
      "apply-success",
      "name" to Component.join(JoinConfiguration.separator(SEPARATOR), names),
      "item" to clicked.effectiveName()
    )
    player.playSound(player, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f)
    resync(player)
  }

  private fun deny(player: Player, messages: Messages, denied: EnchantApplication.Denied) {
    messages.send(player, denied.reason.message, "name" to denied.detail, "limit" to Component.text(denied.limit))
    player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
  }

  private fun total(entries: List<Pair<NmsEnchantment, Int>>): ApplyPrice {
    var total = ApplyPrice.FREE
    for ((value, level) in entries) {
      val price = catalog.find(value)?.rules?.price ?: continue
      total += if (price.perLevel) price.times(level) else price
    }
    return total
  }

  private fun consumeBook(event: InventoryClickEvent, cursor: ItemStack) {
    if (cursor.amount > 1) {
      val rest = cursor.clone()
      rest.amount = cursor.amount - 1
      event.view.setCursor(rest)
    } else {
      event.view.setCursor(null)
    }
  }

  private fun resync(player: Player) {
    player.scheduler.run(plugin, { player.updateInventory() }, null)
  }

  companion object {

    private val SEPARATOR = Component.text(", ")
  }
}
