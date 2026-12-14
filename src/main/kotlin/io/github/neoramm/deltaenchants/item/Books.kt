package io.github.neoramm.deltaenchants.item

import io.github.neoramm.deltaenchants.definition.BookStyle
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.triggerengine.paper.PaperTriggers
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.Items
import org.bukkit.NamespacedKey
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import java.util.concurrent.ThreadLocalRandom
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment
import org.bukkit.inventory.ItemStack as BukkitItemStack

class Books(
  private val items: EnchantedItems,
  private val catalog: EnchantCatalog? = null,
  private val paper: PaperTriggers? = null,
  private val keys: EnchantKeys? = null,
  private val rates: () -> Boolean = { false },
) {

  class Rates(val success: Int, val destroy: Int)

  fun create(
    holder: Holder<NmsEnchantment>,
    level: Int,
    viewer: Player? = null,
    perfect: Boolean = false
  ): BukkitItemStack {
    val enchant = catalog?.find(holder.value())
    val style = style(enchant)
    val stack = base(style, enchant, level, viewer)
    items.set(stack, holder, level)
    val mirror = CraftItemStack.asCraftMirror(stack)
    if (rates()) {
      mirror.editPersistentDataContainer { data ->
        data.set(SUCCESS, PersistentDataType.INTEGER, if (perfect) 100 else style.success.roll())
        data.set(DESTROY, PersistentDataType.INTEGER, if (perfect) 0 else style.destroy.roll())
      }
    }
    return mirror
  }

  fun create(enchant: DeltaEnchant, level: Int, viewer: Player? = null, perfect: Boolean = false): BukkitItemStack =
    create(enchant.holder, level, viewer, perfect)

  fun styled(holder: Holder<NmsEnchantment>): Boolean {
    val style = catalog?.find(holder.value())?.rules?.book ?: return false
    return style.item != null || style.stackable || rates()
  }

  fun restyle(stack: NmsItemStack): NmsItemStack? {
    if (catalog == null || !stack.`is`(Items.ENCHANTED_BOOK)) {
      return null
    }
    val stored = stack.get(DataComponents.STORED_ENCHANTMENTS) ?: return null
    if (stored.size() != 1) {
      return null
    }
    val entry = stored.entrySet().first()
    val enchant = catalog.find(entry.key.value()) ?: return null
    if (!styled(enchant.holder)) {
      return null
    }
    return CraftItemStack.unwrap(create(enchant.holder, entry.intValue)).copyWithCount(stack.count)
  }

  fun rates(stack: BukkitItemStack): Rates? {
    val data = stack.persistentDataContainer
    val success = data.get(SUCCESS, PersistentDataType.INTEGER) ?: return null
    return Rates(success.coerceIn(0, 100), (data.get(DESTROY, PersistentDataType.INTEGER) ?: 0).coerceIn(0, 100))
  }

  fun random(rarity: String?, type: String?): Pair<DeltaEnchant, Int>? {
    val pool = catalog?.enchants?.filter { enchant ->
      (rarity == null || enchant.definition.rarity.id == rarity) && (type == null || enchant.rules.type.id == type)
    }.orEmpty()
    if (pool.isEmpty()) {
      return null
    }
    val total = pool.sumOf { it.definition.weight }
    var roll = ThreadLocalRandom.current().nextInt(total)
    for (enchant in pool) {
      roll -= enchant.definition.weight
      if (roll < 0) {
        return enchant to ThreadLocalRandom.current().nextInt(1, enchant.maxLevel + 1)
      }
    }
    return pool.last() to 1
  }

  private fun style(enchant: DeltaEnchant?): BookStyle = enchant?.rules?.book ?: catalog?.books ?: BookStyle.VANILLA

  private fun base(style: BookStyle, enchant: DeltaEnchant?, level: Int, viewer: Player?): NmsItemStack {
    val spec = style.item
    val stack = if (spec == null || paper == null || keys == null) {
      NmsItemStack(Items.ENCHANTED_BOOK)
    } else {
      val engine = paper.engine()
      val ctx = engine.borrow(0)
      val item = try {
        ctx.prepare(keys.passive)
        viewer?.let { ctx.set(keys.paper.player(), it) }
        enchant?.let { ctx.set(keys.enchant, it) }
        ctx.setNumber(keys.level, level.toDouble())
        spec.build(ctx)
      } finally {
        engine.giveBack(ctx)
      }
      val built = CraftItemStack.unwrap(item)
      if (built.`is`(Items.ENCHANTED_BOOK)) {
        built.copyWithCount(1)
      } else {
        val model = built.get(DataComponents.ITEM_MODEL)
        built.transmuteCopy(Items.ENCHANTED_BOOK, 1).also { book ->
          model?.let { book.set(DataComponents.ITEM_MODEL, it) }
          book.remove(DataComponents.ENCHANTMENTS)
        }
      }
    }
    if (style.stackable) {
      stack.set(DataComponents.MAX_STACK_SIZE, style.maxStack)
    }
    return stack
  }

  companion object {

    val SUCCESS = NamespacedKey("deltaenchants", "success")
    val DESTROY = NamespacedKey("deltaenchants", "destroy")
  }
}
