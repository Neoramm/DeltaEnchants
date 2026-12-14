package io.github.neoramm.deltaenchants.extras

import org.bukkit.NamespacedKey
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.*
import net.minecraft.world.item.ItemStack as NmsItemStack

/**
 * Counter a tracker keeps on an item: kills of players or mobs,
 * broken blocks, caught fish, or souls that enchantments can spend.
 */
enum class Stat(val key: String) {
  PLAYER_KILLS("player-kills"),
  MOB_KILLS("mob-kills"),
  BLOCKS("blocks"),
  FISH("fish"),
  SOULS("souls");

  val mark: NamespacedKey = NamespacedKey(Marks.NAMESPACE, "track_" + key.replace('-', '_'))

  companion object {

    val KEYS: List<String> = entries.map { it.key }

    fun find(key: String): Stat? = entries.firstOrNull { it.key == key.lowercase(Locale.ROOT) }
  }
}

object Marks {

  const val NAMESPACE = "deltaenchants"
  val SPECIAL = NamespacedKey(NAMESPACE, "special")
  val VALUE = NamespacedKey(NAMESPACE, "special_value")
  val PROTECTED = NamespacedKey(NAMESPACE, "protected")
  val HOLY = NamespacedKey(NAMESPACE, "holy")
  val SLOTS = NamespacedKey(NAMESPACE, "slots")
  val TRANSMOG = NamespacedKey(NAMESPACE, "transmog_name")
  val SET = NamespacedKey(NAMESPACE, "set")

  fun special(item: ItemStack?): String? =
    if (item == null || item.isEmpty) null else item.persistentDataContainer.get(SPECIAL, PersistentDataType.STRING)

  fun value(item: ItemStack): Double = item.persistentDataContainer.get(VALUE, PersistentDataType.DOUBLE) ?: 0.0

  fun flag(item: ItemStack, key: NamespacedKey): Boolean = item.persistentDataContainer.has(key)

  fun slots(item: ItemStack): Int = item.persistentDataContainer.get(SLOTS, PersistentDataType.INTEGER) ?: 0

  fun slots(stack: NmsItemStack): Int = if (stack.isEmpty) 0 else slots(CraftItemStack.asCraftMirror(stack))

  fun count(item: ItemStack, stat: Stat): Long? = item.persistentDataContainer.get(stat.mark, PersistentDataType.LONG)

  fun add(item: ItemStack, stat: Stat, amount: Long): Long? {
    val current = count(item, stat) ?: return null
    val next = (current + amount).coerceAtLeast(0)
    item.editPersistentDataContainer { it.set(stat.mark, PersistentDataType.LONG, next) }
    return next
  }

  fun count(stack: NmsItemStack, stat: Stat): Long? =
    if (stack.isEmpty) null else count(CraftItemStack.asCraftMirror(stack), stat)

  fun add(stack: NmsItemStack, stat: Stat, amount: Long): Long? =
    if (stack.isEmpty) null else add(CraftItemStack.asCraftMirror(stack), stat, amount)
}
