package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.definition.*
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

class RulesReader(
  private val paper: PaperTriggers,
  private val keys: EnchantKeys,
  private val folder: Path,
  private val diagnostics: Diagnostics,
) {

  class RarityExtras(val book: BookLayer, val chances: Map<Source, Double>, val minTableLevel: Int)

  val types: Map<String, EnchantType> = TypeReader(folder, diagnostics).read()
  val books: BookStyle = globalBooks()
  private val rarities: Map<String, RarityExtras> = rarityExtras()

  fun read(definition: EnchantDefinition, root: ConfigNode, holder: TriggerHolder): EnchantRules {
    val fields = Fields(root, diagnostics)
    val typeId = fields.string("type", types.keys.first()).trim().lowercase(Locale.ROOT)
    val type = types[typeId] ?: run {
      fields.fail(root.get("type"), "type '$typeId' does not exist", Suggestions.hintOrList(typeId, types.keys))
      types.values.first()
    }
    val rarity = rarities[definition.rarity.id] ?: RarityExtras(BookLayer.EMPTY, emptyMap(), 0)
    val chances = LinkedHashMap(rarity.chances)
    chances.putAll(chances(root.get("obtain")))
    if (Source.FISHING !in chances && Source.LOOT in chances) {
      chances[Source.FISHING] = chances.getValue(Source.LOOT)
    }
    return EnchantRules(
      type = type,
      requires = requires(root.get("requires")),
      replaces = fields.strings("replaces").orEmpty().map(::enchantKey),
      dragAndDrop = fields.bool("drag-and-drop", true),
      price = price(root.get("price")),
      removable = fields.bool("removable", type.grindstone),
      disabledWorlds = fields.strings("disabled-worlds").orEmpty().toSet(),
      soulbound = soulbound(root.get("soulbound")),
      chances = chances,
      minTableLevel = fields.int("minimum-table-level", rarity.minTableLevel, 0..255),
      book = layer(root.get("book"), "${definition.id}.book", holder).over(rarity.book.over(books)),
      appliesTo = fields.string("applies-to", appliesTo(definition.supportedItems)),
    )
  }

  fun layer(node: ConfigNode?, name: String, holder: TriggerHolder): BookLayer {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return BookLayer.EMPTY
    }
    if (!node.isMap) {
      diagnostics.error(
        node.position(),
        "'book' must be a section with item, stackable, max-stack, success and destroy"
      )
      return BookLayer.EMPTY
    }
    val fields = Fields(node, diagnostics)
    fields.keys(BOOK_KEYS, "'book'")
    return BookLayer(
      item = fields.child("item")?.let { item(it, name, holder) },
      stackable = if (fields.present("stackable")) fields.bool("stackable", false) else null,
      maxStack = if (fields.present("max-stack")) fields.int("max-stack", 64, 1..99) else null,
      success = fields.rate("success"),
      destroy = fields.rate("destroy"),
    )
  }

  private fun item(node: ConfigNode, name: String, holder: TriggerHolder): ItemSpec? =
    ItemSpecs(paper, keys).parse(node, name, diagnostics, holder)

  private fun globalBooks(): BookStyle {
    val file = folder.resolve("config.yml")
    val root = if (Files.exists(file)) YamlConfigNode.load(file, diagnostics) else null
    return layer(root?.get("books"), "books", BookHolder("books", keys)).over(BookStyle.VANILLA)
  }

  private fun rarityExtras(): Map<String, RarityExtras> {
    val file = folder.resolve(DefinitionReader.RARITIES)
    val section = (if (Files.exists(file)) YamlConfigNode.load(file, diagnostics) else null)?.get("rarities")
    if (section == null || !section.isMap) {
      return emptyMap()
    }
    val result = HashMap<String, RarityExtras>()
    for (id in section.keys()) {
      val node = section.get(id) ?: continue
      if (!node.isMap) {
        continue
      }
      val key = id.lowercase(Locale.ROOT)
      val fields = Fields(node, diagnostics)
      result[key] = RarityExtras(
        book = layer(node.get("book"), "rarities.$key.book", BookHolder("rarity:$key", keys)),
        chances = chances(node.get("obtain")),
        minTableLevel = fields.int("minimum-table-level", 0, 0..255),
      )
    }
    return result
  }

  private fun chances(node: ConfigNode?): Map<Source, Double> {
    if (node == null || !node.isMap) {
      return emptyMap()
    }
    val fields = Fields(node, diagnostics)
    val result = LinkedHashMap<Source, Double>()
    for (source in Source.entries) {
      if (fields.present(source.key)) {
        result[source] = fields.chance(source.key, 100.0)
      }
    }
    return result
  }

  private fun requires(node: ConfigNode?): Map<String, Int> {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return emptyMap()
    }
    val result = LinkedHashMap<String, Int>()
    when {
      node.isScalar -> result[enchantKey(node.text().orEmpty().trim())] = 1
      node.isList -> node.elements().filter { it.isScalar }
        .forEach { result[enchantKey(it.text().orEmpty().trim())] = 1 }

      node.isMap -> {
        val fields = Fields(node, diagnostics)
        for (key in node.keys()) {
          result[enchantKey(key.trim())] = fields.int(key, 1, 1..255)
        }
      }
    }
    return result
  }

  private fun price(node: ConfigNode?): ApplyPrice = Prices.read(node, diagnostics)

  private fun soulbound(node: ConfigNode?): Soulbound {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return Soulbound.OFF
    }
    if (node.isScalar) {
      val enabled = node.text().orEmpty().trim().lowercase(Locale.ROOT) in TRUE_WORDS
      return Soulbound(enabled, 100.0, SoulboundCost.NONE)
    }
    if (!node.isMap) {
      diagnostics.error(node.position(), "'soulbound' must be true, false or a section like {chance: 50, cost: level}")
      return Soulbound.OFF
    }
    val fields = Fields(node, diagnostics)
    fields.keys(SOULBOUND_KEYS, "'soulbound'")
    return Soulbound(
      enabled = fields.bool("enabled", true),
      chance = fields.chance("chance", 100.0),
      cost = fields.choice("cost", SoulboundCost.NONE, SoulboundCost.KEYS, SoulboundCost::find),
    )
  }

  companion object {

    val BOOK_KEYS = listOf("item", "stackable", "max-stack", "success", "destroy")
    val SOULBOUND_KEYS = listOf("enabled", "chance", "cost")
    private val TRUE_WORDS = setOf("true", "yes", "si", "sí", "on")

    fun enchantKey(raw: String): String {
      val lower = raw.lowercase(Locale.ROOT)
      return if (':' in lower) lower else "${DefinitionReader.NAMESPACE}:$lower"
    }

    fun appliesTo(references: List<String>): String = references.joinToString(", ") { reference ->
      reference.removePrefix("#").substringAfter(':').substringAfterLast('/').replace('_', ' ')
        .split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.ROOT) } }
    }
  }
}
