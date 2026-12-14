package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.apply.Payments
import io.github.neoramm.deltaenchants.definition.ApplyPrice
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.Settings
import io.github.neoramm.deltaenchants.message.StaticTexts
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.enchantment.ItemEnchantments
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

class TradeMenus(
  private val plugin: Plugin,
  private val catalog: EnchantCatalog,
  private val books: Books,
  private val specials: SpecialItems,
  private val gifts: Gifts,
  private val payments: Payments,
  private val settings: () -> Settings,
) : Listener {

  private abstract class Holder(val player: Player) : InventoryHolder {

    lateinit var view: Inventory

    override fun getInventory(): Inventory = view

    abstract fun open(slot: Int): Boolean
  }

  private class TinkererHolder(player: Player) : Holder(player) {

    var done = false

    override fun open(slot: Int): Boolean = slot < TINKERER_INPUTS
  }

  private class AlchemistHolder(player: Player) : Holder(player) {

    override fun open(slot: Int): Boolean = slot == LEFT || slot == RIGHT
  }

  private class Trade(val experience: Int, val gifts: List<String>)

  private class Mix(val result: ItemStack, val price: ApplyPrice)

  private fun messages(): Messages = settings().messages

  fun openTinkerer(player: Player): Boolean {
    val options = settings().extras.tinkerer
    if (!options.enabled) {
      return false
    }
    val holder = TinkererHolder(player)
    holder.view = plugin.server.createInventory(holder, TINKERER_SIZE, StaticTexts.render(options.title))
    for (slot in TINKERER_INPUTS until TINKERER_SIZE) {
      holder.view.setItem(slot, filler())
    }
    refreshTinkerer(holder)
    player.openInventory(holder.view)
    return true
  }

  fun openAlchemist(player: Player): Boolean {
    val options = settings().extras.alchemist
    if (!options.enabled) {
      return false
    }
    val holder = AlchemistHolder(player)
    holder.view = plugin.server.createInventory(holder, ALCHEMIST_SIZE, StaticTexts.render(options.title))
    for (slot in 0 until ALCHEMIST_SIZE) {
      if (!holder.open(slot)) {
        holder.view.setItem(slot, filler())
      }
    }
    refreshAlchemist(holder)
    player.openInventory(holder.view)
    return true
  }

  @EventHandler(priority = EventPriority.LOW)
  fun onClick(event: InventoryClickEvent) {
    val holder = event.view.topInventory.getHolder(false) as? Holder ?: return
    val top = event.rawSlot in 0 until event.view.topInventory.size
    if (event.click == ClickType.DOUBLE_CLICK || top && !holder.open(event.rawSlot)) {
      event.isCancelled = true
    }
    if (!top && event.isShiftClick && holder is AlchemistHolder) {
      event.isCancelled = true
      val item = event.currentItem ?: return
      val slot = listOf(LEFT, RIGHT).firstOrNull { holder.view.getItem(it)?.isEmpty ?: true } ?: return
      holder.view.setItem(slot, item.clone())
      event.currentItem = null
      later(holder)
      return
    }
    if (top && event.rawSlot == ACCEPT && holder is TinkererHolder) {
      accept(holder)
      return
    }
    if (top && event.rawSlot == CANCEL && holder is TinkererHolder) {
      holder.player.closeInventory()
      return
    }
    if (top && event.rawSlot == COMBINE && holder is AlchemistHolder) {
      combine(holder)
      return
    }
    later(holder)
  }

  @EventHandler(priority = EventPriority.LOW)
  fun onDrag(event: InventoryDragEvent) {
    val holder = event.view.topInventory.getHolder(false) as? Holder ?: return
    val size = event.view.topInventory.size
    if (event.rawSlots.any { it < size && !holder.open(it) }) {
      event.isCancelled = true
      return
    }
    later(holder)
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onClose(event: InventoryCloseEvent) {
    val holder = event.inventory.getHolder(false) as? Holder ?: return
    for (slot in 0 until holder.view.size) {
      if (!holder.open(slot)) {
        continue
      }
      val item = holder.view.getItem(slot) ?: continue
      holder.view.setItem(slot, null)
      gifts.give(holder.player, item)
    }
  }

  private fun later(holder: Holder) {
    holder.player.scheduler.run(plugin, {
      when (holder) {
        is TinkererHolder -> refreshTinkerer(holder)
        is AlchemistHolder -> refreshAlchemist(holder)
      }
    }, null)
  }

  private fun refreshTinkerer(holder: TinkererHolder) {
    val trades = (0 until TINKERER_INPUTS).mapNotNull { slot -> holder.view.getItem(slot)?.let(::trade) }
    val experience = trades.sumOf { it.experience }
    val count = trades.sumOf { it.gifts.size }
    val values = arrayOf("amount" to Component.text(experience), "count" to Component.text(count))
    holder.view.setItem(
      ACCEPT, button(
        Material.LIME_STAINED_GLASS_PANE, messages().get(holder.player, "tinkerer-accept", *values),
        messages().get(holder.player, "tinkerer-accept-lore", *values)
      )
    )
    holder.view.setItem(
      CANCEL,
      button(Material.RED_STAINED_GLASS_PANE, messages().get(holder.player, "tinkerer-cancel"), null)
    )
  }

  private fun accept(holder: TinkererHolder) {
    val player = holder.player
    var experience = 0
    var given = 0
    var returned = false
    for (slot in 0 until TINKERER_INPUTS) {
      val item = holder.view.getItem(slot) ?: continue
      holder.view.setItem(slot, null)
      val trade = trade(item)
      if (trade == null) {
        gifts.give(player, item)
        returned = true
        continue
      }
      experience += trade.experience
      for (id in trade.gifts) {
        val gift = gifts.create(id, 1, player)
        if (gift == null) {
          plugin.logger.warning("The Tinkerer could not give '$id': it is not an item (tinkerer.books in config.yml)")
          continue
        }
        gifts.give(player, gift)
        given++
      }
    }
    if (experience == 0 && given == 0) {
      messages().send(player, if (returned) "tinkerer-returned" else "tinkerer-empty")
      refreshTinkerer(holder)
      return
    }
    if (experience > 0) {
      player.giveExp(experience)
    }
    messages().send(player, "tinkerer-done", "amount" to Component.text(experience), "count" to Component.text(given))
    if (returned) {
      messages().send(player, "tinkerer-returned")
    }
    player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f)
    refreshTinkerer(holder)
  }

  private fun trade(item: ItemStack): Trade? {
    if (item.isEmpty || Marks.special(item) != null) {
      return null
    }
    val options = settings().extras.tinkerer
    val stack = CraftItemStack.unwrap(item)
    val stored = stack.get(DataComponents.STORED_ENCHANTMENTS)
    if (stored != null && !stored.isEmpty) {
      val rarity = rarity(stored)
      val give = options.book(rarity) ?: return null
      return Trade(0, List(item.amount) { give })
    }
    val enchantments = stack.get(DataComponents.ENCHANTMENTS) ?: return null
    val experience = enchantments.entrySet().sumOf { entry ->
      entry.intValue * options.experience(catalog.find(entry.key.value())?.definition?.rarity?.id)
    } * item.amount
    return if (experience > 0) Trade(experience, emptyList()) else null
  }

  private fun rarity(stored: ItemEnchantments): String? =
    stored.keySet().mapNotNull { catalog.find(it.value()) }
      .maxByOrNull { it.definition.rarity.order }?.definition?.rarity?.id

  private fun refreshAlchemist(holder: AlchemistHolder) {
    val mix = mix(holder.player, holder.view.getItem(LEFT), holder.view.getItem(RIGHT))
    holder.view.setItem(PREVIEW, mix?.result ?: filler())
    val lore = mix?.let {
      messages().get(
        holder.player,
        "alchemist-combine-lore",
        "price" to payments.describe(it.price, messages())
      )
    }
    val title = messages().get(holder.player, if (mix == null) "alchemist-waiting" else "alchemist-combine")
    holder.view.setItem(
      COMBINE,
      button(if (mix == null) Material.GRAY_STAINED_GLASS_PANE else Material.LIME_STAINED_GLASS_PANE, title, lore)
    )
  }

  private fun combine(holder: AlchemistHolder) {
    val player = holder.player
    val mix = mix(player, holder.view.getItem(LEFT), holder.view.getItem(RIGHT))
    if (mix == null) {
      messages().send(player, "alchemist-invalid")
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return
    }
    if (!payments.affordable(player, mix.price)) {
      messages().send(player, "alchemist-price", "price" to payments.describe(mix.price, messages()))
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return
    }
    payments.charge(player, mix.price)
    holder.view.setItem(LEFT, null)
    holder.view.setItem(RIGHT, null)
    gifts.give(player, mix.result)
    messages().send(player, "alchemist-done", "name" to mix.result.effectiveName())
    player.playSound(player, Sound.BLOCK_BREWING_STAND_BREW, 1f, 1f)
    refreshAlchemist(holder)
  }

  private fun mix(player: Player, left: ItemStack?, right: ItemStack?): Mix? {
    if (left == null || right == null || left.isEmpty || right.isEmpty || left.amount != 1 || right.amount != 1) {
      return null
    }
    val options = settings().extras.alchemist
    val dust = specials.find(left)
    if (dust != null) {
      if (!options.dusts || dust.kind != SpecialKind.MAGIC_DUST || specials.find(right)?.id != dust.id) {
        return null
      }
      val value = Alchemy.dust(Marks.value(left), Marks.value(right), options.maxDust)
      val result = specials.create(dust.id, 1, value, player) ?: return null
      return Mix(result, options.dustPrice)
    }
    if (!options.books) {
      return null
    }
    val first = single(left) ?: return null
    val second = single(right) ?: return null
    if (first.first.value() !== second.first.value() || first.second != second.second || first.second >= first.first.value().maxLevel) {
      return null
    }
    val level = first.second + 1
    val result = books.create(first.first, level, player)
    val a = books.rates(left)
    val b = books.rates(right)
    if (a != null && b != null) {
      result.editPersistentDataContainer { data ->
        data.set(Books.SUCCESS, PersistentDataType.INTEGER, Alchemy.average(a.success, b.success))
        data.set(Books.DESTROY, PersistentDataType.INTEGER, Alchemy.average(a.destroy, b.destroy))
      }
    }
    val price = options.bookPrice.let { if (it.perLevel) it.times(level) else it }
    return Mix(result, price)
  }

  private fun single(item: ItemStack) = CraftItemStack.unwrap(item).get(DataComponents.STORED_ENCHANTMENTS)
    ?.takeIf { it.size() == 1 }?.entrySet()?.first()?.let { it.key to it.intValue }

  private fun filler(): ItemStack = button(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), null)

  private fun button(material: Material, name: Component, lore: Component?): ItemStack {
    val item = ItemStack.of(material)
    item.editMeta { meta ->
      meta.displayName(name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE))
      lore?.let { meta.lore(listOf(it.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE))) }
    }
    return item
  }

  companion object {

    private const val TINKERER_SIZE = 54
    private const val TINKERER_INPUTS = 45
    private const val ACCEPT = 48
    private const val CANCEL = 50
    private const val ALCHEMIST_SIZE = 27
    private const val LEFT = 11
    private const val RIGHT = 15
    private const val PREVIEW = 13
    private const val COMBINE = 22
  }
}

object Alchemy {

  fun dust(first: Double, second: Double, max: Int): Double = (first + second).coerceAtMost(max.toDouble())

  fun average(first: Int, second: Int): Int = ((first + second) / 2.0).toInt().coerceIn(0, 100)
}
