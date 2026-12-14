package io.github.neoramm.deltaenchants.enchant

import io.github.neoramm.deltaenchants.definition.*
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import org.bukkit.craftbukkit.CraftRegistry
import java.util.*
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment
import org.bukkit.enchantments.Enchantment as BukkitEnchantment

class EnchantCatalog private constructor(val enchants: List<DeltaEnchant>, val rarities: Map<String, Rarity>) {

  private val byValue = IdentityHashMap<NmsEnchantment, DeltaEnchant>()
  private val byId = LinkedHashMap<String, DeltaEnchant>()

  init {
    for (enchant in enchants) {
      byValue[enchant.holder.value()] = enchant
      byId[enchant.id] = enchant
    }
  }

  @Volatile
  var types: Map<String, EnchantType> = mapOf(TypeReader.FALLBACK.id to TypeReader.FALLBACK)
    private set

  @Volatile
  var books: BookStyle = BookStyle.VANILLA
    private set

  @Volatile
  private var vanilla: Map<NmsEnchantment, VanillaInfo> = emptyMap()

  @Volatile
  internal var mobChancesPartial: Boolean = true
    private set

  val size: Int
    get() = enchants.size

  fun configure(types: Map<String, EnchantType>, books: BookStyle, vanilla: Map<NmsEnchantment, VanillaInfo>) {
    this.types = types
    this.books = books
    this.vanilla = IdentityHashMap(vanilla)
    mobChancesPartial = enchants.any { it.rules.chance(Source.MOB_EQUIPMENT) < 100.0 }
  }

  fun vanilla(value: NmsEnchantment): VanillaInfo? = vanilla[value]

  fun type(holder: Holder<NmsEnchantment>): EnchantType {
    val value = holder.value()
    return find(value)?.rules?.type ?: vanilla[value]?.type ?: types.values.first()
  }

  fun removable(holder: Holder<NmsEnchantment>): Boolean {
    val value = holder.value()
    return find(value)?.rules?.removable ?: vanilla[value]?.removable ?: true
  }

  val ids: Set<String>
    get() = byId.keys

  fun find(value: NmsEnchantment): DeltaEnchant? = byValue[value]

  fun find(bukkit: BukkitEnchantment): DeltaEnchant? =
    if (bukkit.key.namespace == DefinitionReader.NAMESPACE) byId[bukkit.key.key] else null

  fun find(id: String): DeltaEnchant? = byId[id.lowercase(Locale.ROOT).removePrefix("${DefinitionReader.NAMESPACE}:")]

  companion object {

    internal fun of(enchants: List<DeltaEnchant>, rarities: Map<String, Rarity>): EnchantCatalog =
      EnchantCatalog(enchants, rarities)

    fun resolve(definitions: Definitions, warn: (String) -> Unit): EnchantCatalog {
      val registry = CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT)
      val enchants = ArrayList<DeltaEnchant>()
      for (definition in definitions.enchants.values) {
        val key = ResourceKey.create(
          Registries.ENCHANTMENT,
          Identifier.fromNamespaceAndPath(definition.key.namespace(), definition.key.value())
        )
        val holder = registry.get(key).orElse(null)
        if (holder == null) {
          warn("Enchantment '${definition.id}' is not in the registry; restart the server to register it")
          continue
        }
        enchants += DeltaEnchant(enchants.size, definition, holder)
      }
      return EnchantCatalog(enchants, definitions.rarities)
    }
  }
}
