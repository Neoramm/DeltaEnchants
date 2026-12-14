package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.deltaenchants.message.StaticTexts
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import net.kyori.adventure.text.Component
import java.util.*

/**
 * Description of an enchantment: the lines shown for every level and,
 * optionally, other lines from a level upwards.
 */
data class Descriptions(val general: List<Component>, val levels: TreeMap<Int, List<Component>>) {

  companion object {

    val EMPTY = Descriptions(emptyList(), TreeMap())

    fun read(node: ConfigNode?, diagnostics: Diagnostics): Descriptions {
      if (node == null || node.kind() == NodeKind.EMPTY) {
        return EMPTY
      }
      if (node.isScalar || node.isList) {
        return Descriptions(lines(node, diagnostics), TreeMap())
      }
      if (!node.isMap) {
        diagnostics.error(node.position(), "'description' must be text, a list of lines or lines per level")
        return EMPTY
      }
      val levels = TreeMap<Int, List<Component>>()
      for (key in node.keys()) {
        val level = key.trim().toIntOrNull()
        if (level == null || level !in 1..255) {
          diagnostics.error(
            node.get(key)!!.position(), "'$key' is not a level; use numbers like 1, 3 or 5",
            "For example description: {1: [\"<gray>Weak\"], 3: [\"<gray>Strong\"]}"
          )
          continue
        }
        levels[level] = lines(node.get(key)!!, diagnostics)
      }
      return Descriptions(levels.firstEntry()?.value ?: emptyList(), levels)
    }

    private fun lines(node: ConfigNode, diagnostics: Diagnostics): List<Component> = when {
      node.isScalar -> listOf(StaticTexts.lore(node.text().orEmpty()))
      node.isList -> node.elements().mapNotNull { element ->
        if (element.isScalar) {
          StaticTexts.lore(element.text().orEmpty())
        } else {
          diagnostics.error(element.position(), "each description line must be text")
          null
        }
      }

      else -> {
        diagnostics.error(node.position(), "'description' must be text or a list of lines")
        emptyList()
      }
    }
  }
}
