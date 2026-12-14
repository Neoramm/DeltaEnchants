package io.github.neoramm.deltaenchants.message

import io.github.neoramm.deltaenchants.definition.ApplyPrice
import io.github.neoramm.deltaenchants.definition.Prices
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

/**
 * Reloadable config.yml settings: passive interval, tooltips,
 * applying books, enchanting table, anvil and command messages.
 */
data class Settings(
  val passiveInterval: Long,
  val legacyMenu: Boolean,
  val messages: Messages,
  val tooltip: TooltipSettings = TooltipSettings.read(null),
  val apply: ApplySettings = ApplySettings.read(null, emptyList()),
  val table: TableSettings = TableSettings.read(null),
  val anvil: AnvilSettings = AnvilSettings.read(null),
  val advanced: AdvancedSettings = AdvancedSettings.read(null),
  val extras: ExtraSettings = ExtraSettings.read(null),
  val language: String = DEFAULT_LANGUAGE,
) {

  companion object {

    const val DEFAULT_LANGUAGE = "en-us"
    const val LANG = "lang"

    fun read(file: Path, texts: RichTexts? = null): Settings {
      val config = YamlConfiguration.loadConfiguration(file.toFile())
      val defaults = YamlConfiguration()
      Settings::class.java.getResourceAsStream("/config.yml")?.reader(Charsets.UTF_8)?.use { defaults.load(it) }
      config.setDefaults(defaults)
      val language = (config.getString("language") ?: DEFAULT_LANGUAGE).trim().lowercase(Locale.ROOT)
      val raw = LinkedHashMap<String, String>()
      merge(raw, bundled(DEFAULT_LANGUAGE))
      merge(raw, if (language == DEFAULT_LANGUAGE) null else bundled(language))
      merge(raw, local(file.parent?.resolve(LANG)?.resolve("$language.yml")))
      merge(raw, config.getConfigurationSection("messages"))
      return Settings(
        passiveInterval = config.getLong("passive-interval", 20).coerceIn(1, 20 * 60),
        legacyMenu = config.isConfigurationSection("menu"),
        messages = Messages(raw["prefix"] ?: "", raw, texts),
        tooltip = TooltipSettings.read(config.getConfigurationSection("tooltip")),
        apply = ApplySettings.read(config.getConfigurationSection("apply"), config.getStringList("disabled-worlds")),
        table = TableSettings.read(config.getConfigurationSection("enchanting-table")),
        anvil = AnvilSettings.read(config.getConfigurationSection("anvil")),
        advanced = AdvancedSettings.read(config.getConfigurationSection("advancedenchantments")),
        extras = ExtraSettings.read(config),
        language = language,
      )
    }

    private fun bundled(language: String): ConfigurationSection? {
      val stream = Settings::class.java.getResourceAsStream("/$LANG/$language.yml") ?: return null
      val yaml = YamlConfiguration()
      stream.reader(Charsets.UTF_8).use { yaml.load(it) }
      return yaml.getConfigurationSection("messages")
    }

    private fun local(file: Path?): ConfigurationSection? {
      if (file == null || Files.notExists(file)) {
        return null
      }
      return YamlConfiguration.loadConfiguration(file.toFile()).getConfigurationSection("messages")
    }

    private fun merge(into: MutableMap<String, String>, section: ConfigurationSection?) {
      section?.getKeys(false)?.forEach { key -> section.getString(key)?.let { into[key] = it } }
    }
  }
}

/**
 * Switches and options of the optional systems: armor sets, kits,
 * the Enchanter shop, the Tinkerer and the Alchemist.
 */
data class ExtraSettings(
  val sets: Boolean,
  val kits: Boolean,
  val enchanter: Boolean,
  val tinkerer: TinkererSettings,
  val alchemist: AlchemistSettings,
) {

  companion object {

    fun read(config: ConfigurationSection?): ExtraSettings = ExtraSettings(
      sets = config?.getBoolean("sets.enabled", true) ?: true,
      kits = config?.getBoolean("kits.enabled", true) ?: true,
      enchanter = config?.getBoolean("enchanter.enabled", true) ?: true,
      tinkerer = TinkererSettings.read(config?.getConfigurationSection("tinkerer")),
      alchemist = AlchemistSettings.read(config?.getConfigurationSection("alchemist")),
    )
  }
}

/**
 * What the Tinkerer pays: experience per enchantment level on items and
 * an item per book, both by rarity, with 'default' and 'vanilla' entries.
 */
data class TinkererSettings(
  val enabled: Boolean,
  val title: String,
  val experience: Map<String, Int>,
  val books: Map<String, String>
) {

  /**
   * Experience for one level of an enchantment of this rarity;
   * null rarity means a vanilla enchantment.
   */
  fun experience(rarity: String?): Int =
    experience[rarity ?: VANILLA] ?: if (rarity == null) 0 else experience[DEFAULT] ?: 0

  /**
   * What a book of this rarity is traded for, or null when the
   * Tinkerer does not take it.
   */
  fun book(rarity: String?): String? =
    (books[rarity ?: VANILLA] ?: books[DEFAULT])?.takeUnless { it.equals(NONE, ignoreCase = true) || it.isBlank() }

  companion object {

    const val DEFAULT = "default"
    const val VANILLA = "vanilla"
    const val NONE = "none"

    fun read(section: ConfigurationSection?): TinkererSettings {
      val experience = LinkedHashMap<String, Int>()
      section?.getConfigurationSection("experience")?.let { node ->
        node.getKeys(false).forEach { experience[it.lowercase(Locale.ROOT)] = node.getInt(it).coerceAtLeast(0) }
      }
      val books = LinkedHashMap<String, String>()
      section?.getConfigurationSection("books")?.let { node ->
        node.getKeys(false)
          .forEach { key -> node.getString(key)?.let { books[key.lowercase(Locale.ROOT)] = it.trim() } }
      }
      return TinkererSettings(
        enabled = section?.getBoolean("enabled", true) ?: true,
        title = section?.getString("title") ?: "<dark_gray>Tinkerer",
        experience = experience,
        books = books,
      )
    }
  }
}

/**
 * What the Alchemist combines and what it costs: books of the same
 * enchantment and level, and dusts of the same kind up to a value.
 */
data class AlchemistSettings(
  val enabled: Boolean,
  val title: String,
  val books: Boolean,
  val bookPrice: ApplyPrice,
  val dusts: Boolean,
  val maxDust: Int,
  val dustPrice: ApplyPrice,
) {

  companion object {

    fun read(section: ConfigurationSection?): AlchemistSettings = AlchemistSettings(
      enabled = section?.getBoolean("enabled", true) ?: true,
      title = section?.getString("title") ?: "<dark_gray>Alchemist",
      books = section?.getBoolean("books", true) ?: true,
      bookPrice = Prices.read(section?.getConfigurationSection("book-price")),
      dusts = section?.getBoolean("dusts", true) ?: true,
      maxDust = (section?.getInt("max-dust", 100) ?: 100).coerceIn(1, 100_000),
      dustPrice = Prices.read(section?.getConfigurationSection("dust-price")),
    )
  }
}
