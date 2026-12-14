package io.github.neoramm.deltaenchants.enchant

import io.github.neoramm.deltaenchants.definition.Descriptions
import io.github.neoramm.deltaenchants.definition.EnchantType

/**
 * What vanilla.yml adds to a vanilla enchantment without a restart:
 * description, type, grindstone rule and the "applies to" text.
 */
data class VanillaInfo(
  val descriptions: Descriptions,
  val type: EnchantType,
  val removable: Boolean,
  val appliesTo: String
)
