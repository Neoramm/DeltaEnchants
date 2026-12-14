package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Messages
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.enchantment.EnchantmentHelper
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCreativeEvent
import org.bukkit.event.player.PlayerFishEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom

class SpecialListener(
  private val plugin: Plugin,
  private val specials: SpecialItems,
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val books: Books,
  private val gifts: Gifts,
  private val messages: () -> Messages,
) : Listener {

  private val renaming = ConcurrentHashMap<UUID, Pair<String, Long>>()
  private val colors = MiniMessage.builder()
    .tags(
      TagResolver.resolver(
        StandardTags.color(),
        StandardTags.decorations(),
        StandardTags.gradient(),
        StandardTags.rainbow()
      )
    )
    .build()

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onDrop(event: InventoryClickEvent) {
    if (event is InventoryCreativeEvent || event.click != ClickType.LEFT && event.click != ClickType.RIGHT
      || event.clickedInventory !is PlayerInventory
    ) {
      return
    }
    val player = event.whoClicked as? Player ?: return
    val cursor = event.cursor
    val target = event.currentItem ?: return
    if (target.isEmpty || cursor.isEmpty) {
      return
    }
    val special = specials.find(cursor) ?: return
    if (special.kind == SpecialKind.BOX || special.kind == SpecialKind.RENAME_TAG || special.kind == SpecialKind.PLAIN
      || Marks.special(target) != null
    ) {
      return
    }
    event.isCancelled = true
    val result = use(player, special, cursor, target) ?: return
    event.currentItem = result.target
    val rest = cursor.clone()
    rest.amount = cursor.amount - 1
    event.view.setCursor(if (rest.amount > 0) rest else null)
    result.extra?.let { gifts.give(player, it) }
    player.playSound(
      player,
      if (result.failed) Sound.BLOCK_ANVIL_LAND else Sound.BLOCK_ENCHANTMENT_TABLE_USE,
      0.8f,
      1.2f
    )
    player.scheduler.run(plugin, { player.updateInventory() }, null)
  }

  private class Used(val target: ItemStack?, val extra: ItemStack? = null, val failed: Boolean = false)

  private fun use(player: Player, special: SpecialItem, used: ItemStack, original: ItemStack): Used? {
    val target = original.clone()
    val name = used.effectiveName()
    val item = original.effectiveName()
    fun deny(key: String): Used? {
      messages().send(player, key, "name" to name, "item" to item)
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return null
    }

    fun done(key: String = "item-applied"): Used {
      messages().send(player, key, "name" to name, "item" to item)
      return Used(target)
    }

    val book = isBook(target)
    return when (special.kind) {
      SpecialKind.WHITE_SCROLL, SpecialKind.HOLY_SCROLL -> {
        val mark = if (special.kind == SpecialKind.WHITE_SCROLL) Marks.PROTECTED else Marks.HOLY
        when {
          book || !specials.accepts(special, target) -> deny("item-not-here")
          Marks.flag(target, mark) -> deny("item-already")
          else -> {
            target.editPersistentDataContainer { it.set(mark, PersistentDataType.BOOLEAN, special.consume) }
            done()
          }
        }
      }

      SpecialKind.BLACK_SCROLL -> blackScroll(player, special, target, name, item)
      SpecialKind.TRANSMOG -> {
        val count = EnchantmentHelper.getEnchantmentsForCrafting(CraftItemStack.unwrap(target)).size()
        if (book || count == 0) {
          return deny("item-not-here")
        }
        val base = target.persistentDataContainer.get(Marks.TRANSMOG, PersistentDataType.STRING)
          ?.let { MiniMessage.miniMessage().deserialize(it) } ?: target.effectiveName()
        val suffix = MiniMessage.miniMessage().deserialize(special.format.replace("%count%", count.toString()))
        target.editMeta { meta ->
          meta.customName(
            base.append(suffix).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
          )
        }
        target.editPersistentDataContainer {
          it.set(
            Marks.TRANSMOG,
            PersistentDataType.STRING,
            MiniMessage.miniMessage().serialize(base)
          )
        }
        done()
      }

      SpecialKind.RANDOMIZER, SpecialKind.MAGIC_DUST -> {
        val rates = if (book) books.rates(target) else null
        val enchant = bookEnchant(target)
        when {
          rates == null || enchant == null -> deny("item-not-here")
          special.rarities.isNotEmpty() && enchant.definition.rarity.id !in special.rarities -> deny("item-not-here")
          target.amount > 1 -> deny("item-stacked")
          special.kind == SpecialKind.RANDOMIZER -> {
            val style = enchant.rules.book
            setRates(target, style.success.roll(), style.destroy.roll())
            val now = books.rates(target)!!
            messages().send(
              player, "item-rerolled", "value" to Component.text(now.success),
              "amount" to Component.text(now.destroy)
            )
            Used(target)
          }

          else -> {
            val bonus = Marks.value(used).toInt()
            val success = (rates.success + bonus).coerceAtMost(100)
            val destroy = if (special.lowerDestroy) (rates.destroy - bonus).coerceAtLeast(0) else rates.destroy
            if (rates.success >= 100) {
              return deny("item-already")
            }
            setRates(target, success, destroy)
            messages().send(player, "item-dust", "value" to Component.text(success))
            Used(target)
          }
        }
      }

      SpecialKind.SLOT_INCREASER -> {
        val amount = Marks.value(used).toInt().coerceAtLeast(1)
        val current = Marks.slots(target)
        when {
          book || !specials.accepts(special, target) -> deny("item-not-here")
          special.max > 0 && current + amount > special.max -> deny("item-limit")
          ThreadLocalRandom.current().nextInt(100) >= special.success.roll() -> {
            messages().send(player, "item-failed", "name" to name, "item" to item)
            Used(original, failed = true)
          }

          else -> {
            target.editPersistentDataContainer { it.set(Marks.SLOTS, PersistentDataType.INTEGER, current + amount) }
            done()
          }
        }
      }

      SpecialKind.TRACKER -> {
        val stat = special.stat ?: return deny("item-not-here")
        when {
          book || !specials.accepts(special, target) -> deny("item-not-here")
          Marks.count(target, stat) != null -> deny("item-already")
          else -> {
            target.editPersistentDataContainer { it.set(stat.mark, PersistentDataType.LONG, 0L) }
            done()
          }
        }
      }

      SpecialKind.SOUL_GEM -> {
        if (Marks.count(target, Stat.SOULS) == null) {
          return deny("item-not-here")
        }
        Marks.add(target, Stat.SOULS, Marks.value(used).toLong())
        done()
      }

      else -> null
    }
  }

  private fun blackScroll(
    player: Player,
    special: SpecialItem,
    target: ItemStack,
    name: Component,
    item: Component
  ): Used? {
    val stack = CraftItemStack.unwrap(target)
    val choices = items.active(stack)?.enchants(catalog)?.filterKeys { it.rules.removable }.orEmpty()
    if (isBook(target) || choices.isEmpty()) {
      messages().send(player, "item-black-empty", "name" to name, "item" to item)
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return null
    }
    val (enchant, level) = choices.entries.toList()[ThreadLocalRandom.current().nextInt(choices.size)]
    items.set(stack, enchant.holder, 0)
    val result = CraftItemStack.asCraftMirror(stack)
    val book = books.create(enchant.holder, level, player)
    setRates(book, special.success.roll(), special.destroy.roll())
    messages().send(player, "item-black-done", "name" to enchant.bukkit.displayName(level), "item" to item)
    return Used(result, book)
  }

  @EventHandler(priority = EventPriority.HIGH)
  fun onUse(event: PlayerInteractEvent) {
    if (event.action != Action.RIGHT_CLICK_AIR && event.action != Action.RIGHT_CLICK_BLOCK || event.hand != EquipmentSlot.HAND) {
      return
    }
    val player = event.player
    val held = player.inventory.itemInMainHand
    val special = specials.find(held) ?: return
    when (special.kind) {
      SpecialKind.BOX -> {
        event.isCancelled = true
        val reward = pick(special.rewards) ?: return
        val gift = gifts.create(reward.give, reward.amount, player)
        if (gift == null) {
          plugin.logger.warning("The box '${special.id}' could not give '${reward.give}': it is not an item")
          return
        }
        consume(player, held)
        gifts.give(player, gift)
        messages().send(player, "item-box", "name" to gift.effectiveName())
        player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f)
      }

      SpecialKind.RENAME_TAG -> {
        event.isCancelled = true
        renaming[player.uniqueId] = special.id to System.currentTimeMillis() + RENAME_TIMEOUT
        messages().send(player, "rename-ask")
      }

      else -> {}
    }
  }

  @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
  fun onChat(event: AsyncChatEvent) {
    val player = event.player
    val (id, until) = renaming.remove(player.uniqueId) ?: return
    if (System.currentTimeMillis() > until) {
      return
    }
    event.isCancelled = true
    val text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim()
    player.scheduler.run(plugin, { rename(player, id, text) }, null)
  }

  private fun rename(player: Player, id: String, text: String) {
    val special = specials.specials.items[id] ?: return
    if (text.equals("cancel", ignoreCase = true)) {
      messages().send(player, "rename-cancel")
      return
    }
    val held = player.inventory.itemInMainHand
    val tagSlot = player.inventory.contents.indexOfFirst { Marks.special(it) == id }
    if (held.isEmpty || Marks.special(held) != null || tagSlot < 0) {
      messages().send(player, "rename-cancel")
      return
    }
    val plain = colors.stripTags(text)
    if (plain.isBlank() || plain.length > MAX_NAME || special.blacklist.any { it.containsMatchIn(plain) }) {
      messages().send(player, "rename-blocked")
      return
    }
    val name = (if (special.colors) colors.deserialize(text) else Component.text(plain))
      .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
    held.editMeta { it.customName(name) }
    val tag = player.inventory.getItem(tagSlot)!!
    tag.amount -= 1
    player.inventory.setItem(tagSlot, if (tag.amount > 0) tag else null)
    messages().send(player, "rename-done", "name" to name)
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onQuit(event: PlayerQuitEvent) {
    renaming.remove(event.player.uniqueId)
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  fun onKill(event: EntityDeathEvent) {
    val killer = event.entity.killer ?: return
    if (!specials.specials.enabled) {
      return
    }
    val weapon = killer.inventory.itemInMainHand
    if (weapon.isEmpty) {
      return
    }
    val player = event.entity is Player
    Marks.add(weapon, if (player) Stat.PLAYER_KILLS else Stat.MOB_KILLS, 1)
    val souls = if (player) specials.specials.soulsPerPlayerKill else specials.specials.soulsPerMobKill
    if (souls > 0) {
      Marks.add(weapon, Stat.SOULS, souls)
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  fun onBreak(event: BlockBreakEvent) {
    if (specials.specials.enabled) {
      val tool = event.player.inventory.itemInMainHand
      if (!tool.isEmpty) {
        Marks.add(tool, Stat.BLOCKS, 1)
      }
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  fun onFish(event: PlayerFishEvent) {
    if (event.state != PlayerFishEvent.State.CAUGHT_FISH || !specials.specials.enabled) {
      return
    }
    val hand = event.hand ?: EquipmentSlot.HAND
    val rod = event.player.inventory.getItem(hand)
    if (!rod.isEmpty) {
      Marks.add(rod, Stat.FISH, 1)
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  fun onDeath(event: PlayerDeathEvent) {
    if (event.keepInventory || !specials.specials.enabled) {
      return
    }
    val kept = ArrayList<ItemStack>()
    val drops = event.drops.iterator()
    while (drops.hasNext()) {
      val drop = drops.next() ?: continue
      val consume = drop.persistentDataContainer.get(Marks.HOLY, PersistentDataType.BOOLEAN) ?: continue
      drops.remove()
      val copy = drop.clone()
      if (consume) {
        copy.editPersistentDataContainer { it.remove(Marks.HOLY) }
      }
      kept += copy
      messages().send(event.player, "item-holy", "item" to drop.effectiveName())
    }
    event.itemsToKeep.addAll(kept)
  }

  fun protect(player: Player, target: ItemStack): Boolean {
    val consume = target.persistentDataContainer.get(Marks.PROTECTED, PersistentDataType.BOOLEAN) ?: return false
    if (consume) {
      target.editPersistentDataContainer { it.remove(Marks.PROTECTED) }
    }
    messages().send(player, "item-protected", "item" to target.effectiveName())
    return true
  }

  private fun consume(player: Player, held: ItemStack) {
    held.amount -= 1
    player.inventory.setItemInMainHand(if (held.amount > 0) held else null)
  }

  private fun pick(rewards: List<Reward>): Reward? {
    val total = rewards.sumOf { it.weight }
    if (total <= 0) {
      return null
    }
    var roll = ThreadLocalRandom.current().nextInt(total)
    for (reward in rewards) {
      roll -= reward.weight
      if (roll < 0) {
        return reward
      }
    }
    return rewards.last()
  }

  private fun bookEnchant(book: ItemStack) = CraftItemStack.unwrap(book).get(DataComponents.STORED_ENCHANTMENTS)
    ?.keySet()?.singleOrNull()?.let { catalog.find(it.value()) }

  private fun isBook(item: ItemStack): Boolean = item.type == Material.BOOK || item.type == Material.ENCHANTED_BOOK

  private fun setRates(item: ItemStack, success: Int, destroy: Int) {
    item.editPersistentDataContainer { data ->
      data.set(Books.SUCCESS, PersistentDataType.INTEGER, success.coerceIn(0, 100))
      data.set(Books.DESTROY, PersistentDataType.INTEGER, destroy.coerceIn(0, 100))
    }
  }

  companion object {

    private const val RENAME_TIMEOUT = 30_000L
    private const val MAX_NAME = 48
  }
}
