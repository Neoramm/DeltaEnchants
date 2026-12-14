package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.item.EnchantedItem
import io.github.neoramm.deltaenchants.item.EquipmentScan
import io.github.neoramm.triggerengine.core.api.ContextKey
import io.github.neoramm.triggerengine.core.api.NumberKey
import io.github.neoramm.triggerengine.core.api.ScratchKey
import io.github.neoramm.triggerengine.core.api.TriggerType
import io.github.neoramm.triggerengine.paper.context.PaperKeys

/**
 * Enchantment-specific trigger keys and types, plus the
 * Paper keys used by their elements and holders.
 */
data class EnchantKeys(
  val paper: PaperKeys,
  val enchant: ContextKey<DeltaEnchant>,
  val enchantedItem: ContextKey<EnchantedItem>,
  val weapon: ContextKey<EnchantedItem>,
  val level: NumberKey,
  val scanned: NumberKey,
  val scan: ScratchKey<EquipmentScan>,
  val defend: TriggerType,
  val damaged: TriggerType,
  val bowHit: TriggerType,
  val shoot: TriggerType,
  val passive: TriggerType,
  val locks: EnchantLocks = EnchantLocks(),
)
