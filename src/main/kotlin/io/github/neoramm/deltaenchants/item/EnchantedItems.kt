package io.github.neoramm.deltaenchants.item

import com.google.common.collect.MapMaker
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.ItemEnchantments
import org.bukkit.craftbukkit.inventory.CraftItemStack
import java.util.*
import java.util.concurrent.ConcurrentMap
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment
import org.bukkit.inventory.ItemStack as BukkitItemStack

class EnchantedItems(private val catalog: EnchantCatalog) {

  private val cache: ConcurrentMap<ItemStack, EnchantedItem> = MapMaker().weakKeys().makeMap()
  private val snapshots: ConcurrentMap<ItemEnchantments, EnchantedItem.Snapshot> = MapMaker().weakKeys().makeMap()

  val tracked: Int
    get() = cache.size

  fun active(stack: ItemStack): EnchantedItem? {
    if (stack.isEmpty) {
      return null
    }
    val component = stack.get(DataComponents.ENCHANTMENTS) ?: return null
    if (component.isEmpty) {
      return null
    }
    val cached = cache[stack]
    if (cached != null && cached.snapshot.source === component) {
      return cached
    }
    return track(stack, component, cached)
  }

  fun active(stack: BukkitItemStack?): EnchantedItem? = stack?.let { active(CraftItemStack.unwrap(it)) }

  fun level(stack: ItemStack, enchant: DeltaEnchant): Int = active(stack)?.level(enchant) ?: 0

  fun add(stack: ItemStack, enchant: DeltaEnchant, level: Int): Boolean = set(stack, enchant.holder, level)

  fun remove(stack: ItemStack, enchant: DeltaEnchant): Boolean = set(stack, enchant.holder, 0)

  fun set(stack: ItemStack, holder: Holder<NmsEnchantment>, level: Int): Boolean {
    if (stack.isEmpty) {
      return false
    }
    val updated = EnchantmentHelper.updateEnchantments(stack, { it.set(holder, level) }, true)
    if (stack.has(DataComponents.STORED_ENCHANTMENTS)) {
      return true
    }
    val enchant = catalog.find(holder.value())
    val cached = cache[stack]
    val before = if (cached != null && enchant != null) cached.level(enchant) else 0
    val current = when {
      cached == null -> if (enchant != null && level > 0) track(stack, updated, null) else null
      enchant == null -> cached.also { it.snapshot = it.snapshot.with(updated) }
      else -> cached.also { it.snapshot = it.snapshot.with(updated, enchant.index, level) }
    }
    if (enchant != null) {
      if (level <= 0) {
        release(stack, enchant)
      } else if (before <= 0 && current != null) {
        assign(stack, current, enchant)
      }
    }
    return true
  }

  fun instance(item: EnchantedItem, enchant: DeltaEnchant, create: Boolean): UUID? {
    val stack = item.item ?: return null
    val known = instances(item, stack)
    val id = known.ids.getOrNull(enchant.index)
    if (id != null || !create || item.level(enchant) <= 0) {
      return id
    }
    return assign(stack, item, enchant)
  }

  fun instances(stack: ItemStack): Map<DeltaEnchant, UUID> {
    val item = active(stack) ?: return emptyMap()
    val known = instances(item, stack)
    val result = LinkedHashMap<DeltaEnchant, UUID>()
    for (enchant in catalog.enchants) {
      known.ids.getOrNull(enchant.index)?.let { result[enchant] = it }
    }
    return result
  }

  private fun instances(item: EnchantedItem, stack: ItemStack): EnchantedItem.Instances {
    val data = stack.get(DataComponents.CUSTOM_DATA)
    val cached = item.instances
    if (cached != null && cached.source === data) {
      return cached
    }
    val ids = arrayOfNulls<UUID>(catalog.size)
    if (data != null && data.contains(INSTANCES)) {
      val tag = data.unsafe.getCompoundOrEmpty(INSTANCES)
      for (enchant in catalog.enchants) {
        tag.getString(enchant.id)
          .ifPresent { raw -> ids[enchant.index] = runCatching { UUID.fromString(raw) }.getOrNull() }
      }
    }
    return EnchantedItem.Instances(data, ids).also { item.instances = it }
  }

  private fun assign(stack: ItemStack, item: EnchantedItem, enchant: DeltaEnchant): UUID {
    val id = UUID.randomUUID()
    CustomData.update(DataComponents.CUSTOM_DATA, stack) { tag ->
      val inner = tag.getCompoundOrEmpty(INSTANCES)
      inner.putString(enchant.id, id.toString())
      tag.put(INSTANCES, inner)
    }
    item.instances = null
    return id
  }

  private fun release(stack: ItemStack, enchant: DeltaEnchant) {
    val data = stack.get(DataComponents.CUSTOM_DATA) ?: return
    if (!data.contains(INSTANCES) || !data.unsafe.getCompoundOrEmpty(INSTANCES).contains(enchant.id)) {
      return
    }
    CustomData.update(DataComponents.CUSTOM_DATA, stack) { tag ->
      val inner = tag.getCompoundOrEmpty(INSTANCES)
      inner.remove(enchant.id)
      if (inner.isEmpty) {
        tag.remove(INSTANCES)
      } else {
        tag.put(INSTANCES, inner)
      }
    }
    cache[stack]?.instances = null
  }

  fun forget(stack: ItemStack) {
    cache.remove(stack)
  }

  companion object {

    const val INSTANCES = "deltaenchants:instances"
  }

  private fun track(stack: ItemStack, component: ItemEnchantments, previous: EnchantedItem?): EnchantedItem {
    val snapshot = snapshot(component)
    if (previous != null) {
      previous.snapshot = snapshot
      return previous
    }
    val item = EnchantedItem(stack, snapshot)
    cache[stack] = item
    return item
  }

  private fun snapshot(component: ItemEnchantments): EnchantedItem.Snapshot {
    val shared = snapshots[component]
    if (shared != null && shared.levels.size == catalog.size) {
      return shared
    }
    val levels = IntArray(catalog.size)
    var owned = 0
    for (entry in component.entrySet()) {
      val enchant = catalog.find(entry.key.value()) ?: continue
      levels[enchant.index] = entry.intValue
      owned++
    }
    return EnchantedItem.Snapshot(component, levels, owned).also { snapshots[component] = it }
  }
}
