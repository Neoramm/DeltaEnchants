package io.github.neoramm.deltaenchants.definition

import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection

object Prices {

  val KEYS = listOf("money", "levels", "exp", "items", "per-level")

  fun read(node: ConfigNode?, diagnostics: Diagnostics, name: String = "price"): ApplyPrice {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return ApplyPrice.FREE
    }
    if (!node.isMap) {
      diagnostics.error(node.position(), "'$name' must be a section like {money: 100, levels: 5, items: [DIAMOND 2]}")
      return ApplyPrice.FREE
    }
    val fields = Fields(node, diagnostics)
    fields.keys(KEYS, "'$name'")
    val items = LinkedHashMap<Material, Int>()
    for (raw in fields.strings("items").orEmpty()) {
      val parts = raw.trim().split(Regex("\\s+"))
      val material = Material.matchMaterial(parts[0])
      val amount = parts.getOrNull(1)?.toIntOrNull() ?: 1
      if (material == null || material.isLegacy || material.name.endsWith("AIR") || amount < 1 || parts.size > 2) {
        fields.fail(node.get("items"), "'$raw' is not an item price", "Write it like DIAMOND 2")
        continue
      }
      items.merge(material, amount, Int::plus)
    }
    return ApplyPrice(
      money = fields.double("money", 0.0, 0.0, Double.MAX_VALUE),
      levels = fields.int("levels", 0, 0..100_000),
      items = items,
      perLevel = fields.bool("per-level", false),
      exp = fields.int("exp", 0, 0..100_000_000),
    )
  }

  fun read(section: ConfigurationSection?): ApplyPrice {
    if (section == null) {
      return ApplyPrice.FREE
    }
    val items = LinkedHashMap<Material, Int>()
    for (raw in section.getStringList("items")) {
      val parts = raw.trim().split(Regex("\\s+"))
      val material = Material.matchMaterial(parts[0])?.takeIf { it.isItem && !it.isAir } ?: continue
      items.merge(material, (parts.getOrNull(1)?.toIntOrNull() ?: 1).coerceAtLeast(1), Int::plus)
    }
    return ApplyPrice(
      money = section.getDouble("money", 0.0).coerceAtLeast(0.0),
      levels = section.getInt("levels", 0).coerceAtLeast(0),
      items = items,
      perLevel = section.getBoolean("per-level", false),
      exp = section.getInt("exp", 0).coerceAtLeast(0),
    )
  }
}
