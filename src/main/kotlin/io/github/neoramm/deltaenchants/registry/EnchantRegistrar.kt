package io.github.neoramm.deltaenchants.registry

import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.deltaenchants.definition.Definitions
import io.github.neoramm.deltaenchants.definition.EnchantDefinition
import io.github.neoramm.deltaenchants.definition.VanillaOverride
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.papermc.paper.plugin.bootstrap.BootstrapContext
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import io.papermc.paper.registry.RegistryKey
import io.papermc.paper.registry.TypedKey
import io.papermc.paper.registry.data.EnchantmentRegistryEntry
import io.papermc.paper.registry.event.RegistryEvents
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys
import io.papermc.paper.registry.tag.TagKey
import io.papermc.paper.tag.TagEntry
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.enchantments.Enchantment
import org.bukkit.inventory.ItemType

class EnchantRegistrar(
  private val source: () -> Definitions,
  private val vanilla: () -> Map<String, VanillaOverride> = { emptyMap() },
) {

  @Suppress("UnstableApiUsage")
  fun register(context: BootstrapContext) {
    val manager = context.lifecycleManager
    val overrides = vanilla()
    if (overrides.isNotEmpty()) {
      val keys = overrides.keys.mapNotNull { runCatching { Key.key(it) }.getOrNull() }.toSet()
      manager.registerEventHandler(RegistryEvents.ENCHANTMENT.entryAdd().newHandler { event ->
        val change: VanillaOverride = overrides[event.key().key().asString()] ?: return@newHandler
        val builder = event.builder()
        change.name?.let { builder.description(translatableDescription(it)) }
        change.maxLevel?.let { builder.maxLevel(it) }
        change.weight?.let { builder.weight(it) }
        change.anvilCost?.let { builder.anvilCost(it) }
      }.filter { it.key() in keys })
    }
    manager.registerEventHandler(RegistryEvents.ENCHANTMENT.compose()) { event ->
      for (definition in source().enchants.values) {
        event.registry().register(typed(definition)) { builder ->
          builder.description(translatableDescription(definition.coloredName()))
            .supportedItems(event.getOrCreateTag(supportedTag(definition)))
            .primaryItems(definition.primaryItems?.let { event.getOrCreateTag(primaryTag(definition)) })
            .weight(definition.weight)
            .maxLevel(definition.maxLevel)
            .minimumCost(
              EnchantmentRegistryEntry.EnchantmentCost.of(
                definition.minCost.base,
                definition.minCost.perLevel
              )
            )
            .maximumCost(
              EnchantmentRegistryEntry.EnchantmentCost.of(
                definition.maxCost.base,
                definition.maxCost.perLevel
              )
            )
            .anvilCost(definition.anvilCost)
            .activeSlots(definition.slots.map { it.paper })
            .exclusiveWith(event.getOrCreateTag(exclusiveTag(definition)))
        }
      }
    }
    manager.registerEventHandler(LifecycleEvents.TAGS.preFlatten(RegistryKey.ITEM)) { event ->
      val registrar = event.registrar()
      for (definition in source().enchants.values) {
        registrar.setTag(supportedTag(definition), definition.supportedItems.map(::itemEntry))
        definition.primaryItems?.let { registrar.setTag(primaryTag(definition), it.map(::itemEntry)) }
      }
    }
    manager.registerEventHandler(LifecycleEvents.TAGS.preFlatten(RegistryKey.ENCHANTMENT)) { event ->
      val registrar = event.registrar()
      for (definition in source().enchants.values) {
        val self = listOf(TagEntry.valueEntry(typed(definition)))
        registrar.setTag(exclusiveTag(definition), definition.incompatible.map(::enchantEntry))
        for (tag in tags(definition)) {
          registrar.addToTag(tag, self)
        }
        if (definition.treasure) {
          registrar.addToTag(EnchantmentTagKeys.TREASURE, self)
          registrar.addToTag(EnchantmentTagKeys.DOUBLE_TRADE_PRICE, self)
        } else {
          registrar.addToTag(EnchantmentTagKeys.NON_TREASURE, self)
        }
        if (definition.curse) {
          registrar.addToTag(EnchantmentTagKeys.CURSE, self)
        }
        registrar.addToTag(EnchantmentTagKeys.TOOLTIP_ORDER, self)
      }
    }
  }

  companion object {

    private fun translatableDescription(raw: String): Component {
      val rendered = StaticTexts.render(raw)
      val name = PlainTextComponentSerializer.plainText().serialize(rendered)
      return Component.translatable(name).style(rendered.style())
    }

    fun typed(definition: EnchantDefinition): TypedKey<Enchantment> =
      TypedKey.create(RegistryKey.ENCHANTMENT, definition.key)

    internal fun tags(definition: EnchantDefinition): Set<TagKey<Enchantment>> {
      val tags = LinkedHashSet<TagKey<Enchantment>>()
      for (channel in definition.obtain) {
        tags.addAll(channel.tags)
      }
      return tags
    }

    private fun supportedTag(definition: EnchantDefinition): TagKey<ItemType> =
      TagKey.create(RegistryKey.ITEM, Key.key(DefinitionReader.NAMESPACE, "supported/${definition.id}"))

    private fun primaryTag(definition: EnchantDefinition): TagKey<ItemType> =
      TagKey.create(RegistryKey.ITEM, Key.key(DefinitionReader.NAMESPACE, "primary/${definition.id}"))

    private fun exclusiveTag(definition: EnchantDefinition): TagKey<Enchantment> =
      TagKey.create(RegistryKey.ENCHANTMENT, Key.key(DefinitionReader.NAMESPACE, "exclusive_set/${definition.id}"))

    private fun itemEntry(raw: String): TagEntry<ItemType> = if (raw.startsWith("#")) {
      TagEntry.tagEntry(TagKey.create(RegistryKey.ITEM, Key.key(raw.substring(1))), false)
    } else {
      TagEntry.valueEntry(TypedKey.create(RegistryKey.ITEM, Key.key(raw)), false)
    }

    private fun enchantEntry(raw: String): TagEntry<Enchantment> = if (raw.startsWith("#")) {
      TagEntry.tagEntry(TagKey.create(RegistryKey.ENCHANTMENT, Key.key(raw.substring(1))), false)
    } else {
      TagEntry.valueEntry(TypedKey.create(RegistryKey.ENCHANTMENT, Key.key(raw)), false)
    }
  }
}
