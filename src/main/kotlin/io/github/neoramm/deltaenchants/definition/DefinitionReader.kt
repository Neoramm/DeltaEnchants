package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import net.kyori.adventure.key.Key
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension

class DefinitionReader(private val folder: Path, private val diagnostics: Diagnostics) {

  fun read(): Definitions = read(enchantFiles(), rarities())

  fun read(files: List<Path>, rarities: Map<String, Rarity>): Definitions {
    val enchants = LinkedHashMap<String, EnchantDefinition>()
    val nodes = LinkedHashMap<String, ConfigNode>()
    for (file in files) {
      val id = file.nameWithoutExtension.lowercase(Locale.ROOT)
      if (!ID.matches(id)) {
        diagnostics.error(
          SourcePosition.of(file.name, id, -1), "'$id' is not a valid enchantment identifier",
          "Rename the file using lowercase letters, numbers, '-' or '_'"
        )
        continue
      }
      val root = YamlConfigNode.load(file, diagnostics) ?: continue
      nodes[id] = root
      enchant(id, root, rarities)?.let { enchants[id] = it }
    }
    return Definitions(rarities, enchants, nodes)
  }

  fun enchantFiles(): List<Path> {
    val directory = folder.resolve(ENCHANTS)
    return try {
      Files.createDirectories(directory)
      Files.list(directory).use { stream -> stream.filter { it.extension == "yml" }.sorted().toList() }
    } catch (error: IOException) {
      diagnostics.error(SourcePosition.of(ENCHANTS, "", -1), "could not read the enchantments folder: ${error.message}")
      emptyList()
    }
  }

  fun rarities(): Map<String, Rarity> {
    val file = folder.resolve(RARITIES)
    val root = if (Files.exists(file)) YamlConfigNode.load(file, diagnostics) else null
    val section = root?.get("rarities")
    if (section == null || !section.isMap) {
      diagnostics.warning(SourcePosition.of(RARITIES, "rarities", -1), "no rarities defined; using only 'common'")
      return mapOf(FALLBACK.id to FALLBACK)
    }
    val result = LinkedHashMap<String, Rarity>()
    section.keys().forEachIndexed { order, id ->
      rarity(id.lowercase(Locale.ROOT), section.get(id)!!, order)?.let {
        result[it.id] = it
      }
    }
    return result.ifEmpty { mapOf(FALLBACK.id to FALLBACK) }
  }

  private fun rarity(id: String, node: ConfigNode, order: Int): Rarity? {
    if (!node.isMap) {
      diagnostics.error(node.position(), "rarity '$id' must be a section with name, color and weight")
      return null
    }
    val fields = Fields(node, diagnostics)
    fields.keys(RARITY_KEYS, "a rarity")
    val rarity = Rarity(
      id = id,
      name = fields.string("name", id.replaceFirstChar { it.titlecase(Locale.ROOT) }),
      color = fields.string("color", "<gray>"),
      weight = fields.int("weight", 10, 1..1024),
      anvilCost = fields.int("anvil-cost", 1, 0..255),
      minCost = fields.cost("min-cost", EnchantCost(1, 10)),
      maxCost = fields.cost("max-cost", EnchantCost(21, 10)),
      obtain = channels(fields, "obtain", Channel.entries.toSet()),
      treasure = fields.bool("treasure", false),
      order = order,
    )
    return rarity.takeIf { fields.valid }
  }

  fun enchant(id: String, root: ConfigNode, rarities: Map<String, Rarity>): EnchantDefinition? {
    if (!root.isMap) {
      diagnostics.error(root.position(), "enchantment '$id' must have name, max-level, supported-items and triggers")
      return null
    }
    val fields = Fields(root, diagnostics)
    fields.keys(ENCHANT_KEYS, "an enchantment")
    val rarityId = fields.string("rarity", rarities.keys.first()).trim().lowercase(Locale.ROOT)
    val rarity = rarities[rarityId] ?: run {
      fields.fail(
        root.get("rarity"),
        "rarity '$rarityId' does not exist",
        Suggestions.hintOrList(rarityId, rarities.keys)
      )
      rarities.values.first()
    }
    val supported = fields.strings("supported-items") ?: run {
      fields.fail(
        root,
        "missing 'supported-items' in '$id'",
        "For example supported-items: [\"#minecraft:enchantable/sharp_weapon\"]"
      )
      emptyList()
    }
    supported.forEach { itemReference(fields, root.get("supported-items"), it) }
    val primary = fields.strings("primary-items")
    primary?.forEach { itemReference(fields, root.get("primary-items"), it) }
    val incompatible = fields.strings("incompatible").orEmpty()
    incompatible.forEach { enchantReference(fields, root.get("incompatible"), it) }
    val slots = fields.strings("slots")?.mapNotNull { raw ->
      SlotGroup.find(raw.lowercase(Locale.ROOT)) ?: run {
        fields.fail(root.get("slots"), "'$raw' is not a valid slot", Suggestions.hintOrList(raw, SlotGroup.KEYS))
        null
      }
    } ?: listOf(SlotGroup.MAINHAND)
    val obtain = channels(fields, "obtain", rarity.obtain)
    val treasure = fields.bool("treasure", rarity.treasure)
    if (treasure && Channel.ENCHANTING_TABLE in obtain) {
      fields.warn(root.get("treasure"), "a treasure enchantment does not appear on the enchanting table")
    }
    val definition = EnchantDefinition(
      id = id,
      key = Key.key(NAMESPACE, id),
      name = fields.string("name", id.replaceFirstChar { it.titlecase(Locale.ROOT) }),
      rarity = rarity,
      maxLevel = fields.int("max-level", 1, 1..255),
      weight = fields.int("weight", rarity.weight, 1..1024),
      anvilCost = fields.int("anvil-cost", rarity.anvilCost, 0..255),
      minCost = fields.cost("min-cost", rarity.minCost),
      maxCost = fields.cost("max-cost", rarity.maxCost),
      supportedItems = supported,
      primaryItems = primary,
      slots = slots.ifEmpty { listOf(SlotGroup.MAINHAND) },
      incompatible = incompatible.map { if (it.startsWith("#") || ':' in it) it else "$NAMESPACE:$it" },
      obtain = if (treasure) obtain - Channel.ENCHANTING_TABLE else obtain,
      treasure = treasure,
      curse = fields.bool("curse", false),
      stack = fields.choice("stack", StackMode.HIGHEST, StackMode.KEYS, StackMode::find),
    )
    return definition.takeIf { fields.valid }
  }

  private fun channels(fields: Fields, key: String, defaults: Set<Channel>): Set<Channel> {
    val node = fields.child(key) ?: return defaults
    if (!node.isMap) {
      fields.fail(node, "'$key' must be a section like {enchanting-table: true, villagers: false}")
      return defaults
    }
    val nested = Fields(node, fields.diagnostics)
    nested.keys(OBTAIN_KEYS, "'$key'")
    val result = Channel.entries.filter { nested.chance(it.key, if (it in defaults) 100.0 else 0.0) > 0 }.toMutableSet()
    if (!nested.valid) {
      fields.invalidate()
    }
    return result
  }

  private fun itemReference(fields: Fields, at: ConfigNode?, raw: String) {
    if (!REFERENCE.matches(raw.removePrefix("#"))) {
      fields.fail(
        at,
        "'$raw' is not a valid item or tag",
        "Use ids like minecraft:diamond_sword or tags like #minecraft:enchantable/sharp_weapon"
      )
    }
  }

  private fun enchantReference(fields: Fields, at: ConfigNode?, raw: String) {
    if (!REFERENCE.matches(raw.removePrefix("#"))) {
      fields.fail(
        at,
        "'$raw' is not a valid enchantment or tag",
        "Use ids like minecraft:sharpness, vampirism or #minecraft:exclusive_set/damage"
      )
    }
  }

  companion object {

    const val NAMESPACE = "deltaenchants"
    const val ENCHANTS = "enchants"
    const val RARITIES = "rarities.yml"

    val ID = Regex("[a-z0-9_-]+")
    val REFERENCE = Regex("([a-z0-9_.-]+:)?[a-z0-9_./-]+")
    val OBTAIN_KEYS = Channel.KEYS
    val ENCHANT_KEYS = listOf(
      "name", "description", "rarity", "max-level", "weight", "anvil-cost", "min-cost", "max-cost",
      "supported-items", "primary-items", "slots", "incompatible", "obtain", "treasure", "curse", "stack",
      "display-item", "activation", "placeholders", "triggers", "type", "requires", "replaces", "drag-and-drop",
      "price", "removable", "disabled-worlds", "soulbound", "minimum-table-level", "book", "applies-to",
    )
    val RARITY_KEYS = listOf(
      "name", "color", "weight", "anvil-cost", "min-cost", "max-cost", "obtain", "treasure", "book",
      "minimum-table-level"
    )
    val FALLBACK = Rarity(
      "common",
      "Common",
      "<white>",
      10,
      1,
      EnchantCost(1, 10),
      EnchantCost(21, 10),
      Channel.entries.toSet(),
      false,
      0
    )
  }
}
