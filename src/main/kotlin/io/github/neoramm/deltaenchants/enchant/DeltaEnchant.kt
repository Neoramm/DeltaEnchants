package io.github.neoramm.deltaenchants.enchant

import io.github.neoramm.deltaenchants.definition.*
import io.github.neoramm.deltaenchants.engine.RulesReader
import io.github.neoramm.deltaenchants.message.StaticTexts
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.minecraft.core.Holder
import org.bukkit.Material
import org.bukkit.craftbukkit.enchantments.CraftEnchantment
import java.util.*
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment
import org.bukkit.enchantments.Enchantment as BukkitEnchantment

class DeltaEnchant(
  val index: Int,
  val definition: EnchantDefinition,
  val holder: Holder<NmsEnchantment>,
) {

  val bukkit: BukkitEnchantment by lazy { CraftEnchantment.minecraftHolderToBukkit(holder) }

  val id: String = definition.id
  val key: String = definition.key.asString()
  val maxLevel: Int = definition.maxLevel
  val slots: IntArray = SlotGroup.ordinals(definition.slots)
  val summed: Boolean = definition.stack == StackMode.SUM

  @Volatile
  var display: EnchantDisplay = EnchantDisplay.of(definition, emptyList(), Material.ENCHANTED_BOOK, false)

  @Volatile
  var rules: EnchantRules = EnchantRules.defaults(TypeReader.FALLBACK, RulesReader.appliesTo(definition.supportedItems))

  override fun toString(): String = "DeltaEnchant[$id]"
}

/**
 * Enchantment data reloaded without restart: formatted name,
 * description per level, menu icon, and whether it activates from the event item.
 */
data class EnchantDisplay(
  val name: Component,
  val plainName: String,
  val description: List<Component>,
  val icon: Material,
  val eventItem: Boolean,
  val levels: TreeMap<Int, List<Component>> = TreeMap(),
) {

  /**
   * Lines describing the enchantment at a level: the closest
   * per-level description at or below it, otherwise the general one.
   */
  fun description(level: Int): List<Component> = levels.floorEntry(level)?.value ?: description

  /**
   * Description of a level with %level% written as its number,
   * as the menus and chat show it.
   */
  fun shown(level: Int): List<Component> {
    val replacement = TextReplacementConfig.builder().matchLiteral("%level%").replacement(level.toString()).build()
    return description(level).map { it.replaceText(replacement) }
  }

  companion object {

    fun of(
      definition: EnchantDefinition, description: List<Component>, icon: Material, eventItem: Boolean,
      levels: TreeMap<Int, List<Component>> = TreeMap()
    ): EnchantDisplay {
      val name = StaticTexts.render(definition.coloredName())
      return EnchantDisplay(
        name,
        PlainTextComponentSerializer.plainText().serialize(name),
        description,
        icon,
        eventItem,
        levels
      )
    }
  }
}
