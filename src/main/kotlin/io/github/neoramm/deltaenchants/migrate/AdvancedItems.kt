package io.github.neoramm.deltaenchants.migrate

import io.github.neoramm.deltaenchants.display.Numerals
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.AdvancedSettings
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryOpenEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import java.util.*
import java.util.logging.Logger
import net.minecraft.world.item.ItemStack as NmsItemStack

class AdvancedItems(
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val books: Books,
  private val logger: Logger,
  private val settings: () -> AdvancedSettings,
) : Listener {

  class Found(val key: String, val id: String, val level: Int, val enchant: DeltaEnchant?)

  private val missing = HashSet<String>()

  @EventHandler(priority = EventPriority.MONITOR)
  fun onJoin(event: PlayerJoinEvent) {
    if (settings().convertItems) {
      convert(event.player.inventory)
      convert(event.player.enderChest)
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  fun onOpen(event: InventoryOpenEvent) {
    if (settings().convertItems) {
      convert(event.inventory)
      convert(event.player.inventory)
    }
  }

  fun convert(inventory: Inventory): Int {
    var changed = 0
    val contents = inventory.contents
    for (slot in contents.indices) {
      val item = contents[slot] ?: continue
      val converted = convert(item) ?: continue
      inventory.setItem(slot, converted)
      changed++
    }
    return changed
  }

  fun convert(item: ItemStack): ItemStack? {
    if (item.isEmpty) {
      return null
    }
    val stack = CraftItemStack.unwrap(item)
    val found = find(stack)
    if (found.isEmpty()) {
      return null
    }
    val known = found.filter { it.enchant != null }
    found.filter { it.enchant == null && missing.add(it.id) }.forEach {
      logger.warning(
        "Items with the AdvancedEnchantments enchantment '${it.id}' were not converted: DeltaEnchants has no " +
          "enchantment with that id. Migrate it with /metacore migrate advancedenchantments and restart."
      )
    }
    if (known.isEmpty()) {
      return null
    }
    if (stack.`is`(Items.BOOK) || stack.`is`(Items.ENCHANTED_BOOK) || stack.get(DataComponents.STORED_ENCHANTMENTS) != null
      || known.none { it.enchant!!.holder.value().canEnchant(stack) }
    ) {
      val first = known.first()
      return books.create(first.enchant!!.holder, first.level).also { it.amount = item.amount }
    }
    val copy = stack.copy()
    for (each in known) {
      items.set(copy, each.enchant!!.holder, each.level)
    }
    CustomData.update(DataComponents.CUSTOM_DATA, copy) { tag ->
      known.forEach { tag.remove(it.key) }
      val bukkit = tag.getCompoundOrEmpty(BUKKIT)
      known.forEach { bukkit.remove(it.key) }
      if (bukkit.isEmpty) tag.remove(BUKKIT) else tag.put(BUKKIT, bukkit)
    }
    if (settings().removeLore) {
      removeLore(copy, known)
    }
    return CraftItemStack.asCraftMirror(copy)
  }

  fun find(stack: NmsItemStack): List<Found> {
    val data = stack.get(DataComponents.CUSTOM_DATA) ?: return emptyList()
    val tag = data.copyTag()
    val result = ArrayList<Found>()
    collect(tag, result)
    tag.getCompound(BUKKIT).ifPresent { collect(it, result) }
    return result
  }

  fun keys(stack: NmsItemStack): List<String> {
    val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return emptyList()
    return tag.keySet().toList() + tag.getCompoundOrEmpty(BUKKIT).keySet().map { "$BUKKIT/$it" }
  }

  private fun collect(tag: CompoundTag, result: MutableList<Found>) {
    val patterns = settings().keys
    for (key in tag.keySet()) {
      val match = patterns.firstNotNullOfOrNull { it.matchEntire(key) } ?: continue
      val id = (match.groups["id"]?.value ?: continue).lowercase(Locale.ROOT)
      val level = level(tag.get(key)) ?: continue
      result += Found(key, id, level.coerceIn(1, 255), catalog.find(id))
    }
  }

  private fun level(tag: Tag?): Int? {
    tag ?: return null
    tag.asNumber().orElse(null)?.let { return it.toInt() }
    return tag.asString().orElse(null)?.trim()?.toIntOrNull()
  }

  private fun removeLore(stack: NmsItemStack, found: List<Found>) {
    val lore = stack.get(DataComponents.LORE) ?: return
    val names = found.flatMap { each ->
      val name = each.enchant!!.display.plainName.lowercase(Locale.ROOT)
      listOf("$name ${Numerals.roman(each.level).lowercase(Locale.ROOT)}", "$name ${each.level}", name)
    }.toSet()
    val kept = lore.lines().filterNot { it.string.trim().lowercase(Locale.ROOT) in names }
    if (kept.size == lore.lines().size) {
      return
    }
    if (kept.isEmpty()) stack.remove(DataComponents.LORE) else stack.set(DataComponents.LORE, ItemLore(kept))
  }

  fun converted(player: Player): Int = convert(player.inventory) + convert(player.enderChest)

  companion object {

    private const val BUKKIT = "PublicBukkitValues"
  }
}
