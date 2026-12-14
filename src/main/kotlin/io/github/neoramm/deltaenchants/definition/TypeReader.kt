package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

class TypeReader(private val folder: Path, private val diagnostics: Diagnostics) {

  fun read(): Map<String, EnchantType> {
    val file = folder.resolve(FILE)
    if (Files.notExists(file)) {
      return mapOf(FALLBACK.id to FALLBACK)
    }
    val root = YamlConfigNode.load(file, diagnostics) ?: return mapOf(FALLBACK.id to FALLBACK)
    val section = root.get("types")
    if (section == null || !section.isMap) {
      diagnostics.warning(SourcePosition.of(FILE, "types", -1), "no types defined; using only 'normal'")
      return mapOf(FALLBACK.id to FALLBACK)
    }
    val result = LinkedHashMap<String, EnchantType>()
    section.keys().forEachIndexed { order, id ->
      type(id.lowercase(Locale.ROOT), section.get(id)!!, order)?.let { result[it.id] = it }
    }
    return result.ifEmpty { mapOf(FALLBACK.id to FALLBACK) }
  }

  private fun type(id: String, node: ConfigNode, order: Int): EnchantType? {
    if (!node.isMap) {
      diagnostics.error(node.position(), "type '$id' must be a section with name and limit")
      return null
    }
    val fields = Fields(node, diagnostics)
    fields.keys(KEYS, "a type")
    val type = EnchantType(
      id = id,
      name = fields.string("name", id.replaceFirstChar { it.titlecase(Locale.ROOT) }),
      limit = fields.int("limit", 0, 0..255),
      grindstone = fields.bool("grindstone", true),
      highLevelBias = fields.double("high-level-bias", 0.0, 0.0, 1.0),
      order = order,
    )
    return type.takeIf { fields.valid }
  }

  companion object {

    const val FILE = "types.yml"
    val KEYS = listOf("name", "limit", "grindstone", "high-level-bias")
    val FALLBACK = EnchantType("normal", "Normal", 0, true, 0.0, 0)
  }
}
