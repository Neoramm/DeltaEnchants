package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.definition.EnchantDefinition
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.papermc.paper.registry.RegistryAccess
import io.papermc.paper.registry.RegistryKey
import io.papermc.paper.registry.tag.TagKey
import net.kyori.adventure.key.Key
import org.bukkit.Keyed
import org.bukkit.Registry

object ReferenceCheck {

  fun check(definition: EnchantDefinition, root: ConfigNode, diagnostics: Diagnostics) {
    val access = RegistryAccess.registryAccess()
    val items = access.getRegistry(RegistryKey.ITEM)
    val enchants = access.getRegistry(RegistryKey.ENCHANTMENT)
    val supported = definition.supportedItems.filterNot { exists(items, RegistryKey.ITEM, it) }
    val primary = definition.primaryItems.orEmpty().filterNot { exists(items, RegistryKey.ITEM, it) }
    val incompatible = definition.incompatible.filterNot { exists(enchants, RegistryKey.ENCHANTMENT, it) }
    if (supported.isNotEmpty()) {
      diagnostics.warning(
        (root.get("supported-items") ?: root).position(),
        "do not exist and are ignored: ${supported.joinToString(", ")}; if none remain, no item will accept '${definition.id}'"
      )
    }
    if (primary.isNotEmpty()) {
      diagnostics.warning(
        (root.get("primary-items") ?: root).position(),
        "do not exist and are ignored: ${primary.joinToString(", ")}"
      )
    }
    if (incompatible.isNotEmpty()) {
      diagnostics.warning(
        (root.get("incompatible") ?: root).position(),
        "do not exist and are ignored: ${incompatible.joinToString(", ")}"
      )
    }
  }

  private fun <T : Keyed> exists(registry: Registry<T>, key: RegistryKey<T>, raw: String): Boolean = try {
    if (raw.startsWith("#")) registry.hasTag(TagKey.create(key, Key.key(raw.substring(1)))) else registry.get(
      Key.key(
        raw
      )
    ) != null
  } catch (_: IllegalArgumentException) {
    false
  }
}
