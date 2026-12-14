package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.context.CommandContext
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.argument.resolvers.selector.EntitySelectorArgumentResolver
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver
import org.bukkit.entity.Entity
import org.bukkit.entity.Player

object Selectors {

  fun players(context: CommandContext<CommandSourceStack>, name: String = "players"): List<Player> =
    context.getArgument(name, PlayerSelectorArgumentResolver::class.java).resolve(context.source)
      .ifEmpty { throw CommandErrors.translated("argument.entity.notfound.player") }

  fun entities(context: CommandContext<CommandSourceStack>, name: String = "targets"): List<Entity> =
    context.getArgument(name, EntitySelectorArgumentResolver::class.java).resolve(context.source)
      .ifEmpty { throw CommandErrors.translated("argument.entity.notfound.entity") }
}
