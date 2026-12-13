package io.github.neoramm.metaenchants.api

import io.github.neoramm.metaenchants.engine.EnchantKeys
import io.github.neoramm.metaenchants.registry.CodeRegistry
import io.github.neoramm.triggerengine.paper.PaperTriggers

/**
 * Public entry point for external plugins to define custom enchantments and register trigger
 * engine extensions programmatically.
 */
object MetaEnchantsApi {

  /**
   * Registers a code-defined enchantment to be included in the Paper enchantment registry.
   *
   * Must be called during plugin bootstrap before the enchantment registry freezes, using an
   * identifier that does not conflict with existing code or file-based enchantments.
   *
   * @param id unique enchantment identifier matching lowercase letters, digits, `-`, or `_`
   * @param build builder configuration block defining metadata, rules, and triggers
   * @throws IllegalStateException if the enchantment registry has already frozen
   * @throws IllegalArgumentException if [id] is invalid or already registered from code
   */
  fun enchantment(id: String, build: EnchantBuilder.() -> Unit) {
    CodeRegistry.add(id, build)
  }

  /**
   * Registers an extension hook invoked when MetaEnchants initializes the trigger engine.
   *
   * @param block callback receiving the shared [PaperTriggers] instance and [EnchantKeys]
   */
  fun extend(block: (PaperTriggers, EnchantKeys) -> Unit) {
    CodeRegistry.extend(block)
  }
}
