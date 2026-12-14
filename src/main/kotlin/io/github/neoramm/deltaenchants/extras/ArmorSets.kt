package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.definition.Fields
import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.LoadSession
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import org.bukkit.inventory.EquipmentSlot
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

/**
 * Where a piece of a set counts as worn: an armor slot,
 * the main hand, the off hand or either hand.
 */
enum class PieceSlot(val key: String, val slots: Set<EquipmentSlot>) {
  HEAD("head", setOf(EquipmentSlot.HEAD)),
  CHEST("chest", setOf(EquipmentSlot.CHEST)),
  LEGS("legs", setOf(EquipmentSlot.LEGS)),
  FEET("feet", setOf(EquipmentSlot.FEET)),
  HAND("hand", setOf(EquipmentSlot.HAND)),
  OFF_HAND("off-hand", setOf(EquipmentSlot.OFF_HAND)),
  HANDS("hands", setOf(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND));

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    fun find(key: String): PieceSlot? = entries.firstOrNull { it.key == key.lowercase(Locale.ROOT) }
  }
}

/**
 * One piece of a set: the item players get and the slot
 * where it has to be to count.
 */
data class SetPiece(val id: String, val slot: PieceSlot, val item: ItemSpec)

/**
 * An armor set or custom weapon from sets/: its pieces, how many must be
 * worn for the bonus and the messages when the bonus starts and ends.
 */
data class ArmorSet(
  val id: String,
  val name: String,
  val required: Int,
  val pieces: Map<String, SetPiece>,
  val equipped: String?,
  val unequipped: String?,
)

class SetReader(
  private val specs: ItemSpecs,
  private val folder: Path,
  private val session: LoadSession,
  private val holder: (ArmorSet) -> TriggerHolder,
) {

  private val diagnostics = session.diagnostics()

  fun read(): Map<String, ArmorSet> {
    val directory = folder.resolve(FOLDER)
    if (!Files.isDirectory(directory)) {
      return emptyMap()
    }
    val result = LinkedHashMap<String, ArmorSet>()
    val files = Files.list(directory).use { stream -> stream.filter { it.extension == "yml" }.sorted().toList() }
    for (file in files) {
      val id = file.nameWithoutExtension.lowercase(Locale.ROOT)
      if (!ID.matches(id)) {
        diagnostics.error(
          SourcePosition.of("$FOLDER/${file.fileName}", id, -1), "'$id' is not a valid set id",
          "Name the file with lowercase letters, numbers, '-' or '_'"
        )
        continue
      }
      val root = YamlConfigNode.load(file, diagnostics) ?: continue
      val set = set(id, root) ?: continue
      result[id] = set
      session.add(root.get("triggers"), root.get("placeholders"), holder(set))
    }
    return result
  }

  private fun set(id: String, root: ConfigNode): ArmorSet? {
    val fields = Fields(root, diagnostics)
    fields.keys(KEYS, "a set")
    val pieces = LinkedHashMap<String, SetPiece>()
    val section = fields.child("pieces")
    if (section == null || !section.isMap || section.keys().isEmpty()) {
      fields.fail(
        root,
        "the set '$id' needs 'pieces'",
        "For example pieces: {helmet: {slot: head, item: {material: DIAMOND_HELMET}}}"
      )
      return null
    }
    for (key in section.keys()) {
      val pieceId = key.lowercase(Locale.ROOT)
      val node = section.get(key) ?: continue
      if (!ID.matches(pieceId) || !node.isMap) {
        fields.fail(node, "'$key' must be a piece with 'slot' and 'item'")
        continue
      }
      val pieceFields = Fields(node, diagnostics)
      pieceFields.keys(listOf("slot", "item"), "a set piece")
      val slotRaw = pieceFields.string("slot", "").trim().lowercase(Locale.ROOT)
      val slot = PieceSlot.find(slotRaw) ?: run {
        pieceFields.fail(
          node.get("slot") ?: node,
          "'$slotRaw' is not a slot for a set piece",
          Suggestions.hintOrList(slotRaw, PieceSlot.KEYS)
        )
        null
      }
      val itemNode = pieceFields.child("item")
      if (itemNode == null) {
        pieceFields.fail(node, "the piece '$pieceId' needs 'item'")
      }
      val spec = itemNode?.let { specs.parse(it, "sets.$id.$pieceId", diagnostics) }
      if (slot != null && spec != null && pieceFields.valid) {
        pieces[pieceId] = SetPiece(pieceId, slot, spec)
      } else {
        fields.invalidate()
      }
    }
    val required = fields.int("required", pieces.size, 1..pieces.size.coerceAtLeast(1))
    val triggers = root.get("triggers")
    if (triggers == null || triggers.kind() == NodeKind.EMPTY) {
      diagnostics.warning(root.position(), "the set '$id' has no triggers, so wearing it does nothing")
    }
    return ArmorSet(
      id = id,
      name = fields.string("name", id),
      required = required,
      pieces = pieces,
      equipped = if (fields.present("equipped")) fields.string("equipped", "") else null,
      unequipped = if (fields.present("unequipped")) fields.string("unequipped", "") else null,
    ).takeIf { fields.valid }
  }

  companion object {

    const val FOLDER = "sets"
    private val ID = Regex("[a-z0-9_-]+")
    val KEYS = listOf("name", "required", "pieces", "equipped", "unequipped", "triggers", "placeholders")
  }
}
