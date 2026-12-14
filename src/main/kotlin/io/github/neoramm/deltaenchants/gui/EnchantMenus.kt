package io.github.neoramm.deltaenchants.gui

import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.RichTexts
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.runtime.TriggerEngine
import io.github.neoramm.triggerengine.paper.gui.*
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.TooltipDisplay
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.nio.file.Path

class EnchantMenus(
  engine: TriggerEngine,
  keys: EnchantKeys,
  private val catalog: EnchantCatalog,
  private val books: Books,
  private val texts: RichTexts,
  private val service: MenuService,
  private val messages: () -> Messages,
) {

  data class Filter(val rarity: String?, val item: ItemStack? = null, val type: String? = null)

  class Loaded(val list: ShapedMenu<Filter>, val info: ShapedMenu<DeltaEnchant>)

  @Volatile
  private var current: Loaded? = null

  val listKit: MenuKit<Filter> = MenuKit.builder<Filter>("menus.enchants", engine, keys.passive)
    .title("Enchantments")
    .context { ctx, player, _ -> ctx.set(keys.paper.player(), player) }
    .replacements { session ->
      pages(session) + ("rarity" to rarityLabel(session.state().rarity)) + ("type" to typeLabel(session.state().type))
    }
    .content("enchants", lore("enchant-lore") { session, lines -> enchantEntries(session, lines) })
    .action("filter") { click -> click.session().open(click.state().copy(rarity = nextRarity(click.state().rarity))) }
    .action("filter-type") { click -> click.session().open(click.state().copy(type = nextType(click.state().type))) }
    .build()

  val infoKit: MenuKit<DeltaEnchant> = MenuKit.builder<DeltaEnchant>("menus.enchant-info", engine, keys.passive)
    .title("%name%")
    .order(ShapedLayout.Order.PATH)
    .context { ctx, player, _ -> ctx.set(keys.paper.player(), player) }
    .replacements { session -> pages(session) + EnchantInfo.values(session.state()) }
    .content("levels", lore("level-lore") { session, lines -> levelEntries(session, lines) })
    .icon("enchant") { session, _ -> icon(session.state(), emptyList(), session.player()) }
    .icon("description") { session, icon ->
      icon.build(
        session,
        session.state().display.shown(session.state().maxLevel)
      )
    }
    .action("back") { click -> if (click.session().parent() != null) click.session().back() else open(click.player()) }
    .build()

  fun load(folder: Path, diagnostics: Diagnostics): Loaded? {
    val list = listKit.load(folder.resolve("$LIST.yml"), diagnostics)
    val info = infoKit.load(folder.resolve("$INFO.yml"), diagnostics)
    return if (list != null && info != null) Loaded(list, info) else null
  }

  fun publish(loaded: Loaded?) {
    if (loaded != null) {
      current = loaded
    }
  }

  fun open(player: Player) {
    val menus = current ?: return unavailable(player)
    service.open(player, menus.list, Filter(null))
  }

  fun openFor(player: Player, item: ItemStack) {
    val menus = current ?: return unavailable(player)
    service.open(player, menus.list, Filter(null, item.clone()))
  }

  fun openInfo(player: Player, enchant: DeltaEnchant) {
    val menus = current ?: return unavailable(player)
    service.open(player, menus.info, enchant)
  }

  private fun enchantEntries(session: MenuSession<Filter>, lines: List<String>): List<MenuEntry<Filter>> {
    val rarity = session.state().rarity
    val type = session.state().type
    return catalog.enchants
      .filter { rarity == null || it.definition.rarity.id == rarity }
      .filter { type == null || it.rules.type.id == type }
      .filter { enchant -> session.state().item?.let { enchant.bukkit.canEnchantItem(it) } ?: true }
      .sortedWith(compareBy({ -it.definition.rarity.order }, { it.display.plainName }))
      .map { enchant ->
        MenuEntry(icon(enchant, lines, session.player())) { click ->
          if (click.type().isShiftClick) {
            take(click.player(), enchant, enchant.maxLevel)
          } else {
            current?.info?.let { click.session().open(it, enchant) }
          }
        }
      }
  }

  private fun levelEntries(session: MenuSession<DeltaEnchant>, lines: List<String>): List<MenuEntry<DeltaEnchant>> {
    val enchant = session.state()
    return (1..enchant.maxLevel).map { level ->
      val book = books.create(enchant.holder, level, session.player(), true)
      val values = EnchantInfo.values(enchant) + arrayOf("level" to Component.text(level))
      book.editMeta { meta -> meta.lore(lines.map { texts.lore(it, session.player(), *values) }) }
      MenuEntry(book) { click -> take(click.player(), enchant, level) }
    }
  }

  private fun <S> lore(key: String, entries: (MenuSession<S>, List<String>) -> List<MenuEntry<S>>): ContentFactory<S> =
    object : ContentFactory<S> {

      override fun keys(): List<String> = listOf(key)

      override fun create(root: ConfigNode, kit: MenuKit<S>, diagnostics: Diagnostics): PagedContent<S>? {
        val node = root.get(key)
        val items = when {
          node == null || !MenuKit.present(node) -> emptyList()
          node.isList -> node.elements()
          else -> listOf(node)
        }
        if (items.any { !it.isScalar }) {
          diagnostics.error(node!!.position(), "'$key' must be a list of texts")
          return null
        }
        val lines = items.map { it.text() ?: "" }
        return PagedContent { session -> entries(session, lines) }
      }
    }

  private fun take(player: Player, enchant: DeltaEnchant, level: Int) {
    if (!player.hasPermission(TAKE_PERMISSION)) {
      return
    }
    player.inventory.addItem(books.create(enchant.holder, level, player, true)).values.forEach {
      player.world.dropItem(
        player.location,
        it
      )
    }
    messages().send(player, "menu-taken", "name" to enchant.bukkit.displayName(level))
  }

  private fun icon(enchant: DeltaEnchant, lore: List<String>, viewer: Player): ItemStack {
    val display = enchant.display
    val stack = if (display.icon == Material.ENCHANTED_BOOK) books.create(
      enchant.holder,
      enchant.maxLevel,
      viewer,
      true
    ) else ItemStack.of(display.icon)
    val values = EnchantInfo.values(enchant)
    stack.editMeta { meta ->
      meta.displayName(display.name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE))
      meta.lore(display.shown(enchant.maxLevel) + lore.map { texts.lore(it, viewer, *values) })
      meta.setEnchantmentGlintOverride(true)
    }
    stack.setData(
      DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay()
        .addHiddenComponents(DataComponentTypes.STORED_ENCHANTMENTS, DataComponentTypes.ENCHANTMENTS).build()
    )
    return stack
  }

  private fun nextRarity(rarity: String?): String? {
    val ids = catalog.rarities.keys.filter { id -> catalog.enchants.any { it.definition.rarity.id == id } }
    if (rarity == null) {
      return ids.firstOrNull()
    }
    val index = ids.indexOf(rarity)
    return if (index < 0 || index == ids.size - 1) null else ids[index + 1]
  }

  private fun nextType(type: String?): String? {
    val ids = catalog.types.keys.filter { id -> catalog.enchants.any { it.rules.type.id == id } }
    if (type == null) {
      return ids.firstOrNull()
    }
    val index = ids.indexOf(type)
    return if (index < 0 || index == ids.size - 1) null else ids[index + 1]
  }

  private fun typeLabel(type: String?): Component =
    type?.let { catalog.types[it] }?.let { StaticTexts.render(it.name) } ?: messages().get("menu-all")

  private fun rarityLabel(rarity: String?): Component =
    rarity?.let { catalog.rarities[it] }?.let { StaticTexts.render(it.color + it.name) } ?: messages().get("menu-all")

  private fun pages(session: MenuSession<*>): Map<String, Component> =
    mapOf("page" to Component.text(session.page() + 1), "pages" to Component.text(session.pages()))

  private fun unavailable(player: Player) {
    player.sendMessage(Component.text("DeltaEnchants menus have errors; check the console and the menus/ folder."))
  }

  companion object {

    const val LIST = "enchants"
    const val INFO = "enchant-info"
    const val TAKE_PERMISSION = "deltaenchants.menu.take"
  }
}
