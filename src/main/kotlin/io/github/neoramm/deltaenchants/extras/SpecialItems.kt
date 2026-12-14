package io.github.neoramm.deltaenchants.extras

import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.ItemLore
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.format.TextDecoration
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import org.bukkit.Material
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.world.item.ItemStack as NmsItemStack

class SpecialItems(private val specs: ItemSpecs) {

  @Volatile
  var specials: Specials = Specials.OFF

  @Volatile
  private var templates: Templates? = null

  fun find(item: ItemStack?): SpecialItem? {
    if (!specials.enabled) {
      return null
    }
    val id = Marks.special(item) ?: return null
    return specials.items[id]
  }

  fun create(id: String, amount: Int = 1, value: Double? = null, viewer: Player? = null): ItemStack? {
    val special = specials.items[id.lowercase(Locale.ROOT)] ?: return null
    val item = special.item.build(specs.context(viewer))
    item.amount = amount.coerceIn(1, item.maxStackSize)
    val rolled = value ?: special.value?.roll()?.toDouble()
    item.editPersistentDataContainer { data ->
      data.set(Marks.SPECIAL, PersistentDataType.STRING, special.id)
      rolled?.let { data.set(Marks.VALUE, PersistentDataType.DOUBLE, it) }
    }
    if (rolled != null) {
      val text = number(rolled)
      replace(item, "%value%", text)
    }
    return item
  }

  fun accepts(special: SpecialItem, target: ItemStack): Boolean {
    if (special.appliesTo.isEmpty()) {
      return target.type.maxStackSize == 1 || target.type.maxDurability > 0
    }
    val stack = CraftItemStack.unwrap(target)
    return special.appliesTo.any { matches(stack, it) }
  }

  fun lines(stack: NmsItemStack): List<Component> {
    val current = specials
    if (!current.enabled || stack.isEmpty) {
      return emptyList()
    }
    val custom = stack.get(DataComponents.CUSTOM_DATA) ?: return emptyList()
    if (!custom.contains(BUKKIT)) {
      return emptyList()
    }
    val item = CraftItemStack.asCraftMirror(stack)
    val data = item.persistentDataContainer
    val lines = ArrayList<Component>()
    val display = current.display
    val compiled = templates(display)
    if (display.protection != null && data.has(Marks.PROTECTED)) {
      lines += compiled.line(display.protection)
    }
    if (display.holy != null && data.has(Marks.HOLY)) {
      lines += compiled.line(display.holy)
    }
    if (display.slots != null && data.has(Marks.SLOTS)) {
      lines += compiled.line(display.slots).replaceText(amount(Marks.slots(item).toString()))
    }
    for ((stat, format) in display.trackers) {
      val count = Marks.count(item, stat) ?: continue
      lines += compiled.line(format).replaceText(amount(count.toString()))
    }
    return lines
  }

  private fun templates(display: Any): Templates {
    val current = templates
    if (current != null && current.display === display) {
      return current
    }
    return Templates(display).also { templates = it }
  }

  private class Templates(val display: Any) {

    private val lines = ConcurrentHashMap<String, Component>()

    fun line(raw: String): Component = lines.computeIfAbsent(raw) {
      StaticTexts.render(it).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
    }
  }

  private fun matches(stack: NmsItemStack, reference: String): Boolean {
    val raw = reference.trim().lowercase(Locale.ROOT)
    if (raw == "any") {
      return true
    }
    if (raw.startsWith("#")) {
      val id = Identifier.tryParse(raw.substring(1)) ?: return false
      return stack.`is`(TagKey.create(Registries.ITEM, id))
    }
    val id = Identifier.tryParse(raw) ?: return false
    return BuiltInRegistries.ITEM.getKey(stack.item) == id
  }

  private fun amount(value: String): TextReplacementConfig =
    TextReplacementConfig.builder().matchLiteral("%amount%").replacement(value).build()

  companion object {

    private const val BUKKIT = "PublicBukkitValues"

    fun number(value: Double): String =
      if (value == Math.floor(value)) value.toLong().toString() else "%.1f".format(value)

    fun replace(item: ItemStack, marker: String, value: String) {
      val replacement = TextReplacementConfig.builder().matchLiteral(marker).replacement(value).build()
      item.getData(DataComponentTypes.CUSTOM_NAME)
        ?.let { item.setData(DataComponentTypes.CUSTOM_NAME, it.replaceText(replacement)) }
      item.getData(DataComponentTypes.LORE)?.let { lore ->
        item.setData(DataComponentTypes.LORE, ItemLore.lore(lore.lines().map { it.replaceText(replacement) }))
      }
    }

    fun material(raw: String): Material? = Material.matchMaterial(raw.trim())?.takeIf { it.isItem }
  }
}
