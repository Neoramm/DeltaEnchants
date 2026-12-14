package io.github.neoramm.deltaenchants.migrate

import io.github.neoramm.migrator.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

class EcoEnchantsProfile : Profile {

  override fun id(): String = "ecoenchants"

  override fun source(): String = "EcoEnchants"

  override fun target(): String = "DeltaEnchants"

  override fun folder(): String = "enchants"

  override fun prepare(sourceFolder: Path, session: Session) {
    val file = sourceFolder.resolve("targets.yml")
    val custom = HashMap<String, Target>()
    if (Files.isRegularFile(file)) {
      try {
        for (entry in LibreforgeFile.list(YamlIO.read(file)["targets"])) {
          val map = entry as? Map<*, *> ?: continue
          val id = map["id"]?.toString()?.lowercase(Locale.ROOT) ?: continue
          if (id in TARGETS) {
            continue
          }
          val items = LibreforgeFile.list(map["items"]).mapNotNull { Items.material(it.toString(), session.notes()) }
            .map { if (it.startsWith("#")) "#minecraft:" + it.substring(1) else "minecraft:" + it.lowercase(Locale.ROOT) }
          val slot = map["slot"]?.toString()?.lowercase(Locale.ROOT) ?: "mainhand"
          custom[id] = Target(slot(slot), items)
        }
      } catch (e: IOException) {
        session.notes().error("could not read targets.yml: ${e.message}")
      }
    }
    session.shared()[SHARED_TARGETS] = custom
  }

  override fun convert(id: String, source: Map<String, Any?>, session: Session): Map<String, Any?> {
    val notes = session.notes()

    @Suppress("UNCHECKED_CAST")
    val custom = session.shared()[SHARED_TARGETS] as? Map<String, Target> ?: emptyMap()
    val file = LibreforgeFile(id, LEVEL, session).mutators(source["mutators"])
    OVERRIDES.forEach { (trigger, it) -> file.override(trigger, it.on, it.value, it.alt, it.location, it.target) }
    source["placeholder"]?.let { file.placeholder("placeholder", it) }
    (source["placeholders"] as? Map<*, *>)?.forEach { (key, value) -> file.placeholder(key.toString(), value) }
    val out = LinkedHashMap<String, Any?>()
    out["name"] = Legacy.strip((source["display-name"] ?: id).toString())
    val maxLevel = (source["max-level"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
    val description = description(source["description"], file.rawPlaceholders(), maxLevel)
    if (description.isNotEmpty()) {
      out["description"] = description
    }
    out["rarity"] = rarity(source, notes)
    out["max-level"] = maxLevel
    val items = LinkedHashSet<String>()
    val slots = LinkedHashSet<String>()
    for (target in LibreforgeFile.list(source["targets"])) {
      val key = target.toString().lowercase(Locale.ROOT)
      val known = custom[key] ?: TARGETS[key]
      if (known == null) {
        notes.warn("the target '$key' is unknown; add its items to 'supported-items'")
        continue
      }
      items += known.items
      slots += known.slot
    }
    if (items.isEmpty()) {
      notes.warn("no target could be converted; 'supported-items' falls back to swords")
      items += "#minecraft:swords"
      slots += "mainhand"
    }
    out["supported-items"] = items.toList()
    out["slots"] = slots(slots)
    incompatible(source, notes)?.let { out["incompatible"] = it }
    val type = (source["type"] ?: "normal").toString().lowercase(Locale.ROOT)
    if (type == "curse") {
      out["curse"] = true
    } else if (type != "normal") {
      out["type"] = type
      notes.warn("the type '$type' was kept; add it to types.yml of DeltaEnchants with its limit per item")
    }
    val obtain = obtain(source)
    if (obtain.isNotEmpty()) {
      out["obtain"] = obtain
    }
    if (obtain["enchanting-table"] == true) {
      out["treasure"] = false
    }
    dropped(source, out, notes)
    val holder = file.conditions(source["conditions"])
    file.effects(source["effects"], holder, "effects")
    special(id, source, holder, file, notes, out)
    if (file.points().isNotEmpty()) {
      notes.warn(
        "libreforge points became placeholders of this enchantment (${file.points().joinToString(", ")}); " +
          "each enchanted item keeps its own value"
      )
    }
    val placeholders = file.placeholders()
    if (placeholders.isNotEmpty()) {
      out["placeholders"] = placeholders
    }
    val triggers = file.triggers()
    if (triggers.isNotEmpty()) {
      out["triggers"] = triggers
    }
    return out
  }

  private fun rarity(source: Map<String, Any?>, notes: Notes): String {
    val rarity = (source["rarity"] ?: "common").toString().lowercase(Locale.ROOT)
    val mapped = RARITIES[rarity]
    if (mapped == null) {
      notes.warn("the rarity '$rarity' was kept; add it to rarities.yml of DeltaEnchants")
      return rarity
    }
    if (mapped != rarity) {
      notes.warn("the rarity '$rarity' became '$mapped'")
    }
    return mapped
  }

  private fun incompatible(source: Map<String, Any?>, notes: Notes): List<String>? {
    val incompatible = ArrayList<String>()
    for (conflict in LibreforgeFile.list(source["conflicts"])) {
      val key = conflict.toString().trim().lowercase(Locale.ROOT)
      when {
        key == "everything" || key == "all" -> notes.warn("'$key' in conflicts has no equivalent; list the enchantments one by one")
        ':' in key -> incompatible += key
        else -> incompatible += if (key in VANILLA) "minecraft:$key" else key
      }
    }
    return incompatible.ifEmpty { null }
  }

  private fun dropped(source: Map<String, Any?>, out: MutableMap<String, Any?>, notes: Notes) {
    val required = LibreforgeFile.list(source["required"]).map { it.toString().trim().lowercase(Locale.ROOT) }
    if (required.isNotEmpty()) {
      out["requires"] = required.associateWith { 1 }
    }
    if ((source["drag-and-drop"] as? Map<*, *>)?.get("enabled") == false) {
      out["drag-and-drop"] = false
    }
    if (source["hide-from-enchantgui"] == true) {
      notes.warn("'hide-from-enchantgui' is not supported; the enchantment shows in the menu")
    }
    for (key in source.keys) {
      if (key !in KNOWN) {
        notes.warn("the option '$key' is not known and was skipped")
      }
    }
  }

  private fun special(
    id: String, source: Map<String, Any?>, holder: List<Any>, file: LibreforgeFile, notes: Notes,
    out: MutableMap<String, Any?>
  ) {
    when (id) {
      "replenish" -> file.add(
        "replenish", "passive", holder, listOf(
          Out.of(
            "replant-crops", Out.of(
              "consume-seeds", source["consume-seeds"] != false,
              "only-grown", source["only-fully-grown"] == true
            )
          )
        )
      )

      "repairing" -> {
        val ticks = (source["frequency"] as? Number)?.toDouble() ?: 30.0
        val times = maxOf(1L, Math.round(ticks / 20.0))
        val perLevel = (source["repair-per-level"] as? Number)?.toDouble()
        val amount = if (perLevel != null && perLevel != 1.0) "{level} * ${trim(perLevel)}" else "{level}"
        val repairs = ArrayList<Any>()
        if (source["not-while-holding"] != true) {
          repairs += Out.of("repair-equipment", Out.of("amount", amount, "slot", "mainhand", "entity", "{player}"))
          repairs += Out.of("repair-equipment", Out.of("amount", amount, "slot", "offhand", "entity", "{player}"))
        }
        repairs += Out.of("repair-equipment", Out.of("amount", amount, "slot", "armor", "entity", "{player}"))
        file.add("repairing", "passive", holder, listOf(Out.of("every", Out.of("times", times, "do", repairs))))
        notes.warn("Repairing now repairs the items the player wears or holds, not the whole inventory")
      }

      "soulbound" -> out["soulbound"] = if (source["single-use"] == true) Out.of("cost", "all") else true
    }
  }

  private fun description(raw: Any?, placeholders: Map<String, Any>, maxLevel: Int): List<String> {
    val lines = when (raw) {
      is List<*> -> raw.map { it.toString() }
      null -> emptyList()
      else -> listOf(raw.toString())
    }
    return lines.map { line ->
      val rendered = Legacy.toMiniMessage(Describe.render(line, placeholders, maxLevel, "level"))
      if (rendered.startsWith("<")) rendered else "<gray>$rendered"
    }
  }

  private fun obtain(source: Map<String, Any?>): Map<String, Any> {
    val obtain = LinkedHashMap<String, Any>()
    (source["enchantable"] as? Boolean)?.let { obtain["enchanting-table"] = it }
    (source["tradeable"] as? Boolean)?.let { obtain["villagers"] = it }
    when (val discoverable = source["discoverable"]) {
      is Boolean -> obtain["loot"] = discoverable
      is Map<*, *> -> {
        obtain["loot"] = discoverable["chests"] != false || discoverable["fishing"] != false
        obtain["mob-equipment"] = discoverable["mob-drops"] != false
      }
    }
    return obtain
  }

  private fun slots(slots: Set<String>): List<String> {
    if ("any" in slots) {
      return listOf("any")
    }
    val armor = setOf("feet", "legs", "chest", "head")
    if (slots.containsAll(armor) || "armor" in slots) {
      return listOf("armor") + slots.filter { it !in armor && it != "armor" }
    }
    return slots.toList()
  }

  private fun slot(raw: String): String = when (raw) {
    "hands", "hand" -> "hand"
    "armor", "armour" -> "armor"
    "any" -> "any"
    "offhand" -> "offhand"
    else -> "mainhand"
  }

  private fun trim(value: Double): String =
    if (value == Math.rint(value)) value.toLong().toString() else value.toString()

  class Target(val slot: String, val items: List<String>)

  private class Override(val on: String, val value: String, val alt: String, val location: String, val target: Boolean)

  companion object {

    private const val LEVEL = "{level}"
    private const val SHARED_TARGETS = "targets"
    private val RARITIES = mapOf(
      "common" to "common", "uncommon" to "uncommon", "rare" to "rare", "epic" to "epic",
      "legendary" to "legendary", "special" to "epic", "veryspecial" to "legendary"
    )
    private val VANILLA = setOf(
      "aqua_affinity", "bane_of_arthropods", "binding_curse", "blast_protection", "breach",
      "channeling", "density", "depth_strider", "efficiency", "feather_falling", "fire_aspect", "fire_protection",
      "flame", "fortune", "frost_walker", "impaling", "infinity", "knockback", "looting", "loyalty", "luck_of_the_sea",
      "lunge", "lure", "mending", "multishot", "piercing", "power", "projectile_protection", "protection", "punch",
      "quick_charge", "respiration", "riptide", "sharpness", "silk_touch", "smite", "soul_speed", "sweeping_edge",
      "swift_sneak", "thorns", "unbreaking", "vanishing_curse", "wind_burst"
    )
    private val OVERRIDES = mapOf(
      "bow_attack" to Override("bow-hit", "{damage}", "{damage}", "target", true),
      "shoot_bow" to Override("shoot", "{amount}", "1", "player", true),
      "take_entity_damage" to Override("defend", "{damage}", "{damage}", "player", true),
      "take_damage" to Override("damaged", "{damage}", "{damage}", "player", false)
    )
    private val KNOWN = setOf(
      "display-name",
      "description",
      "placeholder",
      "placeholders",
      "type",
      "targets",
      "conflicts",
      "required",
      "rarity",
      "max-level",
      "tradeable",
      "discoverable",
      "enchantable",
      "hide-from-enchantgui",
      "drag-and-drop",
      "effects",
      "conditions",
      "mutators",
      "consume-seeds",
      "only-fully-grown",
      "repair-per-level",
      "frequency",
      "not-while-holding",
      "single-use"
    )
    private val TARGETS = mapOf(
      "axe" to Target("mainhand", listOf("#minecraft:axes")),
      "armor" to Target("armor", listOf("#minecraft:enchantable/armor")),
      "boots" to Target("feet", listOf("#minecraft:enchantable/foot_armor")),
      "bow" to Target("mainhand", listOf("#minecraft:enchantable/bow")),
      "carrot_on_a_stick" to Target("mainhand", listOf("minecraft:carrot_on_a_stick")),
      "chestplate" to Target("chest", listOf("#minecraft:enchantable/chest_armor")),
      "crossbow" to Target("mainhand", listOf("#minecraft:enchantable/crossbow")),
      "elytra" to Target("chest", listOf("minecraft:elytra")),
      "fishing_rod" to Target("mainhand", listOf("#minecraft:enchantable/fishing")),
      "rod" to Target("mainhand", listOf("#minecraft:enchantable/fishing")),
      "flint_and_steel" to Target("mainhand", listOf("minecraft:flint_and_steel")),
      "helmet" to Target("head", listOf("#minecraft:enchantable/head_armor")),
      "hoe" to Target("mainhand", listOf("#minecraft:hoes")),
      "leggings" to Target("legs", listOf("#minecraft:enchantable/leg_armor")),
      "mace" to Target("mainhand", listOf("#minecraft:enchantable/mace")),
      "pickaxe" to Target("mainhand", listOf("#minecraft:pickaxes")),
      "shears" to Target("mainhand", listOf("minecraft:shears")),
      "shield" to Target("offhand", listOf("minecraft:shield")),
      "shovel" to Target("mainhand", listOf("#minecraft:shovels")),
      "spear" to Target("mainhand", listOf("#minecraft:spears")),
      "sword" to Target("mainhand", listOf("#minecraft:swords")),
      "trident" to Target("mainhand", listOf("#minecraft:enchantable/trident")),
      "tool" to Target("mainhand", listOf("#minecraft:enchantable/mining")),
      "all" to Target("any", listOf("#minecraft:enchantable/durability"))
    )
  }
}
