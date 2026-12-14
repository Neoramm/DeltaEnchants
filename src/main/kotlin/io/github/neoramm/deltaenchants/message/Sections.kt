package io.github.neoramm.deltaenchants.message

import org.bukkit.configuration.ConfigurationSection
import java.util.*

/**
 * Order of the enchantment lines in a tooltip: as stored on the item,
 * by rarity, by type, alphabetically or by name length.
 */
enum class TooltipSort(val key: String) {
  NONE("none"),
  RARITY("rarity"),
  TYPE("type"),
  NAME("name"),
  LENGTH("length");

  companion object {

    fun find(key: String?): TooltipSort = entries.firstOrNull { it.key == key?.lowercase(Locale.ROOT) } ?: RARITY
  }
}

/**
 * How enchantments are drawn in item tooltips by the display layer,
 * which only changes what players see.
 */
data class TooltipSettings(
  val enabled: Boolean,
  val vanilla: Boolean,
  val numerals: Boolean,
  val format: String,
  val singleFormat: String,
  val aboveMaxFormat: String,
  val sort: TooltipSort,
  val descriptions: Boolean,
  val descriptionFormat: String,
  val descriptionLimit: Int,
  val playerToggle: Boolean,
  val collapseAbove: Int,
  val collapsePerLine: Int,
  val collapseSeparator: String,
  val bookLines: List<String>,
  val rateLines: List<String>,
) {

  companion object {

    fun read(section: ConfigurationSection?): TooltipSettings = TooltipSettings(
      enabled = section?.getBoolean("enabled", true) ?: true,
      vanilla = section?.getBoolean("vanilla", true) ?: true,
      numerals = section?.getBoolean("numerals", true) ?: true,
      format = section?.getString("format") ?: "%name% %level%",
      singleFormat = section?.getString("single-level-format") ?: "%name%",
      aboveMaxFormat = section?.getString("above-max-format") ?: "%name% <gold>%level%",
      sort = TooltipSort.find(section?.getString("sort")),
      descriptions = section?.getBoolean("descriptions.enabled", true) ?: true,
      descriptionFormat = section?.getString("descriptions.format") ?: "<dark_gray> %line%",
      descriptionLimit = (section?.getInt("descriptions.limit", 6) ?: 6).coerceAtLeast(0),
      playerToggle = section?.getBoolean("descriptions.player-toggle", true) ?: true,
      collapseAbove = (section?.getInt("collapse.above", 0) ?: 0).coerceAtLeast(0),
      collapsePerLine = (section?.getInt("collapse.per-line", 3) ?: 3).coerceIn(1, 16),
      collapseSeparator = section?.getString("collapse.separator") ?: "<gray>, ",
      bookLines = section?.getStringList("book-lines") ?: emptyList(),
      rateLines = section?.getStringList("rate-lines") ?: emptyList(),
    )
  }
}

/**
 * Rules for putting enchantments on items: dragging books, the maximum
 * number of enchantments and the success and destroy rates of books.
 */
data class ApplySettings(
  val dragAndDrop: Boolean,
  val maxEnchants: Int,
  val countVanilla: Boolean,
  val rates: Boolean,
  val disabledWorlds: Set<String>,
) {

  companion object {

    fun read(section: ConfigurationSection?, worlds: List<String>): ApplySettings = ApplySettings(
      dragAndDrop = section?.getBoolean("drag-and-drop", true) ?: true,
      maxEnchants = (section?.getInt("max-enchants", 0) ?: 0).coerceAtLeast(0),
      countVanilla = section?.getBoolean("count-vanilla", true) ?: true,
      rates = section?.getBoolean("rates", false) ?: false,
      disabledWorlds = worlds.toSet(),
    )
  }
}

/**
 * Changes to the enchanting table rolls: a maximum number of enchantments
 * per roll and a chance to drop each one after the first.
 */
data class TableSettings(val maxEnchants: Int, val reduction: Double) {

  companion object {

    fun read(section: ConfigurationSection?): TableSettings = TableSettings(
      maxEnchants = (section?.getInt("max-enchants", 0) ?: 0).coerceAtLeast(0),
      reduction = (section?.getDouble("reduction", 0.0) ?: 0.0).coerceIn(0.0, 100.0),
    )
  }
}

/**
 * Anvil tuning: the level where it says "Too Expensive!", a multiplier for
 * the cost, the penalty for reworking an item and colors in renames.
 */
data class AnvilSettings(
  val maxCost: Int,
  val costMultiplier: Double,
  val reworkPenalty: Boolean,
  val colorRenames: Boolean
) {

  companion object {

    fun read(section: ConfigurationSection?): AnvilSettings = AnvilSettings(
      maxCost = (section?.getInt("max-cost", 40) ?: 40).coerceIn(1, 100_000),
      costMultiplier = (section?.getDouble("cost-multiplier", 1.0) ?: 1.0).coerceIn(0.0, 100.0),
      reworkPenalty = section?.getBoolean("rework-penalty", true) ?: true,
      colorRenames = section?.getBoolean("color-renames", false) ?: false,
    )
  }
}

/**
 * Conversion of items enchanted by AdvancedEnchantments: whether it is on,
 * whether their enchantment lore is removed and where their data is found.
 */
data class AdvancedSettings(val convertItems: Boolean, val removeLore: Boolean, val keys: List<Regex>) {

  companion object {

    val DEFAULT_KEYS =
      listOf("ae_enchantment;(?<id>[a-z0-9_-]+)", "advancedenchantments:ae_enchantment[;_/]?(?<id>[a-z0-9_-]+)")

    fun read(section: ConfigurationSection?): AdvancedSettings {
      val raw = section?.getStringList("keys")?.ifEmpty { null } ?: DEFAULT_KEYS
      val keys = raw.mapNotNull { pattern -> runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull() }
        .filter { "(?<id>" in it.pattern }
      return AdvancedSettings(
        convertItems = section?.getBoolean("convert-items", false) ?: false,
        removeLore = section?.getBoolean("remove-lore", true) ?: true,
        keys = keys,
      )
    }
  }
}
