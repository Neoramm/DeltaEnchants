package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.engine.EnchantHolder
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.deltaenchants.message.RichTexts
import io.github.neoramm.triggerengine.core.api.NumberKey
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.paper.lasting.PassiveOwner
import io.papermc.paper.event.entity.EntityEquipmentChangedEvent
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class SetTracker(
  private val specs: ItemSpecs,
  private val texts: RichTexts,
  private val enabled: () -> Boolean,
) : Listener {

  @Volatile
  var sets: Map<String, ArmorSet> = emptyMap()
    set(value) {
      field = value
      worn.clear()
    }

  private val worn = ConcurrentHashMap<UUID, Map<String, Int>>()

  fun worn(player: Player, set: String): Int {
    if (!enabled()) {
      return 0
    }
    return (worn[player.uniqueId] ?: refresh(player, false))[set] ?: 0
  }

  fun create(set: String, piece: String, viewer: Player?): ItemStack? {
    val found = sets[set.lowercase(Locale.ROOT)] ?: return null
    val spec = found.pieces[piece.lowercase(Locale.ROOT)] ?: return null
    val item = spec.item.build(specs.context(viewer))
    item.editPersistentDataContainer { it.set(Marks.SET, PersistentDataType.STRING, "${found.id}/${spec.id}") }
    return item
  }

  fun refresh(player: Player, announce: Boolean): Map<String, Int> {
    val counts = count(player)
    val before = worn.put(player.uniqueId, counts)
    if (announce && before != null && enabled()) {
      for (set in sets.values) {
        val was = (before[set.id] ?: 0) >= set.required
        val now = (counts[set.id] ?: 0) >= set.required
        val message = when {
          now && !was -> set.equipped
          was && !now -> set.unequipped
          else -> null
        }
        if (!message.isNullOrBlank()) {
          player.sendMessage(texts.render(message, player))
        }
      }
    }
    return counts
  }

  private fun count(player: Player): Map<String, Int> {
    val current = sets
    if (current.isEmpty()) {
      return emptyMap()
    }
    val found = HashMap<String, MutableSet<String>>()
    val equipment = player.equipment
    for (slot in SLOTS) {
      val item = equipment.getItem(slot)
      if (item.isEmpty) {
        continue
      }
      val mark = item.persistentDataContainer.get(Marks.SET, PersistentDataType.STRING) ?: continue
      val set = current[mark.substringBefore('/')] ?: continue
      val piece = set.pieces[mark.substringAfter('/', "")] ?: continue
      if (slot in piece.slot.slots) {
        found.getOrPut(set.id) { HashSet() } += piece.id
      }
    }
    return found.mapValues { it.value.size }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onEquip(event: EntityEquipmentChangedEvent) {
    val player = event.entity as? Player ?: return
    if (sets.isNotEmpty()) {
      refresh(player, true)
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onJoin(event: PlayerJoinEvent) {
    refresh(event.player, false)
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onQuit(event: PlayerQuitEvent) {
    worn.remove(event.player.uniqueId)
  }

  companion object {

    private val SLOTS = listOf(
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HAND,
      EquipmentSlot.OFF_HAND
    )
  }
}

class SetHolder(private val set: ArmorSet, private val keys: EnchantKeys, private val tracker: SetTracker) :
  TriggerHolder, PassiveOwner {

  override fun id(): String = PREFIX + set.id

  override fun passiveOwner(): String = EnchantHolder.NAMESPACE

  override fun bind(ctx: TriggerContext): Boolean {
    val player = ctx.get(keys.paper.player()) ?: return false
    val pieces = tracker.worn(player, set.id)
    if (pieces < set.required) {
      return false
    }
    ctx.setNumber(keys.level, pieces.toDouble())
    return true
  }

  override fun provides(key: NumberKey): Boolean = key === keys.level

  override fun placeholderInstance(ctx: TriggerContext, create: Boolean): Any? = ctx.get(keys.paper.player())?.uniqueId

  companion object {

    const val PREFIX = "set-"
  }
}
