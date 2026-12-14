package io.github.neoramm.deltaenchants.definition

import net.minecraft.world.entity.EquipmentSlot
import org.bukkit.inventory.EquipmentSlotGroup

/**
 * Equipment slot groups supported by enchantment definitions, bridging configuration keys to
 * Paper's [EquipmentSlotGroup] and NMS [EquipmentSlot] values.
 *
 * @property key configuration identifier
 * @property paper matching Paper equipment slot group
 */
enum class SlotGroup(val key: String, val paper: EquipmentSlotGroup, vararg slots: EquipmentSlot) {
  ANY("any", EquipmentSlotGroup.ANY, *EquipmentSlot.entries.toTypedArray()),
  MAINHAND("mainhand", EquipmentSlotGroup.MAINHAND, EquipmentSlot.MAINHAND),
  OFFHAND("offhand", EquipmentSlotGroup.OFFHAND, EquipmentSlot.OFFHAND),
  HAND("hand", EquipmentSlotGroup.HAND, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND),
  FEET("feet", EquipmentSlotGroup.FEET, EquipmentSlot.FEET),
  LEGS("legs", EquipmentSlotGroup.LEGS, EquipmentSlot.LEGS),
  CHEST("chest", EquipmentSlotGroup.CHEST, EquipmentSlot.CHEST),
  HEAD("head", EquipmentSlotGroup.HEAD, EquipmentSlot.HEAD),
  ARMOR(
    "armor",
    EquipmentSlotGroup.ARMOR,
    EquipmentSlot.FEET,
    EquipmentSlot.LEGS,
    EquipmentSlot.CHEST,
    EquipmentSlot.HEAD,
    EquipmentSlot.BODY
  ),
  BODY("body", EquipmentSlotGroup.BODY, EquipmentSlot.BODY),
  SADDLE("saddle", EquipmentSlotGroup.SADDLE, EquipmentSlot.SADDLE);

  val slots: List<EquipmentSlot> = slots.toList()

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    /** Returns the slot group matching [key] case-sensitively, or `null` if unknown. */
    fun find(key: String): SlotGroup? = entries.firstOrNull { it.key == key }

    fun ordinals(groups: Collection<SlotGroup>): IntArray =
      groups.flatMap { it.slots }.map { it.ordinal }.distinct().sorted().toIntArray()
  }
}
