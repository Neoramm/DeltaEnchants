package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.paper.item.ItemSpec
import org.bukkit.Material
import java.util.concurrent.ThreadLocalRandom

/**
 * Category from types.yml grouping enchantments for the limit per item,
 * the grindstone rule, the tooltip order and the enchanting table level bias.
 */
data class EnchantType(
  val id: String,
  val name: String,
  val limit: Int,
  val grindstone: Boolean,
  val highLevelBias: Double,
  val order: Int,
)

/**
 * Price paid when a book is applied by dragging it onto an item,
 * optionally multiplied by the level of the book.
 */
data class ApplyPrice(
  val money: Double,
  val levels: Int,
  val items: Map<Material, Int>,
  val perLevel: Boolean,
  val exp: Int = 0
) {

  /**
   * True when applying the book costs nothing, so no
   * balance, level or inventory check is needed.
   */
  fun free(): Boolean = money <= 0 && levels <= 0 && exp <= 0 && items.isEmpty()

  /**
   * The same price multiplied by a factor, like the level of a book
   * when the price is per level.
   */
  fun times(factor: Int): ApplyPrice = ApplyPrice(
    money * factor, levels * factor, items.mapValues { it.value * factor }, false,
    exp * factor
  )

  /**
   * The sum of two prices, to charge several books or offers at once.
   */
  operator fun plus(other: ApplyPrice): ApplyPrice {
    val merged = LinkedHashMap(items)
    other.items.forEach { (material, amount) -> merged.merge(material, amount, Int::plus) }
    return ApplyPrice(money + other.money, levels + other.levels, merged, false, exp + other.exp)
  }

  companion object {

    val FREE = ApplyPrice(0.0, 0, emptyMap(), false)
  }
}

/**
 * What happens to the enchantment when the item is kept on death:
 * nothing, one level less, or the enchantment is removed.
 */
enum class SoulboundCost(val key: String) {
  NONE("none"),
  LEVEL("level"),
  ALL("all");

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    fun find(key: String): SoulboundCost? = entries.firstOrNull { it.key == key }
  }
}

/**
 * Keeps the item in the inventory when the player dies,
 * with a chance and a cost on the enchantment.
 */
data class Soulbound(val enabled: Boolean, val chance: Double, val cost: SoulboundCost) {

  companion object {

    val OFF = Soulbound(false, 100.0, SoulboundCost.NONE)
  }
}

/**
 * Places that roll enchantments and can drop a DeltaEnchants enchantment
 * by chance after the vanilla roll.
 */
enum class Source(val key: String) {
  ENCHANTING_TABLE("enchanting-table"),
  VILLAGERS("villagers"),
  LOOT("loot"),
  FISHING("fishing"),
  MOB_EQUIPMENT("mob-equipment"),
  TRADED_EQUIPMENT("traded-equipment");

  companion object {

    fun find(key: String): Source? = entries.firstOrNull { it.key == key }
  }
}

/**
 * Percentage range rolled once when a book is created,
 * like 60-100 for the success rate.
 */
data class Rate(val min: Int, val max: Int) {

  /**
   * Picks a value inside the range, both ends included,
   * so every book of the same enchantment can differ.
   */
  fun roll(): Int = if (min >= max) min else ThreadLocalRandom.current().nextInt(min, max + 1)

  override fun toString(): String = if (min == max) "$min" else "$min-$max"

  companion object {

    val ALWAYS = Rate(100, 100)
    val NEVER = Rate(0, 0)
  }
}

/**
 * One level of book settings from config.yml, rarities.yml or an enchantment;
 * null fields fall back to the level below.
 */
data class BookLayer(
  val item: ItemSpec?,
  val stackable: Boolean?,
  val maxStack: Int?,
  val success: Rate?,
  val destroy: Rate?,
) {

  /**
   * Combines this layer over a base one, keeping each
   * field of the base this layer does not set.
   */
  fun over(base: BookStyle): BookStyle = BookStyle(
    item = item ?: base.item,
    stackable = stackable ?: base.stackable,
    maxStack = maxStack ?: base.maxStack,
    success = success ?: base.success,
    destroy = destroy ?: base.destroy,
  )

  companion object {

    val EMPTY = BookLayer(null, null, null, null, null)
  }
}

/**
 * Final look and behaviour of the books of an enchantment: the item that
 * shows, whether they stack and the success and destroy rates rolled on them.
 */
data class BookStyle(
  val item: ItemSpec?,
  val stackable: Boolean,
  val maxStack: Int,
  val success: Rate,
  val destroy: Rate,
) {

  /**
   * Number of books that fit in one slot: 1 for books
   * that do not stack, otherwise the configured size.
   */
  fun stackSize(): Int = if (stackable) maxStack else 1

  companion object {

    val VANILLA = BookStyle(null, false, 64, Rate.ALWAYS, Rate.NEVER)
  }
}

/**
 * Rules of an enchantment that reload without a restart: requirements,
 * limits, books, prices, worlds and obtain chances.
 */
data class EnchantRules(
  val type: EnchantType,
  val requires: Map<String, Int>,
  val replaces: List<String>,
  val dragAndDrop: Boolean,
  val price: ApplyPrice,
  val removable: Boolean,
  val disabledWorlds: Set<String>,
  val soulbound: Soulbound,
  val chances: Map<Source, Double>,
  val minTableLevel: Int,
  val book: BookStyle,
  val appliesTo: String,
) {

  /**
   * Chance from 0 to 100 that the enchantment is kept when
   * it is rolled by the given source.
   */
  fun chance(source: Source): Double = chances[source] ?: 100.0

  companion object {

    fun defaults(type: EnchantType, appliesTo: String = ""): EnchantRules = EnchantRules(
      type, emptyMap(), emptyList(), true, ApplyPrice.FREE, true, emptySet(), Soulbound.OFF, emptyMap(), 0,
      BookStyle.VANILLA, appliesTo,
    )
  }
}
