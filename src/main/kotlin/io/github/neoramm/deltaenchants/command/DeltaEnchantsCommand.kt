package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.arguments.DoubleArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.tree.LiteralCommandNode
import io.github.neoramm.deltaenchants.apply.EnchantApplication
import io.github.neoramm.deltaenchants.display.DescriptionToggles
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.extras.Marks
import io.github.neoramm.deltaenchants.extras.SpecialItems
import io.github.neoramm.deltaenchants.extras.SpecialKind
import io.github.neoramm.deltaenchants.extras.Stat
import io.github.neoramm.deltaenchants.gui.EnchantInfo
import io.github.neoramm.deltaenchants.gui.EnchantMenus
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.migrate.AdvancedItems
import io.github.neoramm.triggerengine.core.compile.CompileResult
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.command.brigadier.argument.ArgumentTypes
import io.papermc.paper.registry.RegistryKey
import net.kyori.adventure.text.Component
import org.bukkit.craftbukkit.enchantments.CraftEnchantment
import org.bukkit.craftbukkit.entity.CraftLivingEntity
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

class DeltaEnchantsCommand(
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val books: Books,
  private val menu: EnchantMenus,
  private val messages: () -> Messages,
  private val reload: (callback: (CompileResult?) -> Unit) -> Unit,
  private val application: EnchantApplication? = null,
  private val toggles: DescriptionToggles? = null,
  private val changes: () -> List<String> = { emptyList() },
  private val advanced: AdvancedItems? = null,
  private val specials: SpecialItems? = null,
  private val extras: ((LiteralArgumentBuilder<CommandSourceStack>) -> Unit)? = null,
) {

  fun build(): LiteralCommandNode<CommandSourceStack> = root().also { extras?.invoke(it) }.build()

  private fun root(): LiteralArgumentBuilder<CommandSourceStack> = Commands.literal("deltaenchants")
    .requires { it.sender.hasPermission(USE) }
    .executes(::openMenu)
    .then(Commands.literal("menu").executes(::openMenu))
    .then(Commands.literal("item").executes(::openForItem))
    .then(Commands.literal("list").executes(::list))
    .then(
      Commands.literal("info").then(
        Commands.argument("enchantment", ArgumentTypes.resource(RegistryKey.ENCHANTMENT))
          .suggests { _, builder ->
            val typed = builder.remainingLowerCase
            catalog.enchants.map { it.key }
              .filter { it.startsWith(typed) || it.substringAfter(':').startsWith(typed) }
              .sorted()
              .forEach(builder::suggest)
            builder.buildFuture()
          }
          .executes(::info)
      )
    )
    .then(Commands.literal("descriptions").requires { it.sender.hasPermission(DESCRIPTIONS) }.executes(::descriptions))
    .then(
      admin("give").then(
      Commands.argument("players", ArgumentTypes.players()).then(
        Commands.argument("enchantment", ArgumentTypes.resource(RegistryKey.ENCHANTMENT))
          .executes { give(it, 1) }
          .then(
            Commands.argument("level", IntegerArgumentType.integer(1, ForceEnchantCommand.MAX_LEVEL))
              .executes { give(it, IntegerArgumentType.getInteger(it, "level")) }
          )
      )
    ))
    .then(
      admin("randombook").then(
        Commands.argument("players", ArgumentTypes.players())
        .executes { randomBook(it, null) }
        .then(
          Commands.argument("rarity", StringArgumentType.word())
            .suggests { _, builder ->
              catalog.rarities.keys.filter { it.startsWith(builder.remainingLowerCase) }.forEach(builder::suggest)
              builder.buildFuture()
            }
            .executes { randomBook(it, StringArgumentType.getString(it, "rarity")) }
        )
    ))
    .then(
      admin("apply").then(
      Commands.argument("enchantment", ArgumentTypes.resource(RegistryKey.ENCHANTMENT))
        .executes { apply(it, 1) }
        .then(
          Commands.argument("level", IntegerArgumentType.integer(1, ForceEnchantCommand.MAX_LEVEL))
            .executes { apply(it, IntegerArgumentType.getInteger(it, "level")) }
        )
    ))
    .then(
      admin("remove").then(
        Commands.argument("targets", ArgumentTypes.entities()).then(
          Commands.argument("enchantment", ArgumentTypes.resource(RegistryKey.ENCHANTMENT)).executes(::remove)
        )
      )
    )
    .then(
      admin("open").then(
        Commands.argument("players", ArgumentTypes.players())
          .executes { open(it, false) }
          .then(Commands.literal("item").executes { open(it, true) })
      )
    )
    .then(
      admin("giveitem").then(
        Commands.argument("players", ArgumentTypes.players()).then(
          Commands.argument("id", StringArgumentType.word())
            .suggests { _, builder ->
              specials?.specials?.items?.keys?.filter { it.startsWith(builder.remainingLowerCase) }
                ?.forEach(builder::suggest)
              builder.buildFuture()
            }
            .executes { giveItem(it, 1, null) }
            .then(
              Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                .executes { giveItem(it, IntegerArgumentType.getInteger(it, "amount"), null) }
                .then(
                  Commands.argument("value", DoubleArgumentType.doubleArg(0.0))
                    .executes {
                      giveItem(
                        it,
                        IntegerArgumentType.getInteger(it, "amount"),
                        DoubleArgumentType.getDouble(it, "value")
                      )
                    })
            )
        )
      )
    )
    .then(Commands.literal("souls").requires { it.sender.hasPermission(SOULS) }
      .executes(::showSouls)
      .then(
        Commands.literal("withdraw").then(
          Commands.argument("amount", IntegerArgumentType.integer(1))
            .executes(::withdrawSouls)
        )
      )
      .then(Commands.literal("set").requires { it.sender.hasPermission(ADMIN) }
        .then(Commands.argument("amount", IntegerArgumentType.integer(0)).executes(::setSouls))))
    .then(admin("inspect").executes(::inspect))
    .then(admin("lastchanged").executes(::lastChanged))
    .then(
      admin("convert")
        .executes(::convertHeld)
        .then(Commands.argument("players", ArgumentTypes.players()).executes(::convertPlayers))
    )
    .then(admin("reload").executes(::reload))

  private fun admin(name: String): LiteralArgumentBuilder<CommandSourceStack> =
    Commands.literal(name).requires { it.sender.hasPermission(ADMIN) }

  private fun openMenu(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    menu.open(player)
    return 1
  }

  private fun openForItem(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val held = player.inventory.itemInMainHand
    if (held.isEmpty) {
      throw CommandErrors.fail(messages().get("item-empty"))
    }
    menu.openFor(player, held)
    return 1
  }

  private fun list(context: CommandContext<CommandSourceStack>): Int {
    val sender = context.source.sender
    messages().send(sender, "list-header", "count" to Component.text(catalog.size))
    for (enchant in catalog.enchants.sortedBy { it.definition.rarity.order }) {
      sender.sendMessage(messages().get(sender, "list-entry", *EnchantInfo.values(enchant)))
    }
    return catalog.size
  }

  private fun info(context: CommandContext<CommandSourceStack>): Int {
    val enchant = own(context)
    val sender = context.source.sender
    val viewer = context.source.executor as? Player
    if (viewer != null) {
      menu.openInfo(viewer, enchant)
      return 1
    }
    messages().send(sender, "info-header", *EnchantInfo.values(enchant))
    enchant.display.shown(enchant.maxLevel).forEach(sender::sendMessage)
    EnchantInfo.lines(enchant, INFO_LINES).forEach(sender::sendMessage)
    return 1
  }

  private fun descriptions(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val toggles = toggles ?: return 0
    val showing = toggles.toggle(player)
    messages().send(player, if (showing) "descriptions-on" else "descriptions-off")
    return 1
  }

  private fun give(context: CommandContext<CommandSourceStack>, level: Int): Int {
    val players = Selectors.players(context)
    val enchantment = context.getArgument("enchantment", Enchantment::class.java)
    val holder = CraftEnchantment.bukkitToMinecraftHolder(enchantment)
    for (player in players) {
      deliver(player, books.create(holder, level, player))
    }
    messages().send(
      context.source.sender, "give-success", "name" to enchantment.displayName(level),
      "count" to Component.text(players.size)
    )
    return players.size
  }

  private fun randomBook(context: CommandContext<CommandSourceStack>, rarity: String?): Int {
    val players = Selectors.players(context)
    val wanted = rarity?.lowercase()
    if (wanted != null && wanted !in catalog.rarities) {
      throw CommandErrors.fail(messages().get("unknown-rarity", "rarity" to Component.text(wanted)))
    }
    var given = 0
    for (player in players) {
      val (enchant, level) = books.random(wanted, null) ?: continue
      deliver(player, books.create(enchant, level, player))
      messages().send(player, "random-book-received", "name" to enchant.bukkit.displayName(level))
      given++
    }
    if (given == 0) {
      throw CommandErrors.fail(messages().get("random-book-none"))
    }
    messages().send(
      context.source.sender, "give-success", "name" to messages().get("random-book-name"),
      "count" to Component.text(given)
    )
    return given
  }

  private fun apply(context: CommandContext<CommandSourceStack>, level: Int): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val rules = application ?: return 0
    val enchantment = context.getArgument("enchantment", Enchantment::class.java)
    val holder = CraftEnchantment.bukkitToMinecraftHolder(enchantment)
    val held = player.inventory.itemInMainHand
    if (held.isEmpty) {
      throw CommandErrors.fail(messages().get("item-empty"))
    }
    val target = CraftItemStack.unwrap(held).copy()
    when (val verdict = rules.check(player, target, holder, level)) {
      is EnchantApplication.Denied ->
        throw CommandErrors.fail(
          messages().get(
            player, verdict.reason.message, "name" to verdict.detail,
            "limit" to Component.text(verdict.limit)
          )
        )

      is EnchantApplication.Allowed -> {
        rules.apply(target, verdict.plan)
        player.inventory.setItemInMainHand(CraftItemStack.asCraftMirror(target))
        messages().send(
          player, "apply-success", "name" to EnchantApplication.name(holder, verdict.plan.level),
          "item" to held.effectiveName()
        )
      }
    }
    return 1
  }

  private fun open(context: CommandContext<CommandSourceStack>, forItem: Boolean): Int {
    val players = Selectors.players(context)
    for (player in players) {
      val held = player.inventory.itemInMainHand
      if (forItem && !held.isEmpty) menu.openFor(player, held) else menu.open(player)
    }
    return players.size
  }

  private fun remove(context: CommandContext<CommandSourceStack>): Int {
    val targets = Selectors.entities(context)
    val enchantment = context.getArgument("enchantment", Enchantment::class.java)
    val holder = CraftEnchantment.bukkitToMinecraftHolder(enchantment)
    var removed = 0
    for (entity in targets) {
      val stack = (entity as? LivingEntity)?.let { (it as CraftLivingEntity).handle.mainHandItem } ?: continue
      if (stack.enchantments.getLevel(holder) > 0 && items.set(stack, holder, 0)) {
        removed++
      }
    }
    val key = if (removed > 0) "remove-success" else "remove-missing"
    messages().send(
      context.source.sender,
      key,
      "name" to enchantment.displayName(1),
      "count" to Component.text(removed)
    )
    return removed
  }

  private fun inspect(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val item = items.active(player.inventory.itemInMainHand)
    val enchants = item?.enchants(catalog).orEmpty()
    if (enchants.isEmpty()) {
      messages().send(player, "inspect-empty")
      return 0
    }
    messages().send(
      player,
      "inspect-header",
      "count" to Component.text(enchants.size),
      "tracked" to Component.text(items.tracked)
    )
    enchants.forEach { (enchant, level) ->
      player.sendMessage(
        messages().get(
          "inspect-entry", "name" to enchant.bukkit.displayName(level),
          "level" to Component.text(level), "max_level" to Component.text(enchant.maxLevel)
        )
      )
    }
    return enchants.size
  }

  private fun lastChanged(context: CommandContext<CommandSourceStack>): Int {
    val sender = context.source.sender
    val lines = changes()
    if (lines.isEmpty()) {
      messages().send(sender, "lastchanged-none")
      return 0
    }
    messages().send(sender, "lastchanged-header", "count" to Component.text(lines.size))
    lines.forEach { sender.sendMessage(messages().get(sender, "lastchanged-entry", "line" to Component.text(it))) }
    return lines.size
  }

  private fun giveItem(context: CommandContext<CommandSourceStack>, amount: Int, value: Double?): Int {
    val players = Selectors.players(context)
    val id = StringArgumentType.getString(context, "id")
    val registry = specials ?: return 0
    var given = 0
    for (player in players) {
      val item = registry.create(id, amount, value, player)
        ?: throw CommandErrors.fail(messages().get("unknown-item", "name" to Component.text(id)))
      deliver(player, item)
      given++
    }
    val sample = registry.create(id, amount, value)
    messages().send(
      context.source.sender, "give-success", "name" to (sample?.effectiveName() ?: Component.text(id)),
      "count" to Component.text(given)
    )
    return given
  }

  private fun heldSouls(context: CommandContext<CommandSourceStack>): Pair<Player, ItemStack> {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val held = player.inventory.itemInMainHand
    if (held.isEmpty || Marks.count(held, Stat.SOULS) == null) {
      throw CommandErrors.fail(messages().get("souls-none"))
    }
    return player to held
  }

  private fun showSouls(context: CommandContext<CommandSourceStack>): Int {
    val (player, held) = heldSouls(context)
    messages().send(player, "souls-show", "amount" to Component.text(Marks.count(held, Stat.SOULS) ?: 0))
    return 1
  }

  private fun withdrawSouls(context: CommandContext<CommandSourceStack>): Int {
    val (player, held) = heldSouls(context)
    val amount = IntegerArgumentType.getInteger(context, "amount").toLong()
    val souls = Marks.count(held, Stat.SOULS) ?: 0
    val gem = specials?.specials?.items?.values?.firstOrNull { it.kind == SpecialKind.SOUL_GEM }
      ?: throw CommandErrors.fail(messages().get("souls-no-gem"))
    if (souls < amount) {
      throw CommandErrors.fail(messages().get("souls-missing", "amount" to Component.text(souls)))
    }
    val item = specials.create(gem.id, 1, amount.toDouble(), player) ?: return 0
    Marks.add(held, Stat.SOULS, -amount)
    deliver(player, item)
    messages().send(player, "souls-withdrawn", "amount" to Component.text(amount))
    return 1
  }

  private fun setSouls(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val held = player.inventory.itemInMainHand
    if (held.isEmpty) {
      throw CommandErrors.fail(messages().get("item-empty"))
    }
    val amount = IntegerArgumentType.getInteger(context, "amount").toLong()
    held.editPersistentDataContainer { it.set(Stat.SOULS.mark, PersistentDataType.LONG, amount) }
    messages().send(player, "souls-show", "amount" to Component.text(amount))
    return 1
  }

  private fun convertHeld(context: CommandContext<CommandSourceStack>): Int {
    val player = context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))
    val converter = advanced ?: return 0
    val held = player.inventory.itemInMainHand
    if (held.isEmpty) {
      throw CommandErrors.fail(messages().get("item-empty"))
    }
    val converted = converter.convert(held)
    if (converted != null) {
      player.inventory.setItemInMainHand(converted)
      messages().send(player, "convert-done", "count" to Component.text(1))
      return 1
    }
    val found = converter.find(CraftItemStack.unwrap(held))
    val keys = converter.keys(CraftItemStack.unwrap(held))
    messages().send(
      player, "convert-none", "count" to Component.text(found.size),
      "line" to Component.text(keys.ifEmpty { listOf("-") }.joinToString(", "))
    )
    return 0
  }

  private fun convertPlayers(context: CommandContext<CommandSourceStack>): Int {
    val players = Selectors.players(context)
    val converter = advanced ?: return 0
    val total = players.sumOf { converter.converted(it) }
    messages().send(context.source.sender, "convert-done", "count" to Component.text(total))
    return total
  }

  private fun reload(context: CommandContext<CommandSourceStack>): Int {
    val sender = context.source.sender
    messages().send(sender, "reload-started")
    reload { result ->
      when {
        result == null -> messages().send(sender, "reload-busy")
        result.published() -> messages().send(
          sender, "reloaded", "triggers" to Component.text(result.triggerCount()),
          "warnings" to Component.text(result.diagnostics().count { !it.isError })
        )

        else -> messages().send(
          sender,
          "reload-failed",
          "errors" to Component.text(result.diagnostics().count { it.isError })
        )
      }
    }
    return 1
  }

  private fun deliver(player: Player, item: ItemStack) {
    player.inventory.addItem(item).values.forEach { player.world.dropItem(player.location, it) }
  }

  private fun own(context: CommandContext<CommandSourceStack>): DeltaEnchant {
    val enchantment = context.getArgument("enchantment", Enchantment::class.java)
    return catalog.find(enchantment) ?: throw CommandErrors.fail(
      messages().get(
        "unknown-enchant",
        "name" to enchantment.displayName(1)
      )
    )
  }

  companion object {

    const val USE = "deltaenchants.command.use"
    const val ADMIN = "deltaenchants.command.admin"
    const val DESCRIPTIONS = "deltaenchants.command.descriptions"
    const val SOULS = "deltaenchants.command.souls"
    val INFO_LINES = listOf(
      "<gray>Rarity: %rarity%",
      "<gray>Max level: <white>%max_level%</white>  Weight: <white>%weight%</white>  Anvil: <white>%anvil_cost%",
      "<gray>Slots: <white>%slots%",
      "<gray>Items: <white>%items%",
      "<gray>Incompatible with: <white>%incompatible%",
      "<gray>Obtained in: <white>%obtain%",
      "<gray>Treasure: <white>%treasure%</white>  Curse: <white>%curse%",
    )
  }
}
