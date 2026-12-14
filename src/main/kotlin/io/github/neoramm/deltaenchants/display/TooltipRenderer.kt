package io.github.neoramm.deltaenchants.display

import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.github.neoramm.deltaenchants.message.TooltipSettings
import io.github.neoramm.deltaenchants.message.TooltipSort
import io.papermc.paper.adventure.PaperAdventure
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.tags.EnchantmentTags
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.item.enchantment.ItemEnchantments
import org.bukkit.craftbukkit.inventory.CraftItemStack
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.network.chat.Component as NmsComponent
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class TooltipRenderer(
  private val catalog: EnchantCatalog,
  private val books: Books,
  private val toggles: DescriptionToggles,
  private val settings: () -> TooltipSettings,
  private val extras: (NmsItemStack) -> List<Component> = { emptyList() },
) {

  private class Entry(val holder: Holder<NmsEnchantment>, val level: Int, val enchant: DeltaEnchant?)

  private class Formats(
    val source: TooltipSettings,
    val format: Component,
    val single: Component,
    val aboveMax: Component,
    val description: Component,
    val separator: Component,
    val bookLines: List<String>,
    val rateLines: List<Component>,
  )

  private class Key(
    val generation: Int,
    val config: TooltipSettings,
    val shows: Boolean,
    val item: Any,
    val enchantments: Any?,
    val stored: Any?,
    val lore: Any?,
    val tooltip: Any?,
    val custom: Any?,
  ) {

    private val hash = run {
      var hash = 31 * generation + System.identityHashCode(config)
      hash = 31 * hash + if (shows) 1 else 0
      hash = 31 * hash + System.identityHashCode(item)
      hash = 31 * hash + System.identityHashCode(enchantments)
      hash = 31 * hash + System.identityHashCode(stored)
      hash = 31 * hash + System.identityHashCode(lore)
      hash = 31 * hash + System.identityHashCode(tooltip)
      31 * hash + System.identityHashCode(custom)
    }

    override fun hashCode(): Int = hash

    override fun equals(other: Any?): Boolean = other is Key && other.hash == hash && other.generation == generation
      && other.config === config && other.shows == shows && other.item === item && other.enchantments === enchantments
      && other.stored === stored && other.lore === lore && other.tooltip === tooltip && other.custom === custom
  }

  private class Patch(val lore: ItemLore?, val tooltip: TooltipDisplay?, val custom: CustomData?)

  private val blocks = ConcurrentHashMap<Holder<NmsEnchantment>, ConcurrentHashMap<Int, List<NmsComponent>>>()
  private val rendered = ConcurrentHashMap<Key, Patch>()

  @Volatile
  private var formats: Formats? = null

  @Volatile
  private var generation = 0

  fun invalidate() {
    generation++
    rendered.clear()
    blocks.clear()
    formats = null
  }

  fun render(stack: NmsItemStack, viewer: UUID?): NmsItemStack {
    if (stack.isEmpty) {
      return stack
    }
    val config = settings()
    if (!config.enabled) {
      return stack
    }
    val custom = stack.get(DataComponents.CUSTOM_DATA)
    if (custom != null && custom.contains(MARKER)) {
      return stack
    }
    val tooltip = stack.get(DataComponents.TOOLTIP_DISPLAY)
    if (tooltip != null && tooltip.hideTooltip()) {
      return stack
    }
    val shows = !config.playerToggle || toggles.shows(viewer)
    val key = Key(
      generation, config, shows, stack.item, stack.get(DataComponents.ENCHANTMENTS),
      stack.get(DataComponents.STORED_ENCHANTMENTS), stack.get(DataComponents.LORE), tooltip, custom
    )
    val known = rendered[key]
    if (known != null) {
      return apply(stack, known)
    }
    val result = build(stack, config, custom, tooltip, shows)
    if (rendered.size >= CACHE_LIMIT) {
      rendered.clear()
    }
    rendered[key] = if (result === stack) UNCHANGED else Patch(
      result.get(DataComponents.LORE),
      result.get(DataComponents.TOOLTIP_DISPLAY), result.get(DataComponents.CUSTOM_DATA)
    )
    return result
  }

  private fun apply(stack: NmsItemStack, patch: Patch): NmsItemStack {
    if (patch === UNCHANGED) {
      return stack
    }
    val copy = stack.copy()
    patch.lore?.let { copy.set(DataComponents.LORE, it) }
    patch.tooltip?.let { copy.set(DataComponents.TOOLTIP_DISPLAY, it) }
    patch.custom?.let { copy.set(DataComponents.CUSTOM_DATA, it) }
    return copy
  }

  private fun build(
    stack: NmsItemStack,
    config: TooltipSettings,
    custom: CustomData?,
    tooltip: TooltipDisplay?,
    shows: Boolean
  ): NmsItemStack {
    val marks = extras(stack)
    val stored = stack.get(DataComponents.STORED_ENCHANTMENTS)
    val type: DataComponentType<ItemEnchantments>
    val component: ItemEnchantments
    if (stored != null && !stored.isEmpty) {
      type = DataComponents.STORED_ENCHANTMENTS
      component = stored
    } else {
      val enchanted = stack.get(DataComponents.ENCHANTMENTS)?.takeIf { !it.isEmpty }
        ?: return if (marks.isEmpty()) stack else marked(stack, marks)
      component = enchanted
      type = DataComponents.ENCHANTMENTS
    }
    if (tooltip != null && !tooltip.shows(type)) {
      return if (marks.isEmpty()) stack else marked(stack, marks)
    }
    val entries = ArrayList<Entry>(component.size())
    var hasCustom = false
    for (entry in component.entrySet()) {
      val enchant = catalog.find(entry.key.value())
      hasCustom = hasCustom || enchant != null
      entries += Entry(entry.key, entry.intValue, enchant)
    }
    if (!config.vanilla && !hasCustom) {
      return if (marks.isEmpty()) stack else marked(stack, marks)
    }
    sort(entries, config.sort)
    val formats = formats(config)
    val book = type === DataComponents.STORED_ENCHANTMENTS
    val added = ArrayList<NmsComponent>()
    if (config.collapseAbove > 0 && entries.size > config.collapseAbove) {
      for (chunk in entries.chunked(config.collapsePerLine)) {
        val names = chunk.map { name(it, formats, config) }
        added.add(
          PaperAdventure.asVanilla(
            plain(
              Component.join(
                JoinConfiguration.separator(formats.separator),
                names
              )
            )
          )
        )
      }
    } else {
      val descriptions =
        config.descriptions && (config.descriptionLimit == 0 || entries.size <= config.descriptionLimit)
          && shows
      val flags = (if (descriptions) 1 else 0) or (if (book) 2 else 0)
      for (entry in entries) {
        added.addAll(block(entry, flags, formats, config))
      }
    }
    if (book) {
      val rates = books.rates(CraftItemStack.asCraftMirror(stack))
      if (rates != null) {
        for (line in formats.rateLines) {
          added.add(
            PaperAdventure.asVanilla(
              line.replaceText(literal("%success%", rates.success.toString()))
                .replaceText(literal("%destroy%", rates.destroy.toString()))
            )
          )
        }
      }
    }
    marks.forEach { added.add(PaperAdventure.asVanilla(it)) }
    val copy = stack.copy()
    val lore = copy.get(DataComponents.LORE)
    val lines = ArrayList<NmsComponent>(added.size + (lore?.lines()?.size ?: 0))
    lines.addAll(added)
    lore?.let { lines.addAll(it.lines()) }
    copy.set(DataComponents.LORE, ItemLore(lines.take(ItemLore.MAX_LINES)))
    copy.set(DataComponents.TOOLTIP_DISPLAY, (tooltip ?: TooltipDisplay.DEFAULT).withHidden(type, true))
    val marker =
      (if (tooltip != null) HAD_TOOLTIP else 0) or (if (lore != null) HAD_LORE else 0) or (if (book) STORED else 0)
    CustomData.update(DataComponents.CUSTOM_DATA, copy) { it.putIntArray(MARKER, intArrayOf(added.size, marker)) }
    return copy
  }

  private fun marked(stack: NmsItemStack, marks: List<Component>): NmsItemStack {
    val copy = stack.copy()
    val lore = copy.get(DataComponents.LORE)
    val lines = ArrayList<NmsComponent>()
    marks.forEach { lines.add(PaperAdventure.asVanilla(it)) }
    lore?.let { lines.addAll(it.lines()) }
    copy.set(DataComponents.LORE, ItemLore(lines.take(ItemLore.MAX_LINES)))
    val marker = (if (lore != null) HAD_LORE else 0) or ONLY_LINES
    CustomData.update(DataComponents.CUSTOM_DATA, copy) { it.putIntArray(MARKER, intArrayOf(marks.size, marker)) }
    return copy
  }

  fun strip(stack: NmsItemStack): NmsItemStack {
    val custom = stack.get(DataComponents.CUSTOM_DATA) ?: return stack
    if (!custom.contains(MARKER)) {
      return stack
    }
    val info = custom.copyTag().getIntArray(MARKER).orElse(null)
    val copy = stack.copy()
    CustomData.update(DataComponents.CUSTOM_DATA, copy) { it.remove(MARKER) }
    if (info == null || info.size < 2) {
      return copy
    }
    val count = info[0]
    val marker = info[1]
    val lore = copy.get(DataComponents.LORE)
    if (lore != null) {
      val rest = lore.lines().drop(count)
      if (rest.isEmpty() && marker and HAD_LORE == 0) {
        copy.remove(DataComponents.LORE)
      } else {
        copy.set(DataComponents.LORE, ItemLore(rest))
      }
    }
    if (marker and ONLY_LINES != 0) {
      return copy
    }
    val type = if (marker and STORED != 0) DataComponents.STORED_ENCHANTMENTS else DataComponents.ENCHANTMENTS
    val tooltip = copy.get(DataComponents.TOOLTIP_DISPLAY)
    if (tooltip != null) {
      val restored = tooltip.withHidden(type, false)
      if (marker and HAD_TOOLTIP == 0 && restored == TooltipDisplay.DEFAULT) {
        copy.remove(DataComponents.TOOLTIP_DISPLAY)
      } else {
        copy.set(DataComponents.TOOLTIP_DISPLAY, restored)
      }
    }
    return copy
  }

  private fun block(entry: Entry, flags: Int, formats: Formats, config: TooltipSettings): List<NmsComponent> {
    val levels = blocks.computeIfAbsent(entry.holder) { ConcurrentHashMap() }
    return levels.computeIfAbsent((entry.level shl 2) or flags) {
      val lines = ArrayList<Component>()
      lines += name(entry, formats, config)
      if (flags and 1 != 0) {
        for (line in description(entry)) {
          val text = line.replaceText(literal("%level%", entry.level.toString()))
          lines += plain(
            formats.description.replaceText(
              TextReplacementConfig.builder().matchLiteral("%line%").replacement(text).build()
            )
          )
        }
      }
      if (flags and 2 != 0) {
        lines += bookLines(entry, formats)
      }
      lines.map(PaperAdventure::asVanilla)
    }
  }

  private fun bookLines(entry: Entry, formats: Formats): List<Component> {
    val appliesTo = entry.enchant?.rules?.appliesTo ?: catalog.vanilla(entry.holder.value())?.appliesTo ?: ""
    val type = entry.enchant?.rules?.type ?: catalog.vanilla(entry.holder.value())?.type
    return formats.bookLines.filter { appliesTo.isNotEmpty() || "%applies_to%" !in it }.map { raw ->
      plain(
        StaticTexts.render(
          raw.replace("%applies_to%", appliesTo).replace("%max_level%", entry.holder.value().maxLevel.toString())
            .replace("%type%", type?.name ?: "")
        )
      )
    }
  }

  private fun description(entry: Entry): List<Component> {
    entry.enchant?.let { return it.display.description(entry.level) }
    val info = catalog.vanilla(entry.holder.value()) ?: return emptyList()
    return info.descriptions.levels.floorEntry(entry.level)?.value ?: info.descriptions.general
  }

  private fun name(entry: Entry, formats: Formats, config: TooltipSettings): Component {
    val name = entry.enchant?.display?.name ?: vanillaName(entry.holder)
    val max = entry.holder.value().maxLevel
    val template = when {
      max == 1 && entry.level == 1 -> formats.single
      entry.level > max -> formats.aboveMax
      else -> formats.format
    }
    return plain(
      template
        .replaceText(TextReplacementConfig.builder().matchLiteral("%name%").replacement(name).build())
        .replaceText(literal("%level%", Numerals.level(entry.level, config.numerals)))
    )
  }

  private fun vanillaName(holder: Holder<NmsEnchantment>): Component {
    val color = if (holder.`is`(EnchantmentTags.CURSE)) NamedTextColor.RED else NamedTextColor.GRAY
    return PaperAdventure.asAdventure(holder.value().description()).colorIfAbsent(color)
  }

  private val byType: Comparator<Entry> = compareBy { catalog.type(it.holder).order }
  private val byName: Comparator<Entry> = compareBy { plainName(it) }
  private val byLength: Comparator<Entry> = compareBy { plainName(it).length }

  private fun sort(entries: MutableList<Entry>, sort: TooltipSort) {
    when (sort) {
      TooltipSort.NONE -> {}
      TooltipSort.RARITY -> entries.sortWith(BY_RARITY)
      TooltipSort.TYPE -> entries.sortWith(byType)
      TooltipSort.NAME -> entries.sortWith(byName)
      TooltipSort.LENGTH -> entries.sortWith(byLength)
    }
    entries.sortWith(CURSES_LAST)
  }

  private fun plainName(entry: Entry): String =
    entry.enchant?.display?.plainName ?: entry.holder.value().description().string

  private fun formats(config: TooltipSettings): Formats {
    formats?.takeIf { it.source === config }?.let { return it }
    blocks.clear()
    return Formats(
      source = config,
      format = StaticTexts.render(config.format),
      single = StaticTexts.render(config.singleFormat),
      aboveMax = StaticTexts.render(config.aboveMaxFormat),
      description = StaticTexts.render(config.descriptionFormat),
      separator = StaticTexts.render(config.collapseSeparator),
      bookLines = config.bookLines,
      rateLines = config.rateLines.map { plain(StaticTexts.render(it)) },
    ).also { formats = it }
  }

  private fun plain(component: Component): Component =
    component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)

  private fun literal(match: String, value: String): TextReplacementConfig =
    TextReplacementConfig.builder().matchLiteral(match).replacement(value).build()

  companion object {

    const val MARKER = "deltaenchants:shown"
    private const val CACHE_LIMIT = 4096
    private val UNCHANGED = Patch(null, null, null)
    private val BY_RARITY: Comparator<Entry> =
      compareBy({ it.enchant == null }, { -(it.enchant?.definition?.rarity?.order ?: 0) })
    private val CURSES_LAST: Comparator<Entry> = compareBy { it.holder.`is`(EnchantmentTags.CURSE) }
    private const val HAD_TOOLTIP = 1
    private const val HAD_LORE = 2
    private const val STORED = 4
    private const val ONLY_LINES = 8
  }
}
