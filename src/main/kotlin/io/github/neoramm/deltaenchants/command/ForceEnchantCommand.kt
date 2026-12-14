package io.github.neoramm.deltaenchants.command

import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.tree.LiteralCommandNode
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.papermc.paper.adventure.PaperAdventure
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.command.brigadier.argument.ArgumentTypes
import io.papermc.paper.registry.RegistryKey
import net.kyori.adventure.text.Component
import net.minecraft.world.item.enchantment.EnchantmentHelper
import org.bukkit.craftbukkit.enchantments.CraftEnchantment
import org.bukkit.craftbukkit.entity.CraftLivingEntity
import org.bukkit.enchantments.Enchantment
import org.bukkit.entity.LivingEntity

class ForceEnchantCommand(private val items: () -> EnchantedItems) {

  fun build(): LiteralCommandNode<CommandSourceStack> = Commands.literal("forceenchant")
    .requires { it.sender.hasPermission(PERMISSION) }
    .then(
      Commands.argument("targets", ArgumentTypes.entities())
        .then(
          Commands.argument("enchantment", ArgumentTypes.resource(RegistryKey.ENCHANTMENT))
            .executes { enchant(it, 1) }
            .then(
              Commands.argument("level", IntegerArgumentType.integer(0, MAX_LEVEL))
                .executes { enchant(it, IntegerArgumentType.getInteger(it, "level")) }
            )
        )
    )
    .build()

  private fun enchant(context: CommandContext<CommandSourceStack>, level: Int): Int {
    val targets = Selectors.entities(context)
    val enchantment = context.getArgument("enchantment", Enchantment::class.java)
    val holder = CraftEnchantment.bukkitToMinecraftHolder(enchantment)
    val single = targets.size == 1
    var success = 0
    for (entity in targets) {
      if (entity !is LivingEntity) {
        if (single) throw CommandErrors.translated("commands.enchant.failed.entity", entity.name())
        continue
      }
      val stack = (entity as CraftLivingEntity).handle.mainHandItem
      if (stack.isEmpty) {
        if (single) throw CommandErrors.translated("commands.enchant.failed.itemless", entity.name())
        continue
      }
      val others = EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet().filter { it.value() !== holder.value() }
      if (holder.value().canEnchant(stack) && EnchantmentHelper.isEnchantmentCompatible(others, holder)) {
        items().set(stack, holder, level)
        success++
      } else if (single) {
        throw CommandErrors.translated(
          "commands.enchant.failed.incompatible",
          PaperAdventure.asAdventure(stack.hoverName)
        )
      }
    }
    if (success == 0) {
      throw CommandErrors.translated("commands.enchant.failed")
    }
    val name = enchantment.displayName(level)
    val message = if (single) {
      Component.translatable("commands.enchant.success.single", name, targets.first().name())
    } else {
      Component.translatable("commands.enchant.success.multiple", name, Component.text(targets.size))
    }
    context.source.sender.sendMessage(message)
    return success
  }

  companion object {

    const val PERMISSION = "deltaenchants.command.forceenchant"
    const val MAX_LEVEL = 255
  }
}
