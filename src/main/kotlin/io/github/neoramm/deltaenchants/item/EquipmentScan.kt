package io.github.neoramm.deltaenchants.item

import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import net.minecraft.world.entity.EquipmentSlot
import org.bukkit.craftbukkit.entity.CraftLivingEntity
import org.bukkit.entity.LivingEntity

class EquipmentScan {

  private val items = arrayOfNulls<EnchantedItem>(SLOTS.size)

  private var empty = true

  var source: EnchantedItem? = null
    private set

  fun fill(entity: LivingEntity, cache: EnchantedItems) {
    val handle = (entity as CraftLivingEntity).handle
    var found = false
    for (slot in SLOTS) {
      val item = cache.active(handle.getItemBySlot(slot))
      items[slot.ordinal] = item
      found = found || item != null
    }
    empty = !found
  }

  fun level(enchant: DeltaEnchant): Int {
    if (empty) {
      source = null
      return 0
    }
    val slots = enchant.slots
    var result = 0
    var best: EnchantedItem? = null
    for (i in slots.indices) {
      val item = items[slots[i]] ?: continue
      val level = item.level(enchant)
      if (level <= 0) {
        continue
      }
      if (enchant.summed) {
        result += level
        if (best == null) {
          best = item
        }
      } else if (level > result) {
        result = level
        best = item
      }
    }
    source = best
    return result
  }

  companion object {

    val SLOTS: Array<EquipmentSlot> = EquipmentSlot.entries.toTypedArray()
  }
}
