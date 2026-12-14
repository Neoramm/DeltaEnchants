package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.Command
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.tree.LiteralCommandNode
import io.github.neoramm.deltaenchants.debug.DebugService
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands

object DebugCommand {

  private const val PERMISSION = "deltaenchants.command.debug"

  fun build(service: DebugService): LiteralCommandNode<CommandSourceStack> = root(service).build()

  private fun root(service: DebugService): LiteralArgumentBuilder<CommandSourceStack> =
    Commands.literal("debug")
      .requires { it.sender.hasPermission(PERMISSION) }
      .executes { toggle(service, it) }
      .then(Commands.literal("start").executes { start(service, it) })
      .then(Commands.literal("stop").executes { stop(service, it) })
      .then(Commands.literal("status").executes { status(service, it) })

  private fun toggle(service: DebugService, ctx: CommandContext<CommandSourceStack>): Int {
    service.toggle(ctx.source.sender)
    return Command.SINGLE_SUCCESS
  }

  private fun start(service: DebugService, ctx: CommandContext<CommandSourceStack>): Int {
    service.start(ctx.source.sender, true)
    return Command.SINGLE_SUCCESS
  }

  private fun stop(service: DebugService, ctx: CommandContext<CommandSourceStack>): Int {
    service.stop(ctx.source.sender, true)
    return Command.SINGLE_SUCCESS
  }

  private fun status(service: DebugService, ctx: CommandContext<CommandSourceStack>): Int {
    ctx.source.sender.sendMessage(service.status(ctx.source.sender))
    return Command.SINGLE_SUCCESS
  }
}
