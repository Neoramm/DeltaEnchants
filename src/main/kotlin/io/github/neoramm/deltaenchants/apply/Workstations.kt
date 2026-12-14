package io.github.neoramm.deltaenchants.apply

import io.github.neoramm.deltaenchants.definition.Source
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Settings
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.EnchantmentHelper
import org.bukkit.craftbukkit.enchantments.CraftEnchantment
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.enchantment.EnchantItemEvent
import org.bukkit.event.inventory.PrepareAnvilEvent
import org.bukkit.event.inventory.PrepareGrindstoneEvent
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.ceil
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment
import org.bukkit.enchantments.Enchantment as BukkitEnchantment

@Suppress("UnstableApiUsage")
class Workstations(
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val books: Books,
  private val application: EnchantApplication,
  private val settings: () -> Settings,
) : Listener {

  private val renames = MiniMessage.builder()
    .tags(
      TagResolver.resolver(
        StandardTags.color(), StandardTags.decorations(), StandardTags.gradient(), StandardTags.rainbow(),
        StandardTags.reset()
      )
    )
    .build()

  @EventHandler(priority = EventPriority.HIGH)
  fun onAnvil(event: PrepareAnvilEvent) {
    val view = event.view
    val anvil = settings().anvil
    view.maximumRepairCost = anvil.maxCost
    val result = event.result ?: return
    if (result.isEmpty) {
      return
    }
    val player = view.player as? Player
    val nms = CraftItemStack.unwrap(result).copy()
    if (!application.valid(player, nms, EnchantmentHelper.getEnchantmentsForCrafting(nms))) {
      event.result = null
      return
    }
    var changed = false
    if (!anvil.reworkPenalty) {
      nms.set(DataComponents.REPAIR_COST, 0)
      changed = true
    }
    val rename = view.renameText
    if (anvil.colorRenames && player != null && player.hasPermission(COLOR_PERMISSION) && !rename.isNullOrBlank() && '<' in rename) {
      val bukkit = CraftItemStack.asCraftMirror(nms)
      bukkit.editMeta {
        it.customName(
          renames.deserialize(rename).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
        )
      }
      event.result = bukkit
      changed = false
    }
    if (changed) {
      event.result = CraftItemStack.asCraftMirror(nms)
    }
    if (anvil.costMultiplier != 1.0 && view.repairCost > 0) {
      view.repairCost = ceil(view.repairCost * anvil.costMultiplier).toInt().coerceAtLeast(1)
    }
  }

  @EventHandler(priority = EventPriority.HIGH)
  fun onGrindstone(event: PrepareGrindstoneEvent) {
    val result = event.result ?: return
    if (result.isEmpty) {
      return
    }
    val kept = LinkedHashMap<Holder<NmsEnchantment>, Int>()
    for (input in listOf(event.inventory.upperItem, event.inventory.lowerItem)) {
      if (input == null || input.isEmpty) {
        continue
      }
      val enchantments = EnchantmentHelper.getEnchantmentsForCrafting(CraftItemStack.unwrap(input))
      for (entry in enchantments.entrySet()) {
        if (!catalog.removable(entry.key)) {
          kept.merge(entry.key, entry.intValue, ::maxOf)
        }
      }
    }
    if (kept.isEmpty()) {
      return
    }
    var nms = CraftItemStack.unwrap(result).copy()
    if (nms.`is`(Items.BOOK)) {
      nms = nms.transmuteCopy(Items.ENCHANTED_BOOK)
    }
    for ((holder, level) in kept) {
      items.set(nms, holder, level)
    }
    event.result = CraftItemStack.asCraftMirror(nms)
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onEnchant(event: EnchantItemEvent) {
    val toAdd = event.enchantsToAdd
    if (toAdd.isEmpty()) {
      return
    }
    val original = LinkedHashMap(toAdd)
    val random = ThreadLocalRandom.current()
    val table = settings().table
    val iterator = toAdd.entries.iterator()
    var index = 0
    while (iterator.hasNext()) {
      val entry = iterator.next()
      val enchant = catalog.find(entry.key)
      val dropped = enchant != null && (random.nextDouble(100.0) >= enchant.rules.chance(Source.ENCHANTING_TABLE)
        || event.expLevelCost < enchant.rules.minTableLevel)
      val capped = table.maxEnchants in 1..index
      val reduced = index > 0 && table.reduction > 0 && random.nextDouble(100.0) < table.reduction
      if (dropped || capped || reduced) {
        iterator.remove()
        continue
      }
      val bias = catalog.type(CraftEnchantment.bukkitToMinecraftHolder(entry.key)).highLevelBias
      var level = entry.value
      while (level > 1 && bias > 0 && random.nextDouble() < bias) {
        level--
      }
      entry.setValue(level)
      index++
    }
    val item = CraftItemStack.unwrap(event.item)
    if (!EnchantApplication.isBook(item)) {
      filterRules(event.enchanter, item, toAdd)
    }
    if (toAdd.isEmpty()) {
      val fallback = original.entries.firstOrNull { catalog.find(it.key) == null } ?: original.entries.first()
      toAdd[fallback.key] = fallback.value
    }
    if (item.`is`(Items.BOOK) && toAdd.size == 1) {
      val (enchantment, level) = toAdd.entries.first()
      val holder = CraftEnchantment.bukkitToMinecraftHolder(enchantment)
      if (books.styled(holder)) {
        event.item = books.create(holder, level, event.enchanter)
      }
    }
  }

  private fun filterRules(player: Player, item: NmsItemStack, toAdd: MutableMap<BukkitEnchantment, Int>) {
    val accepted = LinkedHashMap<BukkitEnchantment, Int>()
    for ((enchantment, level) in toAdd) {
      val trial = item.copy()
      accepted.forEach { (other, otherLevel) ->
        items.set(
          trial,
          CraftEnchantment.bukkitToMinecraftHolder(other),
          otherLevel
        )
      }
      items.set(trial, CraftEnchantment.bukkitToMinecraftHolder(enchantment), level)
      if (application.valid(player, trial, EnchantmentHelper.getEnchantmentsForCrafting(trial))) {
        accepted[enchantment] = level
      }
    }
    toAdd.keys.retainAll(accepted.keys)
  }

  companion object {

    const val COLOR_PERMISSION = "deltaenchants.anvil.color"
  }
}
