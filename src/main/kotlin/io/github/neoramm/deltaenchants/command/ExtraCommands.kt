package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import io.github.neoramm.deltaenchants.extras.Kit
import io.github.neoramm.deltaenchants.extras.Kits
import io.github.neoramm.deltaenchants.extras.SetTracker
import io.github.neoramm.deltaenchants.extras.TradeMenus
import io.github.neoramm.deltaenchants.gui.ExtraMenus
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.Settings
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.command.brigadier.argument.ArgumentTypes
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import java.util.*

class ExtraCommands(
  private val menus: ExtraMenus,
  private val trades: TradeMenus,
  private val kits: Kits,
  private val sets: SetTracker,
  private val settings: () -> Settings,
) {

  private fun messages(): Messages = settings().messages

  fun attach(root: LiteralArgumentBuilder<CommandSourceStack>) {
    root.then(Commands.literal("enchanter").requires { it.sender.hasPermission(ENCHANTER) }.executes(::enchanter))
    root.then(Commands.literal("tinkerer").requires { it.sender.hasPermission(TINKERER) }.executes(::tinkerer))
    root.then(Commands.literal("alchemist").requires { it.sender.hasPermission(ALCHEMIST) }.executes(::alchemist))
    root.then(Commands.literal("kit").requires { it.sender.hasPermission(KIT) }
      .executes(::kitMenu)
      .then(kitArgument().executes(::claim)))
    root.then(
      admin("givekit").then(
        Commands.argument("players", ArgumentTypes.players()).then(kitArgument().executes(::giveKit))
      )
    )
    root.then(
      admin("resetkit").then(
        Commands.argument("players", ArgumentTypes.players()).then(kitArgument().executes(::resetKit))
      )
    )
    root.then(
      admin("giveset").then(
        Commands.argument("players", ArgumentTypes.players()).then(
          Commands.argument("set", StringArgumentType.word())
            .suggests { _, builder ->
              sets.sets.keys.filter { it.startsWith(builder.remainingLowerCase) }.forEach(builder::suggest)
              builder.buildFuture()
            }
            .executes { giveSet(it, null) }
            .then(
              Commands.argument("piece", StringArgumentType.word())
              .suggests { context, builder ->
                val set = sets.sets[StringArgumentType.getString(context, "set").lowercase(Locale.ROOT)]
                set?.pieces?.keys?.filter { it.startsWith(builder.remainingLowerCase) }?.forEach(builder::suggest)
                builder.buildFuture()
              }
              .executes { giveSet(it, StringArgumentType.getString(it, "piece")) })
        )
      )
    )
  }

  private fun admin(name: String): LiteralArgumentBuilder<CommandSourceStack> =
    Commands.literal(name).requires { it.sender.hasPermission(DeltaEnchantsCommand.ADMIN) }

  private fun kitArgument() = Commands.argument("kit", StringArgumentType.word())
    .suggests { context, builder ->
      val sender = context.source.sender
      kits.kits.values
        .filter { sender !is Player || sender.hasPermission(DeltaEnchantsCommand.ADMIN) || kits.allowed(sender, it) }
        .map { it.id }
        .filter { it.startsWith(builder.remainingLowerCase) }
        .forEach(builder::suggest)
      builder.buildFuture()
    }

  private fun player(context: CommandContext<CommandSourceStack>): Player =
    context.source.executor as? Player ?: throw CommandErrors.fail(messages().get("players-only"))

  private fun enabled(on: Boolean) {
    if (!on) {
      throw CommandErrors.fail(messages().get("feature-off"))
    }
  }

  private fun enchanter(context: CommandContext<CommandSourceStack>): Int {
    val player = player(context)
    enabled(settings().extras.enchanter)
    enabled(menus.openEnchanter(player))
    return 1
  }

  private fun tinkerer(context: CommandContext<CommandSourceStack>): Int {
    enabled(trades.openTinkerer(player(context)))
    return 1
  }

  private fun alchemist(context: CommandContext<CommandSourceStack>): Int {
    enabled(trades.openAlchemist(player(context)))
    return 1
  }

  private fun kitMenu(context: CommandContext<CommandSourceStack>): Int {
    val player = player(context)
    enabled(settings().extras.kits)
    enabled(menus.openKits(player))
    return 1
  }

  private fun kit(context: CommandContext<CommandSourceStack>): Kit {
    enabled(settings().extras.kits)
    val id = StringArgumentType.getString(context, "kit").lowercase(Locale.ROOT)
    return kits.kits[id] ?: throw CommandErrors.fail(messages().get("kit-unknown", "name" to Component.text(id)))
  }

  private fun claim(context: CommandContext<CommandSourceStack>): Int {
    val player = player(context)
    menus.claim(player, kit(context))
    return 1
  }

  private fun giveKit(context: CommandContext<CommandSourceStack>): Int {
    val kit = kit(context)
    val players = Selectors.players(context)
    players.forEach { kits.give(it, kit) }
    messages().send(
      context.source.sender,
      "give-success",
      "name" to StaticTexts.render(kit.name),
      "count" to Component.text(players.size)
    )
    return players.size
  }

  private fun resetKit(context: CommandContext<CommandSourceStack>): Int {
    val kit = kit(context)
    val players = Selectors.players(context)
    players.forEach { kits.reset(it, kit) }
    messages().send(
      context.source.sender,
      "kit-reset",
      "kit" to StaticTexts.render(kit.name),
      "count" to Component.text(players.size)
    )
    return players.size
  }

  private fun giveSet(context: CommandContext<CommandSourceStack>, piece: String?): Int {
    val id = StringArgumentType.getString(context, "set").lowercase(Locale.ROOT)
    val set = sets.sets[id] ?: throw CommandErrors.fail(messages().get("set-unknown", "name" to Component.text(id)))
    val pieces = if (piece == null) set.pieces.keys.toList() else listOf(piece.lowercase(Locale.ROOT))
    if (pieces.any { it !in set.pieces }) {
      throw CommandErrors.fail(messages().get("set-unknown", "name" to Component.text("$id/$piece")))
    }
    val players = Selectors.players(context)
    for (player in players) {
      pieces.mapNotNull { sets.create(id, it, player) }.forEach { item ->
        player.inventory.addItem(item).values.forEach { player.world.dropItem(player.location, it) }
      }
    }
    messages().send(
      context.source.sender,
      "give-success",
      "name" to StaticTexts.render(set.name),
      "count" to Component.text(players.size)
    )
    return players.size
  }

  companion object {

    const val ENCHANTER = "deltaenchants.command.enchanter"
    const val TINKERER = "deltaenchants.command.tinkerer"
    const val ALCHEMIST = "deltaenchants.command.alchemist"
    const val KIT = "deltaenchants.command.kit"
  }
}
