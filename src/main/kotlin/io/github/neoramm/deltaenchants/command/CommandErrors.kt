package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import io.papermc.paper.command.brigadier.MessageComponentSerializer
import net.kyori.adventure.text.Component

object CommandErrors {

  fun fail(message: Component): CommandSyntaxException =
    SimpleCommandExceptionType(MessageComponentSerializer.message().serialize(message)).create()

  fun translated(key: String, vararg arguments: Component): CommandSyntaxException =
    fail(Component.translatable(key, *arguments))
}
