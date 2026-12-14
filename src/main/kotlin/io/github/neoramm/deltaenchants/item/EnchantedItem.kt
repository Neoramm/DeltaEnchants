package io.github.neoramm.deltaenchants.item

import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.enchantment.ItemEnchantments
import java.lang.ref.WeakReference
import java.util.*

class EnchantedItem internal constructor(stack: ItemStack, snapshot: Snapshot) {

  private val handle = WeakReference(stack)

  @Volatile
  internal var snapshot: Snapshot = snapshot

  @Volatile
  internal var instances: Instances? = null

  val item: ItemStack?
    get() = handle.get()

  val count: Int
    get() = snapshot.owned

  fun level(enchant: DeltaEnchant): Int {
    val levels = snapshot.levels
    val index = enchant.index
    return if (index < levels.size) levels[index] else 0
  }

  fun enchants(catalog: EnchantCatalog): Map<DeltaEnchant, Int> {
    val levels = snapshot.levels
    val result = LinkedHashMap<DeltaEnchant, Int>()
    for (enchant in catalog.enchants) {
      if (enchant.index < levels.size && levels[enchant.index] > 0) {
        result[enchant] = levels[enchant.index]
      }
    }
    return result
  }

  internal class Instances(val source: CustomData?, val ids: Array<UUID?>)

  internal class Snapshot(val source: ItemEnchantments, val levels: IntArray, val owned: Int) {

    fun with(source: ItemEnchantments, index: Int, level: Int): Snapshot {
      val next = levels.copyOf()
      val before = next[index]
      next[index] = level.coerceAtLeast(0)
      val owned = owned + (if (level > 0) 1 else 0) - (if (before > 0) 1 else 0)
      return Snapshot(source, next, owned)
    }

    fun with(source: ItemEnchantments): Snapshot = Snapshot(source, levels, owned)
  }
}
