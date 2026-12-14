package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.definition.Fields
import io.github.neoramm.deltaenchants.definition.Rate
import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

/**
 * What a special item does when it is dropped on an item or right-clicked.
 */
enum class SpecialKind(val key: String) {
  WHITE_SCROLL("white-scroll"),
  HOLY_SCROLL("holy-scroll"),
  BLACK_SCROLL("black-scroll"),
  TRANSMOG("transmog"),
  RANDOMIZER("randomizer"),
  MAGIC_DUST("magic-dust"),
  SLOT_INCREASER("slot-increaser"),
  TRACKER("tracker"),
  SOUL_GEM("soul-gem"),
  BOX("box"),
  RENAME_TAG("rename-tag"),
  PLAIN("plain");

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    fun find(key: String): SpecialKind? = entries.firstOrNull { it.key == key }
  }
}

/**
 * One possible result of a box: something to give, how many,
 * and how likely it is compared with the other results.
 */
data class Reward(val weight: Int, val give: String, val amount: Int)

/**
 * A special item from items.yml: its look and the options of its kind,
 * like the value of a dust or the items a tracker can go on.
 */
data class SpecialItem(
  val id: String,
  val kind: SpecialKind,
  val item: ItemSpec,
  val value: Rate?,
  val rarities: Set<String>,
  val appliesTo: List<String>,
  val success: Rate,
  val destroy: Rate,
  val consume: Boolean,
  val max: Int,
  val stat: Stat?,
  val format: String,
  val rewards: List<Reward>,
  val colors: Boolean,
  val blacklist: List<Regex>,
  val lowerDestroy: Boolean,
)

/**
 * Lines added to item tooltips for protections, extra slots,
 * souls and trackers; null hides that line.
 */
data class MarkDisplay(
  val protection: String?,
  val holy: String?,
  val slots: String?,
  val trackers: Map<Stat, String>,
)

/**
 * Everything read from items.yml: whether special items are on, their
 * definitions, the tooltip lines of the marks and how souls are earned.
 */
data class Specials(
  val enabled: Boolean,
  val items: Map<String, SpecialItem>,
  val display: MarkDisplay,
  val soulsPerPlayerKill: Long,
  val soulsPerMobKill: Long,
) {

  companion object {

    const val FILE = "items.yml"
    val OFF = Specials(false, emptyMap(), MarkDisplay(null, null, null, emptyMap()), 0, 0)
  }
}

class SpecialReader(private val specs: ItemSpecs, private val folder: Path, private val diagnostics: Diagnostics) {

  fun read(): Specials {
    val file = folder.resolve(Specials.FILE)
    if (Files.notExists(file)) {
      return Specials.OFF
    }
    val root = YamlConfigNode.load(file, diagnostics) ?: return Specials.OFF
    val fields = Fields(root, diagnostics)
    fields.keys(ROOT_KEYS, Specials.FILE)
    val items = LinkedHashMap<String, SpecialItem>()
    val section = root.get("items")
    if (section != null && section.isMap) {
      for (key in section.keys()) {
        val id = key.lowercase(Locale.ROOT)
        if (!ID.matches(id)) {
          diagnostics.error(
            section.get(key)!!.position(), "'$key' is not a valid special item id",
            "Use lowercase letters, numbers, '-' or '_'"
          )
          continue
        }
        item(id, section.get(key)!!)?.let { items[id] = it }
      }
    }
    val souls = root.get("souls")
    val soulFields = if (souls != null && souls.isMap) Fields(souls, diagnostics) else null
    soulFields?.keys(listOf("per-player-kill", "per-mob-kill"), "'souls'")
    return Specials(
      enabled = fields.bool("enabled", true),
      items = items,
      display = display(root.get("display")),
      soulsPerPlayerKill = soulFields?.int("per-player-kill", 1, 0..1_000_000)?.toLong() ?: 1,
      soulsPerMobKill = soulFields?.int("per-mob-kill", 0, 0..1_000_000)?.toLong() ?: 0,
    )
  }

  private fun item(id: String, node: ConfigNode): SpecialItem? {
    if (!node.isMap) {
      diagnostics.error(node.position(), "'$id' must be a section with kind and item")
      return null
    }
    val fields = Fields(node, diagnostics)
    fields.keys(ITEM_KEYS, "a special item")
    val kindRaw = fields.string("kind", "plain").trim().lowercase(Locale.ROOT)
    val kind = SpecialKind.find(kindRaw) ?: run {
      fields.fail(
        node.get("kind"),
        "'$kindRaw' is not a kind of special item",
        Suggestions.hintOrList(kindRaw, SpecialKind.KEYS)
      )
      SpecialKind.PLAIN
    }
    val itemNode = fields.child("item")
    if (itemNode == null) {
      fields.fail(
        node,
        "the special item '$id' needs 'item'",
        "For example item: {material: PAPER, name: \"<white>White Scroll\"}"
      )
      return null
    }
    val spec = specs.parse(itemNode, "items.$id", diagnostics) ?: return null
    val statRaw = if (fields.present("stat")) fields.string("stat", "").trim().lowercase(Locale.ROOT) else null
    val stat = statRaw?.let { raw ->
      Stat.find(raw) ?: run {
        fields.fail(node.get("stat"), "'$raw' is not a tracker stat", Suggestions.hintOrList(raw, Stat.KEYS))
        null
      }
    }
    if (kind == SpecialKind.TRACKER && stat == null && statRaw == null) {
      fields.fail(node, "the tracker '$id' needs 'stat'", "Use one of ${Stat.KEYS.joinToString(", ")}")
    }
    val rewards = rewards(node.get("rewards"), fields)
    if (kind == SpecialKind.BOX && rewards.isEmpty()) {
      fields.fail(
        node,
        "the box '$id' needs 'rewards'",
        "For example rewards: [{give: \"deltaenchants:random-book/rare\"}]"
      )
    }
    val blacklist = fields.strings("blacklist").orEmpty().mapNotNull { pattern ->
      runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrElse {
        fields.fail(node.get("blacklist"), "'$pattern' is not a valid pattern")
        null
      }
    }
    val special = SpecialItem(
      id = id,
      kind = kind,
      item = spec,
      value = fields.range("value", 0, 100_000_000),
      rarities = fields.strings("rarities").orEmpty().map { it.lowercase(Locale.ROOT) }.toSet(),
      appliesTo = fields.strings("applies-to").orEmpty(),
      success = fields.rate("success") ?: Rate.ALWAYS,
      destroy = fields.rate("destroy") ?: Rate.NEVER,
      consume = fields.bool("consume", true),
      max = fields.int("max", 0, 0..255),
      stat = stat,
      format = fields.string("format", " <light_purple>[<aqua>%count%</aqua>]"),
      rewards = rewards,
      colors = fields.bool("colors", true),
      blacklist = blacklist,
      lowerDestroy = fields.bool("lower-destroy", false),
    )
    return special.takeIf { fields.valid }
  }

  private fun rewards(node: ConfigNode?, owner: Fields): List<Reward> {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return emptyList()
    }
    if (!node.isList) {
      owner.fail(node, "'rewards' must be a list like [{give: \"deltaenchants:item/magic-dust\", weight: 3}]")
      return emptyList()
    }
    val result = ArrayList<Reward>()
    for (element in node.elements()) {
      if (element.isScalar) {
        result += Reward(1, element.text().orEmpty().trim(), 1)
        continue
      }
      if (!element.isMap) {
        owner.fail(element, "each reward must be text or a section with give, weight and amount")
        continue
      }
      val fields = Fields(element, diagnostics)
      fields.keys(listOf("give", "weight", "amount"), "a reward")
      val give = fields.string("give", "").trim()
      if (give.isEmpty()) {
        fields.fail(element, "a reward needs 'give'")
      }
      result += Reward(fields.int("weight", 1, 1..1_000_000), give, fields.int("amount", 1, 1..64))
      if (!fields.valid) {
        owner.invalidate()
      }
    }
    return result
  }

  private fun display(node: ConfigNode?): MarkDisplay {
    if (node == null || !node.isMap) {
      return MarkDisplay(null, null, null, emptyMap())
    }
    val fields = Fields(node, diagnostics)
    fields.keys(listOf("protected", "holy", "slots", "trackers"), "'display'")
    val trackers = LinkedHashMap<Stat, String>()
    val section = fields.child("trackers")
    if (section != null && section.isMap) {
      val nested = Fields(section, diagnostics)
      nested.keys(Stat.KEYS, "'display.trackers'")
      for (stat in Stat.entries) {
        if (nested.present(stat.key)) {
          trackers[stat] = nested.string(stat.key, "")
        }
      }
    }
    return MarkDisplay(
      protection = if (fields.present("protected")) fields.string("protected", "") else null,
      holy = if (fields.present("holy")) fields.string("holy", "") else null,
      slots = if (fields.present("slots")) fields.string("slots", "") else null,
      trackers = trackers,
    )
  }

  companion object {

    private val ID = Regex("[a-z0-9_-]+")
    val ROOT_KEYS = listOf("enabled", "items", "display", "souls")
    val ITEM_KEYS = listOf(
      "kind", "item", "value", "rarities", "applies-to", "success", "destroy", "consume", "max", "stat",
      "format", "rewards", "colors", "blacklist", "lower-destroy"
    )
  }
}
