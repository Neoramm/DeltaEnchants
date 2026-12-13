package io.github.neoramm.metaenchants.enchant

import io.github.neoramm.metaenchants.definition.Descriptions
import io.github.neoramm.metaenchants.definition.EnchantType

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
