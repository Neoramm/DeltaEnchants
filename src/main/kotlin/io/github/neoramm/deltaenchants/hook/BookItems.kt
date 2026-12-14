package io.github.neoramm.deltaenchants.hook

import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.extras.SetTracker
import io.github.neoramm.deltaenchants.extras.SpecialItems
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.triggerengine.core.api.ContextKey
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.paper.item.ExternalItemProvider
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.*

class BookItems(
  private val catalog: EnchantCatalog,
  private val books: Books,
  private val player: ContextKey<Player>,
  private val specials: SpecialItems? = null,
  private val sets: SetTracker? = null,
) : ExternalItemProvider {

  override fun getNamespace(): String = DefinitionReader.NAMESPACE

  override fun cacheable(): Boolean = false

  override fun createItem(id: String, ctx: TriggerContext): Optional<ItemStack> {
    val parts = id.trim().lowercase(Locale.ROOT).split('/')
    val viewer = ctx.get(player)
    return Optional.ofNullable(
      when (parts[0]) {
      BOOK -> {
        val enchant = parts.getOrNull(1)?.let(catalog::find)
        val level = parts.getOrNull(2)?.toIntOrNull() ?: 1
        enchant?.let { books.create(it, level.coerceIn(1, MAX_LEVEL), viewer) }
      }

      ITEM -> parts.getOrNull(1)?.let { specials?.create(it, 1, parts.getOrNull(2)?.toDoubleOrNull(), viewer) }
      SET -> if (parts.size == 3) sets?.create(parts[1], parts[2], viewer) else null
      RANDOM -> {
        val rarity = parts.getOrNull(1)?.takeIf { it != ANY }
        books.random(rarity, null)?.let { (enchant, level) -> books.create(enchant, level, viewer) }
      }

      else -> null
    })
  }

  override fun getBaseMaterial(id: String): Optional<Material> {
    val lower = id.lowercase(Locale.ROOT)
    return Optional.of(if (lower.startsWith("$ITEM/") || lower.startsWith("$SET/")) Material.PAPER else Material.ENCHANTED_BOOK)
  }

  override fun getItemIds(): Set<String> {
    val ids = LinkedHashSet<String>()
    ids += RANDOM
    catalog.rarities.keys.forEach { ids += "$RANDOM/$it" }
    catalog.enchants.forEach { ids += "$BOOK/${it.id}" }
    specials?.specials?.items?.keys?.forEach { ids += "$ITEM/$it" }
    sets?.sets?.values?.forEach { set -> set.pieces.keys.forEach { ids += "$SET/${set.id}/$it" } }
    return ids
  }

  companion object {

    const val BOOK = "book"
    const val RANDOM = "random-book"
    const val ITEM = "item"
    const val SET = "set"
    private const val ANY = "any"
    private const val MAX_LEVEL = 255
  }
}
