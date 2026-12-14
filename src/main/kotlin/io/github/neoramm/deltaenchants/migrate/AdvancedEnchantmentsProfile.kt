package io.github.neoramm.deltaenchants.migrate

import io.github.neoramm.migrator.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

class AdvancedEnchantmentsProfile(private val rarities: () -> Set<String> = { emptySet() }) : Profile {

  private class Group(val id: String, val name: String, val color: String)

  private class Mapping(
    val event: String,
    val filters: List<Any>,
    val role: Abilities.Role,
    val target: Boolean,
    val damage: Boolean = false,
    val exp: Boolean = false,
    val block: Boolean = false,
    val lasting: Boolean = false,
    val repeating: Boolean = false,
  )

  override fun id(): String = "advancedenchantments"

  override fun source(): String = "AdvancedEnchantments"

  override fun target(): String = "DeltaEnchants"

  override fun folder(): String = "enchants"

  override fun inputs(sourceRoot: Path): List<Path> =
    listOf(sourceRoot.resolve(ENCHANTMENTS)).filter { Files.isRegularFile(it) }

  override fun prepare(sourceFolder: Path, session: Session) {
    val groups = LinkedHashMap<String, Group>()
    val file = sourceFolder.resolve("groups.yml")
    if (Files.isRegularFile(file)) {
      try {
        val section = YamlIO.read(file)["groups"] as? Map<*, *> ?: emptyMap<Any, Any>()
        for ((key, value) in section) {
          val map = value as? Map<*, *> ?: continue
          val id = key.toString().uppercase(Locale.ROOT)
          val name = Legacy.strip(map["group-name"]?.toString() ?: id.lowercase(Locale.ROOT))
          groups[id] = Group(id, name, Legacy.toMiniMessage(map["global-color"]?.toString() ?: "&7"))
        }
      } catch (e: IOException) {
        session.notes().error("could not read groups.yml: ${e.message}")
      }
    }
    session.shared()[SHARED_GROUPS] = groups
  }

  override fun entries(id: String, source: Map<String, Any>, session: Session): Map<String, Map<String, Any>> {
    val entries = LinkedHashMap<String, Map<String, Any>>()
    for ((key, value) in source) {
      @Suppress("UNCHECKED_CAST")
      val map = value as? Map<String, Any> ?: continue
      val clean = key.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "-")
      entries[clean] = map
    }
    return entries
  }

  override fun extras(session: Session): Map<String, Map<String, Any>> {
    val groups = groups(session)
    if (groups.isEmpty()) {
      return emptyMap()
    }
    val proposal = LinkedHashMap<String, Any>()
    for (group in groups.values) {
      proposal[group.id.lowercase(Locale.ROOT)] = Out.of("name", group.name, "color", group.color)
    }
    return mapOf(RARITY_PROPOSAL to mapOf("rarities" to proposal))
  }

  override fun convert(id: String, source: Map<String, Any?>, session: Session): Map<String, Any?>? {
    val notes = session.notes()
    if (source["enabled"] == false || source["enabled"]?.toString() == "false") {
      notes.warn("the enchantment is disabled in AdvancedEnchantments and was skipped")
      return null
    }
    val levels = levels(source["levels"])
    if (levels.isEmpty()) {
      notes.error("the enchantment has no levels")
      return null
    }
    val group = group(source["group"]?.toString(), session)
    val out = LinkedHashMap<String, Any?>()
    val display = (source["display"] ?: id).toString().replace("%group-color%", "")
    out["name"] = Legacy.strip(display).ifBlank { id }
    description(source, levels)?.let { out["description"] = it }
    out["rarity"] = rarity(group, notes)
    out["max-level"] = levels.keys.max()
    val (items, slots) = applies(source["applies"], notes)
    out["supported-items"] = items
    out["slots"] = slots
    source["applies-to"]?.let { out["applies-to"] = Legacy.strip(it.toString()) }
    settings(source["settings"] as? Map<*, *>, out, notes)
    val triggers = LinkedHashMap<String, Any?>()
    val actionBar = (source["settings"] as? Map<*, *>)?.get("showActionBar")?.toString() == "true"
    val coloured =
      Legacy.toMiniMessage((group?.color ?: "") + (source["display"] ?: id).toString().replace("%group-color%", ""))
    var keep = false
    for ((key, mappings) in events(source["type"]?.toString() ?: "", notes)) {
      for ((level, data) in levels) {
        val converted = level(key, mappings, level, data, levels.keys.max(), actionBar, coloured, session) ?: continue
        keep = keep || converted.result.keepOnDeath()
        converted.trigger?.let { triggers["$key-$level"] = it }
        val condition = if (level == levels.keys.max()) "{level} >= $level" else "{level} == $level"
        if (converted.result.equip().isNotEmpty()) {
          triggers["$key-$level-equip"] =
            Out.of("on", "activate", "if", listOf(condition), "do", converted.result.equip())
          notes.warn(
            "effects that AdvancedEnchantments runs when the item is put on now run on 'activate'; " +
              "they do not run again when it is taken off"
          )
        }
        if (converted.result.lasting().isNotEmpty()) {
          triggers["$key-$level-lasting"] =
            Out.of("on", "passive", "if", listOf(condition), "do", converted.result.lasting())
        }
        if (converted.result.revive()) {
          val gate = ArrayList<Any?>()
          gate.add(condition)
          gate.addAll(Abilities(notes).gate(null, data["chance"], DAMAGED))
          triggers["$key-$level-revive"] = Out.of(
            "on", "damaged", "if", gate,
            "do", listOf(Out.of("revive", Out.of("health", 4)))
          )
          notes.warn("REVIVE became a 'revive' on the 'damaged' event: it saves the player from the hit that would kill them")
        }
      }
    }
    if (keep) {
      out["soulbound"] = true
      notes.warn("KEEP_ON_DEATH became the 'soulbound' option: the item is kept on death")
    }
    if (triggers.isNotEmpty()) {
      out["triggers"] = triggers
    } else if (!keep) {
      notes.error("no effect could be converted; the enchantment does nothing")
    }
    return out
  }

  private class Converted(val trigger: Map<String, Any?>?, val result: Abilities.Result)

  private fun level(
    key: String,
    mappings: List<Pair<String, Mapping>>,
    level: Int,
    data: Map<*, *>,
    max: Int,
    actionBar: Boolean,
    display: String,
    session: Session,
  ): Converted {
    val notes = session.notes()
    notes.at("level $level, $key")
    val mapping = mappings.first().second
    val types = mappings.map { it.first }.toSet()
    val scope =
      Abilities.Scope(mapping.role, types, mapping.target, mapping.damage, mapping.exp, mapping.block, mapping.lasting)
    val abilities = Abilities(notes, true)
    val effects = (data["effects"] as? List<*>) ?: data["effects"]?.let { listOf(it) } ?: emptyList<Any>()
    val result = abilities.effects(effects, scope)
    notes.at("level $level, $key")
    if (data["item"] != null) {
      notes.warn("the book item of this level was ignored; set the look of books with 'book'")
    }
    val souls = (data["souls"] as? Number)?.toInt() ?: data["souls"]?.toString()?.trim()?.toIntOrNull()
    if (data["souls"] != null && souls == null) {
      notes.warn("'souls: ${data["souls"]}' is not a number and was ignored")
    }
    var actions: List<Any?> = result.actions()
    val settings = data["settings"] as? Map<*, *>
    actions = whitelist(actions, settings)
    if (actions.isEmpty()) {
      notes.at("")
      return Converted(null, result)
    }
    val conditions = ArrayList<Any?>()
    conditions.add(if (level == max) "{level} >= $level" else "{level} == $level")
    conditions.addAll(filters(mappings))
    if (souls != null && souls > 0 && mapping.lasting) {
      notes.warn("souls are not spent by effects that last; the level works without them")
    } else if (souls != null && souls > 0) {
      conditions.add(Out.of("souls", ">= $souls"))
      actions = actions + Out.of("remove-souls", souls)
      notes.warn("the level spends $souls souls: it only works on items with a soul tracker (items.yml) that have them")
    }
    (settings?.get("worldBlacklist") as? List<*>)?.takeIf { it.isNotEmpty() }?.let { worlds ->
      conditions.add(Out.of("not", listOf(Out.of("world", worlds.map { it.toString() }))))
    }
    val cooldown = if (mapping.lasting) null else cooldown(data["cooldown"], abilities, scope)
    val trigger = LinkedHashMap<String, Any?>()
    trigger["on"] = mapping.event
    if (result.vars().isNotEmpty()) {
      trigger["vars"] = LinkedHashMap(result.vars())
    }
    val chance = data["chance"]
    if (mapping.lasting) {
      if (chance != null && chance.toString() != "100") {
        notes.warn("a chance on an effect that lasts was removed: it would turn on and off")
      }
      conditions.addAll(abilities.gate(data["conditions"], null, scope))
      trigger["if"] = conditions
      trigger["do"] = actions
    } else if (mapping.repeating) {
      val gate = abilities.gate(data["conditions"], chance, scope)
      val times = (data["time"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
      val inner: List<Any?> = if (gate.isEmpty()) actions else listOf(Out.of("when", Out.of("if", gate, "do", actions)))
      trigger["if"] = conditions
      trigger["do"] = listOf(Out.of("every", Out.of("times", times, "do", inner)))
    } else {
      conditions.addAll(abilities.gate(data["conditions"], chance, scope))
      trigger["if"] = conditions
      if (actionBar) {
        actions = listOf(Out.of("actionbar", Out.of("text", display))) + actions
      }
      trigger["do"] = actions
    }
    if (cooldown != null) {
      trigger["cooldown"] = cooldown
    }
    notes.at("")
    return Converted(trigger, result)
  }

  private fun cooldown(raw: Any?, abilities: Abilities, scope: Abilities.Scope): Any? {
    val text = raw?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val value = abilities.seconds(text, scope)
    return if (value == "0s" || text.toDoubleOrNull()?.let { it <= 0 } == true) null else value
  }

  private fun whitelist(actions: List<Any?>, settings: Map<*, *>?): List<Any?> {
    val whitelist =
      (settings?.get("whitelist") as? List<*>)?.map { Abilities.material(it.toString()) }?.distinct() ?: return actions
    return actions.map { action ->
      val map = action as? Map<*, *> ?: return@map action
      val options = map["mine-vein"] as? Map<*, *> ?: map["mine-radius"] as? Map<*, *> ?: return@map action
      val name = map.keys.first().toString()
      val copy = LinkedHashMap<String, Any?>()
      options.forEach { (key, value) -> copy[key.toString()] = value }
      copy[if (name == "mine-vein") "blocks" else "whitelist"] = whitelist
      mapOf(name to copy)
    }
  }

  private fun filters(mappings: List<Pair<String, Mapping>>): List<Any> {
    val sets = mappings.map { it.second.filters }.distinct()
    if (sets.size == 1) {
      return sets.first()
    }
    val withoutTarget = sets.map { set -> set.filterNot { isTargetPlayer(it) } }.distinct()
    if (withoutTarget.size == 1) {
      return withoutTarget.first()
    }
    return listOf(Out.of("any", sets.map { Out.of("all", it) }))
  }

  private fun isTargetPlayer(condition: Any): Boolean =
    condition == "target-player" || (condition as? Map<*, *>)?.containsKey("target-player") == true

  private fun events(raw: String, notes: Notes): Map<String, List<Pair<String, Mapping>>> {
    val grouped = LinkedHashMap<String, MutableList<Pair<String, Mapping>>>()
    for (part in raw.split(';', ',').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }) {
      val mapping = MAPPINGS[part]
      if (mapping == null) {
        notes.unsupported("trigger", part)
        continue
      }
      if (part == "CUSTOM_MOB_DEFENSE") {
        notes.warn("CUSTOM_MOB_DEFENSE comes from AdvancedMobs, which has no public API; it now runs when any mob is hit")
      }
      val key = listOf(mapping.event, mapping.role, mapping.lasting, mapping.repeating).joinToString("|")
      grouped.computeIfAbsent(key) { ArrayList() } += part to mapping
    }
    return grouped.values.associateBy { it.first().first.lowercase(Locale.ROOT).replace('_', '-') }
  }

  private fun levels(raw: Any?): Map<Int, Map<*, *>> {
    val map = raw as? Map<*, *> ?: return emptyMap()
    val result = sortedMapOf<Int, Map<*, *>>()
    for ((key, value) in map) {
      val level = key.toString().trim().toIntOrNull() ?: continue
      if (level in 1..255 && value is Map<*, *>) {
        result[level] = value
      }
    }
    return result
  }

  private fun description(source: Map<String, Any?>, levels: Map<Int, Map<*, *>>): Any? {
    val general = lines(source["description"])
    val perLevel = levels.mapNotNull { (level, data) -> data["description"]?.let { level to lines(it) } }.toMap()
    if (perLevel.isEmpty()) {
      return general.ifEmpty { null }
    }
    val result = LinkedHashMap<Int, List<String>>()
    if (1 !in perLevel && general.isNotEmpty()) {
      result[1] = general
    }
    result.putAll(perLevel)
    return result.toSortedMap()
  }

  private fun lines(raw: Any?): List<String> {
    val text = when (raw) {
      null -> return emptyList()
      is List<*> -> raw.joinToString("\n") { it.toString() }
      else -> raw.toString()
    }
    return text.replace("\\n", "\n").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
      .map { "<gray>" + Legacy.toMiniMessage(it) }
  }

  private fun group(raw: String?, session: Session): Group? {
    val id = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
    return groups(session)[id] ?: Group(
      id,
      id.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) },
      "<gray>"
    )
  }

  @Suppress("UNCHECKED_CAST")
  private fun groups(session: Session): Map<String, Group> =
    session.shared()[SHARED_GROUPS] as? Map<String, Group> ?: emptyMap()

  private fun rarity(group: Group?, notes: Notes): String {
    val available = rarities()
    val id = group?.id?.lowercase(Locale.ROOT) ?: return available.firstOrNull() ?: "common"
    if (id in available) {
      return id
    }
    val mapped = GROUPS[id]?.takeIf { available.isEmpty() || it in available } ?: available.firstOrNull() ?: "common"
    notes.warn("the group '${group.id}' became the rarity '$mapped'; $RARITY_PROPOSAL has the groups as rarities")
    return mapped
  }

  private fun applies(raw: Any?, notes: Notes): Pair<List<String>, List<String>> {
    val items = LinkedHashSet<String>()
    val slots = LinkedHashSet<String>()
    val values = (raw as? List<*>) ?: raw?.let { listOf(it) } ?: emptyList<Any>()
    for (value in values) {
      val key = value.toString().trim().uppercase(Locale.ROOT)
      val known = APPLIES[key]
      if (known != null) {
        items += known.first
        slots += known.second
        continue
      }
      val armor = ARMOR_SETS[key]
      if (armor != null) {
        listOf("helmet", "chestplate", "leggings", "boots").forEach { items += "minecraft:${armor}_$it" }
        slots += "armor"
        continue
      }
      val material = modern(key)
      if (!Regex("[A-Z0-9_]+").matches(material)) {
        notes.warn("'$key' in applies is not an item and was skipped")
        continue
      }
      items += "minecraft:" + material.lowercase(Locale.ROOT)
      slots += slotOf(material)
    }
    if (items.isEmpty()) {
      notes.warn("'applies' had no known items; 'supported-items' falls back to swords")
      items += "#minecraft:swords"
      slots += "mainhand"
    }
    if ("armor" in slots) {
      slots.removeAll(listOf("head", "chest", "legs", "feet"))
    }
    if ("hand" in slots) {
      slots.remove("mainhand")
    }
    return items.toList() to slots.toList()
  }

  private fun settings(settings: Map<*, *>?, out: MutableMap<String, Any?>, notes: Notes) {
    if (settings == null) {
      return
    }
    (settings["required-enchants"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { list ->
      val requires = LinkedHashMap<String, Int>()
      for (entry in list) {
        val parts = entry.toString().split(':')
        requires[parts[0].trim().lowercase(Locale.ROOT)] = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 1
      }
      out["requires"] = requires
    }
    (settings["not-applyable-with"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { list ->
      out["incompatible"] = list.map { it.toString().trim().lowercase(Locale.ROOT) }
    }
    (settings["removed-enchants"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { list ->
      out["replaces"] = list.map { it.toString().trim().lowercase(Locale.ROOT) }
    }
    settings["removeable"]?.let {
      out["removable"] = it.toString() != "false"
      notes.warn("'removeable' protected the enchantment from black scrolls; in DeltaEnchants it protects it from the grindstone")
    }
    (settings["disabled-worlds"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { list ->
      out["disabled-worlds"] = list.map { it.toString() }
    }
    if (settings["disable-in-enchanter"] != null) {
      notes.warn("'disable-in-enchanter' has no equivalent: DeltaEnchants has no enchanter")
    }
    val known = setOf(
      "required-enchants", "not-applyable-with", "removed-enchants", "removeable", "disabled-worlds",
      "disable-in-enchanter", "showActionBar", "newVersionsOnly"
    )
    settings.keys.map { it.toString() }.filterNot { it in known }.forEach { notes.unsupported("setting", it) }
  }

  companion object {

    const val ENCHANTMENTS = "enchantments.yml"
    const val RARITY_PROPOSAL = "rarities-from-advancedenchantments.yml"
    private const val SHARED_GROUPS = "advancedenchantments.groups"
    private val MELEE = listOf("ENTITY_ATTACK", "ENTITY_SWEEP_ATTACK")
    private val PLAYER = "target-player"
    private val MOB = Out.of("target-player", false)
    private val GROUPS = mapOf(
      "simple" to "common", "common" to "common", "unique" to "uncommon", "uncommon" to "uncommon", "elite" to "rare",
      "rare" to "rare", "ultimate" to "epic", "epic" to "epic", "legendary" to "legendary", "heroic" to "legendary",
      "mastery" to "legendary", "fabled" to "legendary", "soul" to "legendary",
    )
    private val ATTACKS = Abilities.Role.ATTACKER
    private val DEFENDS = Abilities.Role.VICTIM
    private val SELF = Abilities.Role.SELF
    private val DAMAGED = Abilities.Scope(Abilities.Role.VICTIM, setOf("DEATH"), false, true, false, false, false)
    private val MAPPINGS: Map<String, Mapping> = mapOf(
      "ATTACK" to Mapping("attack", listOf(PLAYER), ATTACKS, true, damage = true),
      "ATTACK_MOB" to Mapping("attack", listOf(MOB), ATTACKS, true, damage = true),
      "DEFENSE" to Mapping("defend", listOf(PLAYER, Out.of("cause", MELEE)), DEFENDS, true, damage = true),
      "DEFENSE_MOB" to Mapping("defend", listOf(MOB, Out.of("cause", MELEE)), DEFENDS, true, damage = true),
      "DEFENSE_PROJECTILE" to Mapping(
        "defend",
        listOf(PLAYER, Out.of("cause", listOf("PROJECTILE"))),
        DEFENDS,
        true,
        damage = true
      ),
      "DEFENSE_MOB_PROJECTILE" to Mapping(
        "defend",
        listOf(MOB, Out.of("cause", listOf("PROJECTILE"))),
        DEFENDS,
        true,
        damage = true
      ),
      "SHOOT" to Mapping("bow-hit", listOf(PLAYER), ATTACKS, true, damage = true),
      "SHOOT_MOB" to Mapping("bow-hit", listOf(MOB), ATTACKS, true, damage = true),
      "ARROW_HIT" to Mapping("bow-hit", emptyList(), ATTACKS, true, damage = true),
      "BOW_FIRE" to Mapping("shoot", emptyList(), SELF, false),
      "MINING" to Mapping("block-break", emptyList(), SELF, false, exp = true, block = true),
      "KILL" to Mapping("kill", emptyList(), ATTACKS, true, exp = true),
      "KILL_MOB" to Mapping("kill", listOf(MOB), ATTACKS, true, exp = true),
      "KILL_PLAYER" to Mapping("kill", listOf(PLAYER), ATTACKS, true, exp = true),
      "DEATH" to Mapping("player-death", emptyList(), DEFENDS, true, exp = true),
      "FALL_DAMAGE" to Mapping("damaged", listOf(Out.of("cause", listOf("FALL"))), DEFENDS, false, damage = true),
      "FIRE" to Mapping(
        "damaged",
        listOf(Out.of("cause", listOf("FIRE", "FIRE_TICK", "LAVA", "HOT_FLOOR"))),
        DEFENDS,
        false,
        damage = true
      ),
      "EXPLOSION" to Mapping(
        "damaged",
        listOf(Out.of("cause", listOf("BLOCK_EXPLOSION", "ENTITY_EXPLOSION"))),
        DEFENDS,
        false,
        damage = true
      ),
      "ELYTRA_FLY_DAMAGE" to Mapping(
        "damaged",
        listOf(Out.of("cause", listOf("FLY_INTO_WALL"))),
        DEFENDS,
        false,
        damage = true
      ),
      "EFFECT_STATIC" to Mapping("passive", emptyList(), SELF, false, lasting = true),
      "HELD" to Mapping("passive", emptyList(), SELF, false, lasting = true),
      "REPEATING" to Mapping("passive", emptyList(), SELF, false, repeating = true),
      "RIGHT_CLICK" to Mapping("alt-click", emptyList(), ATTACKS, true),
      "RIGHT_CLICK_ENTITY" to Mapping("player-interact-entity", emptyList(), ATTACKS, true),
      "HOOK_ENTITY" to Mapping("catch-entity", emptyList(), ATTACKS, true),
      "CATCH_FISH" to Mapping("catch-fish", emptyList(), SELF, false, exp = true),
      "BITE_HOOK" to Mapping("bite", emptyList(), SELF, false),
      "ROD_CAST" to Mapping("cast-rod", emptyList(), SELF, false),
      "ITEM_BREAK" to Mapping("player-item-break", emptyList(), SELF, false),
      "SWING" to Mapping("swing", emptyList(), SELF, false),
      "JUMP" to Mapping("jump", emptyList(), SELF, false),
      "EAT" to Mapping("player-item-consume", emptyList(), SELF, false),
      "SHIELD_BLOCK" to Mapping("shield-block", emptyList(), DEFENDS, true, damage = true),
      "ELYTRA_FLY" to Mapping("deploy-elytra", emptyList(), SELF, false),
      "JOIN" to Mapping("player-join", emptyList(), SELF, false),
      "QUIT" to Mapping("player-quit", emptyList(), SELF, false),
      "COMMAND" to Mapping("player-command-preprocess", emptyList(), SELF, false),
      "PASSIVE_DEATH" to Mapping(
        "damaged",
        listOf(Out.of("cause", listOf("LIGHTNING"))),
        DEFENDS,
        false,
        damage = true
      ),
      "HORN" to Mapping("alt-click", listOf(Out.of("holding", listOf("GOAT_HORN"))), SELF, false),
      "BREW_POTION" to Mapping("brew", emptyList(), SELF, false),
      "CUSTOM_MOB_DEFENSE" to Mapping("attack", listOf(MOB), ATTACKS, true, damage = true),
    )
    private val APPLIES: Map<String, Pair<String, String>> = mapOf(
      "ALL_SWORD" to ("#minecraft:swords" to "mainhand"),
      "ALL_AXE" to ("#minecraft:axes" to "mainhand"),
      "ALL_PICKAXE" to ("#minecraft:pickaxes" to "mainhand"),
      "ALL_SPADE" to ("#minecraft:shovels" to "mainhand"),
      "ALL_SHOVEL" to ("#minecraft:shovels" to "mainhand"),
      "ALL_HOE" to ("#minecraft:hoes" to "mainhand"),
      "ALL_TOOLS" to ("#minecraft:enchantable/mining" to "mainhand"),
      "ALL_SHEARS" to ("minecraft:shears" to "mainhand"),
      "ALL_ARMOR" to ("#minecraft:enchantable/armor" to "armor"),
      "ALL_HELMET" to ("#minecraft:enchantable/head_armor" to "head"),
      "ALL_CHESTPLATE" to ("#minecraft:enchantable/chest_armor" to "chest"),
      "ALL_LEGGINGS" to ("#minecraft:enchantable/leg_armor" to "legs"),
      "ALL_BOOTS" to ("#minecraft:enchantable/foot_armor" to "feet"),
      "ALL_BOW" to ("minecraft:bow" to "hand"),
      "ALL_TRIDENT" to ("minecraft:trident" to "mainhand"),
    )
    private val ARMOR_SETS = mapOf(
      "LEATHER_ARMOR" to "leather", "CHAIN_ARMOR" to "chainmail", "CHAINMAIL_ARMOR" to "chainmail",
      "IRON_ARMOR" to "iron", "GOLD_ARMOR" to "golden", "GOLDEN_ARMOR" to "golden", "DIAMOND_ARMOR" to "diamond",
      "NETHERITE_ARMOR" to "netherite"
    )

    private fun modern(material: String): String = material
      .replace(Regex("^GOLD_(SWORD|AXE|PICKAXE|SPADE|HOE|HELMET|CHESTPLATE|LEGGINGS|BOOTS)$"), "GOLDEN_$1")
      .replace(Regex("^WOOD_(SWORD|AXE|PICKAXE|SPADE|HOE)$"), "WOODEN_$1")
      .replace("_SPADE", "_SHOVEL")

    private fun slotOf(material: String): String = when {
      material.endsWith("_HELMET") || material.endsWith("_HEAD") || material.endsWith("_SKULL") -> "head"
      material.endsWith("_CHESTPLATE") || material == "ELYTRA" -> "chest"
      material.endsWith("_LEGGINGS") -> "legs"
      material.endsWith("_BOOTS") -> "feet"
      material == "BOW" || material == "CROSSBOW" || material == "FISHING_ROD" || material == "SHIELD" -> "hand"
      else -> "mainhand"
    }
  }
}
