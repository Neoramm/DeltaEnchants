package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

/**
 * Registry data changed on a vanilla enchantment from vanilla.yml;
 * null fields keep the vanilla value. Applies on restart.
 */
data class VanillaOverride(
  val key: String,
  val name: String?,
  val maxLevel: Int?,
  val weight: Int?,
  val anvilCost: Int?
)

class VanillaReader(private val folder: Path, private val diagnostics: Diagnostics) {

  fun nodes(): Map<String, ConfigNode> {
    val file = folder.resolve(FILE)
    if (Files.notExists(file)) {
      return emptyMap()
    }
    val section = YamlConfigNode.load(file, diagnostics)?.get("enchantments") ?: return emptyMap()
    if (!section.isMap) {
      diagnostics.error(section.position(), "'enchantments' must be a section with one entry per vanilla enchantment")
      return emptyMap()
    }
    val result = LinkedHashMap<String, ConfigNode>()
    for (id in section.keys()) {
      val node = section.get(id) ?: continue
      val key = id.lowercase(Locale.ROOT).let { if (':' in it) it else "minecraft:$it" }
      if (!node.isMap) {
        diagnostics.error(node.position(), "'$id' must be a section like {max-level: 6, description: [...]}")
        continue
      }
      if (key.startsWith("${DefinitionReader.NAMESPACE}:")) {
        diagnostics.error(node.position(), "'$id' is a DeltaEnchants enchantment; change it in its own file")
        continue
      }
      Fields(node, diagnostics).keys(KEYS, "a vanilla enchantment")
      result[key] = node
    }
    return result
  }

  fun overrides(): Map<String, VanillaOverride> = nodes().mapValues { (key, node) ->
    val fields = Fields(node, diagnostics)
    VanillaOverride(
      key = key,
      name = if (fields.present("name")) fields.string("name", "") else null,
      maxLevel = if (fields.present("max-level")) fields.int("max-level", 1, 1..255) else null,
      weight = if (fields.present("weight")) fields.int("weight", 1, 1..1024) else null,
      anvilCost = if (fields.present("anvil-cost")) fields.int("anvil-cost", 1, 0..255) else null,
    )
  }

  companion object {

    const val FILE = "vanilla.yml"
    val KEYS = listOf("name", "max-level", "weight", "anvil-cost", "description", "type", "removable", "applies-to")
  }
}
