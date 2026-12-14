package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.definition.Fields
import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/**
 * One thing a kit gives: an item id like deltaenchants:random-book/rare
 * or a full item, and how many.
 */
data class KitEntry(val give: String?, val item: ItemSpec?, val amount: Int)

/**
 * A kit from kits/: its name and icon in the menu, the time players wait
 * between claims, the permission it needs and what it gives.
 */
data class Kit(
  val id: String,
  val name: String,
  val icon: ItemSpec?,
  val cooldown: Long,
  val permission: String?,
  val entries: List<KitEntry>,
) {

  /**
   * Where the time of the next claim is stored on the player.
   */
  val mark: NamespacedKey = NamespacedKey(Marks.NAMESPACE, "kit_" + id.replace('-', '_'))
}

class KitReader(private val specs: ItemSpecs, private val folder: Path, private val diagnostics: Diagnostics) {

  fun read(): Map<String, Kit> {
    val directory = folder.resolve(FOLDER)
    if (!Files.isDirectory(directory)) {
      return emptyMap()
    }
    val result = LinkedHashMap<String, Kit>()
    val files = Files.list(directory).use { stream -> stream.filter { it.extension == "yml" }.sorted().toList() }
    for (file in files) {
      val id = file.nameWithoutExtension.lowercase(Locale.ROOT)
      if (!ID.matches(id)) {
        diagnostics.error(
          SourcePosition.of("$FOLDER/${file.fileName}", id, -1), "'$id' is not a valid kit id",
          "Name the file with lowercase letters, numbers, '-' or '_'"
        )
        continue
      }
      val root = YamlConfigNode.load(file, diagnostics) ?: continue
      kit(id, root)?.let { result[id] = it }
    }
    return result
  }

  private fun kit(id: String, root: ConfigNode): Kit? {
    val fields = Fields(root, diagnostics)
    fields.keys(KEYS, "a kit")
    val cooldownRaw = fields.string("cooldown", "0").trim()
    val cooldown = Durations.parse(cooldownRaw) ?: run {
      fields.fail(root.get("cooldown"), "'$cooldownRaw' is not a time", "Write it like 30m, 12h, 1d or 1d12h")
      0L
    }
    val permission =
      when (val raw = if (fields.present("permission")) root.get("permission")?.text()?.trim() else "true") {
        null, "", "false", "none" -> null
        "true" -> PERMISSION_PREFIX + id
        else -> raw
      }
    val icon = fields.child("icon")?.let { specs.parse(it, "kits.$id.icon", diagnostics) }
    val entries = entries(id, root.get("items"), fields)
    if (entries.isEmpty()) {
      fields.fail(
        root,
        "the kit '$id' needs 'items'",
        "For example items: [\"deltaenchants:random-book/rare\", \"DIAMOND 4\"]"
      )
    }
    return Kit(id, fields.string("name", id), icon, cooldown, permission, entries).takeIf { fields.valid }
  }

  private fun entries(id: String, node: ConfigNode?, owner: Fields): List<KitEntry> {
    if (node == null || node.kind() == NodeKind.EMPTY) {
      return emptyList()
    }
    if (!node.isList) {
      owner.fail(node, "'items' must be a list")
      return emptyList()
    }
    val result = ArrayList<KitEntry>()
    for ((index, element) in node.elements().withIndex()) {
      if (element.isScalar) {
        val parts = element.text().orEmpty().trim().split(Regex("\\s+"))
        val amount = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size > 2 || parts.size == 2 && (amount == null || amount < 1)) {
          owner.fail(
            element,
            "'${element.text()}' is not a kit item",
            "Write an id and an optional amount, like DIAMOND 4"
          )
          continue
        }
        result += KitEntry(parts[0], null, amount ?: 1)
        continue
      }
      if (!element.isMap) {
        owner.fail(element, "each kit item must be text or a section with 'give' or 'item'")
        continue
      }
      val fields = Fields(element, diagnostics)
      fields.keys(listOf("give", "item", "amount"), "a kit item")
      val give = if (fields.present("give")) fields.string("give", "").trim() else null
      val item = fields.child("item")?.let { specs.parse(it, "kits.$id.items.$index", diagnostics) }
      if (give == null && !fields.present("item")) {
        fields.fail(element, "a kit item needs 'give' or 'item'")
      }
      result += KitEntry(give, item, fields.int("amount", 1, 1..6400))
      if (!fields.valid) {
        owner.invalidate()
      }
    }
    return result
  }

  companion object {

    const val FOLDER = "kits"
    const val PERMISSION_PREFIX = "deltaenchants.kit."
    private val ID = Regex("[a-z0-9_-]+")
    val KEYS = listOf("name", "icon", "cooldown", "permission", "items")
  }
}

class Kits(private val specs: ItemSpecs, private val gifts: Gifts) {

  @Volatile
  var kits: Map<String, Kit> = emptyMap()

  sealed interface Claim

  object Claimed : Claim

  object NoPermission : Claim

  class Waiting(val millis: Long) : Claim

  fun allowed(player: Player, kit: Kit): Boolean = kit.permission == null || player.hasPermission(kit.permission)

  fun remaining(player: Player, kit: Kit): Long {
    val next = player.persistentDataContainer.get(kit.mark, PersistentDataType.LONG) ?: return 0
    return (next - System.currentTimeMillis()).coerceAtLeast(0)
  }

  fun claim(player: Player, kit: Kit): Claim {
    if (!allowed(player, kit)) {
      return NoPermission
    }
    val left = remaining(player, kit)
    if (left > 0) {
      return Waiting(left)
    }
    if (kit.cooldown > 0) {
      player.persistentDataContainer.set(kit.mark, PersistentDataType.LONG, System.currentTimeMillis() + kit.cooldown)
    }
    give(player, kit)
    return Claimed
  }

  fun give(player: Player, kit: Kit) {
    for (entry in kit.entries) {
      items(entry, player).forEach { gifts.give(player, it) }
    }
  }

  fun reset(player: Player, kit: Kit) {
    player.persistentDataContainer.remove(kit.mark)
  }

  private fun items(entry: KitEntry, player: Player): List<ItemStack> {
    val first = build(entry, player) ?: return emptyList()
    if (first.maxStackSize > 1) {
      return split(first, first.amount * entry.amount)
    }
    return listOf(first) + (1 until entry.amount).mapNotNull { build(entry, player) }
  }

  private fun build(entry: KitEntry, player: Player): ItemStack? =
    entry.item?.build(specs.context(player)) ?: entry.give?.let { gifts.create(it, 1, player) }

  private fun split(sample: ItemStack, total: Int): List<ItemStack> {
    val result = ArrayList<ItemStack>()
    var left = total
    while (left > 0) {
      val stack = sample.clone()
      stack.amount = left.coerceAtMost(sample.maxStackSize)
      left -= stack.amount
      result += stack
    }
    return result
  }
}

object Durations {

  private val PART = Regex("(\\d+)\\s*([smhdw])")
  private val UNITS = mapOf('s' to 1_000L, 'm' to 60_000L, 'h' to 3_600_000L, 'd' to 86_400_000L, 'w' to 604_800_000L)

  fun parse(raw: String): Long? {
    val text = raw.trim().lowercase(Locale.ROOT)
    text.toLongOrNull()?.let { return if (it >= 0) it * 1_000 else null }
    if (text.isEmpty() || PART.replace(text, "").isNotBlank()) {
      return null
    }
    return PART.findAll(text).sumOf { it.groupValues[1].toLong() * UNITS.getValue(it.groupValues[2][0]) }
  }

  fun format(millis: Long): String {
    var seconds = (millis + 999) / 1_000
    val days = seconds / 86_400
    seconds %= 86_400
    val hours = seconds / 3_600
    seconds %= 3_600
    val minutes = seconds / 60
    seconds %= 60
    val parts = ArrayList<String>()
    if (days > 0) parts += "${days}d"
    if (hours > 0) parts += "${hours}h"
    if (minutes > 0) parts += "${minutes}m"
    if (seconds > 0 || parts.isEmpty()) parts += "${seconds}s"
    return parts.joinToString(" ")
  }
}
