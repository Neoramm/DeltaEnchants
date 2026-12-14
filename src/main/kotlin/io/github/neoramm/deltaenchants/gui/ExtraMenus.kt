package io.github.neoramm.deltaenchants.gui

import io.github.neoramm.deltaenchants.apply.Payments
import io.github.neoramm.deltaenchants.definition.ApplyPrice
import io.github.neoramm.deltaenchants.definition.Fields
import io.github.neoramm.deltaenchants.definition.Prices
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.deltaenchants.extras.Durations
import io.github.neoramm.deltaenchants.extras.Gifts
import io.github.neoramm.deltaenchants.extras.Kit
import io.github.neoramm.deltaenchants.extras.Kits
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.RichTexts
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.runtime.TriggerEngine
import io.github.neoramm.triggerengine.paper.gui.*
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.nio.file.Files
import java.nio.file.Path

class ExtraMenus(
  engine: TriggerEngine,
  keys: EnchantKeys,
  private val kits: Kits,
  private val gifts: Gifts,
  private val payments: Payments,
  private val texts: RichTexts,
  private val service: MenuService,
  private val messages: () -> Messages,
) {

  data class Offer(val icon: ItemSpec, val give: String, val amount: Int, val price: ApplyPrice)

  class Loaded(val enchanter: ShapedMenu<Unit>?, val kits: ShapedMenu<Unit>?)

  @Volatile
  private var current = Loaded(null, null)

  val enchanterKit: MenuKit<Unit> = MenuKit.builder<Unit>("menus.enchanter", engine, keys.passive)
    .title("Enchanter")
    .context { ctx, player, _ -> ctx.set(keys.paper.player(), player) }
    .replacements(::pages)
    .content(OFFERS, offers())
    .build()

  val kitsKit: MenuKit<Unit> = MenuKit.builder<Unit>("menus.kits", engine, keys.passive)
    .title("Kits")
    .context { ctx, player, _ -> ctx.set(keys.paper.player(), player) }
    .replacements(::pages)
    .content(KITS, kitContent())
    .build()

  fun load(folder: Path, diagnostics: Diagnostics): Loaded {
    val enchanter = folder.resolve("$ENCHANTER.yml").takeIf(Files::exists)?.let { enchanterKit.load(it, diagnostics) }
    val kitMenu = folder.resolve("$KITS.yml").takeIf(Files::exists)?.let { kitsKit.load(it, diagnostics) }
    return Loaded(enchanter, kitMenu)
  }

  fun publish(loaded: Loaded) {
    current = loaded
  }

  fun openEnchanter(player: Player): Boolean {
    val menu = current.enchanter ?: return false
    service.open(player, menu, Unit)
    return true
  }

  fun openKits(player: Player): Boolean {
    val menu = current.kits ?: return false
    service.open(player, menu, Unit)
    return true
  }

  fun claim(player: Player, kit: Kit) {
    when (val claim = kits.claim(player, kit)) {
      Kits.Claimed -> {
        messages().send(player, "kit-claimed", "kit" to StaticTexts.render(kit.name))
        player.playSound(player, Sound.ENTITY_ITEM_PICKUP, 1f, 1f)
      }

      Kits.NoPermission -> messages().send(player, "kit-permission", "kit" to StaticTexts.render(kit.name))
      is Kits.Waiting -> messages().send(
        player, "kit-cooldown", "kit" to StaticTexts.render(kit.name),
        "time" to Component.text(Durations.format(claim.millis))
      )
    }
  }

  private fun offers(): ContentFactory<Unit> = object : ContentFactory<Unit> {

    override fun keys(): List<String> = listOf(OFFERS, OFFER_LORE)

    override fun create(root: ConfigNode, kit: MenuKit<Unit>, diagnostics: Diagnostics): PagedContent<Unit>? {
      val lines = lines(root, OFFER_LORE, diagnostics) ?: return null
      val node = root.get(OFFERS)
      if (node == null || !MenuKit.present(node)) {
        return PagedContent { emptyList() }
      }
      if (!node.isList) {
        diagnostics.error(node.position(), "'$OFFERS' must be a list of offers with item, give and price")
        return null
      }
      val ctx = kit.parseContext(kit.scope(".$OFFERS"), diagnostics)
      val offers = ArrayList<Offer>()
      var valid = true
      for (element in node.elements()) {
        if (!element.isMap) {
          diagnostics.error(element.position(), "each offer must be a section with item, give and price")
          valid = false
          continue
        }
        val fields = Fields(element, diagnostics)
        fields.keys(listOf("item", "give", "amount", "price"), "an offer")
        val give = fields.string("give", "").trim()
        if (give.isEmpty()) {
          fields.fail(element, "an offer needs 'give'", "For example give: \"deltaenchants:random-book/rare\"")
        }
        val itemNode = fields.child("item")
        if (itemNode == null) {
          fields.fail(element, "an offer needs 'item', the icon shown in the menu")
        }
        val icon = itemNode?.let { kit.item(it, ctx) }
        val price = Prices.read(element.get("price"), diagnostics)
        val amount = fields.int("amount", 1, 1..64)
        if (icon == null || !fields.valid) {
          valid = false
          continue
        }
        offers += Offer(icon, give, amount, price)
      }
      if (!valid) {
        return null
      }
      return PagedContent { session -> offers.map { offer -> offerEntry(session, offer, lines) } }
    }
  }

  private fun offerEntry(session: MenuSession<Unit>, offer: Offer, lines: List<String>): MenuEntry<Unit> {
    val player = session.player()
    val icon = offer.icon.build(session.context())
    val price = payments.describe(offer.price, messages())
    append(icon, lines.map { texts.lore(it, player, "price" to price, "amount" to Component.text(offer.amount)) })
    return MenuEntry(icon) { click -> buy(click.player(), offer) }
  }

  private fun buy(player: Player, offer: Offer) {
    val item = gifts.create(offer.give, offer.amount, player)
    if (item == null) {
      player.sendMessage(Component.text("This offer gives '${offer.give}', which is not an item; check menus/enchanter.yml"))
      return
    }
    if (!payments.affordable(player, offer.price)) {
      messages().send(player, "enchanter-price", "price" to payments.describe(offer.price, messages()))
      player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f)
      return
    }
    payments.charge(player, offer.price)
    gifts.give(player, item)
    messages().send(player, "enchanter-bought", "name" to item.effectiveName())
    player.playSound(player, Sound.ENTITY_VILLAGER_YES, 1f, 1f)
  }

  private fun kitContent(): ContentFactory<Unit> = object : ContentFactory<Unit> {

    override fun keys(): List<String> = listOf(KIT_LORE)

    override fun create(root: ConfigNode, kit: MenuKit<Unit>, diagnostics: Diagnostics): PagedContent<Unit>? {
      val lines = lines(root, KIT_LORE, diagnostics) ?: return null
      return PagedContent { session -> kits.kits.values.map { kitEntry(session, it, lines) } }
    }
  }

  private fun kitEntry(session: MenuSession<Unit>, kit: Kit, lines: List<String>): MenuEntry<Unit> {
    val player = session.player()
    val name = StaticTexts.render(kit.name)
    val icon = kit.icon?.build(session.context()) ?: ItemStack.of(Material.CHEST).also { stack ->
      stack.editMeta { it.displayName(name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)) }
    }
    val left = kits.remaining(player, kit)
    val time = when {
      !kits.allowed(player, kit) -> messages().get(player, "kit-locked")
      left > 0 -> Component.text(Durations.format(left))
      else -> messages().get(player, "kit-ready")
    }
    val cooldown = Component.text(if (kit.cooldown > 0) Durations.format(kit.cooldown) else "-")
    append(icon, lines.map { texts.lore(it, player, "kit" to name, "time" to time, "value" to cooldown) })
    return MenuEntry(icon) { click ->
      claim(click.player(), kit)
      click.session().reopen()
    }
  }

  private fun lines(root: ConfigNode, key: String, diagnostics: Diagnostics): List<String>? {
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
    return items.map { it.text() ?: "" }
  }

  private fun append(item: ItemStack, lines: List<Component>) {
    if (lines.isEmpty()) {
      return
    }
    item.editMeta { meta -> meta.lore((meta.lore() ?: emptyList()) + lines) }
  }

  private fun pages(session: MenuSession<Unit>): Map<String, Component> =
    mapOf("page" to Component.text(session.page() + 1), "pages" to Component.text(session.pages()))

  companion object {

    const val ENCHANTER = "enchanter"
    const val KITS = "kits"
    private const val OFFERS = "offers"
    private const val OFFER_LORE = "offer-lore"
    private const val KIT_LORE = "kit-lore"
  }
}
