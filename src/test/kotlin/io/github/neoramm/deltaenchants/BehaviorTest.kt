package io.github.neoramm.deltaenchants

import io.github.neoramm.deltaenchants.api.EnchantBuilder
import io.github.neoramm.deltaenchants.apply.Obtaining
import io.github.neoramm.deltaenchants.definition.*
import io.github.neoramm.deltaenchants.display.Numerals
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.engine.BookHolder
import io.github.neoramm.deltaenchants.engine.EnchantExtension
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.deltaenchants.engine.RulesReader
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Settings
import io.github.neoramm.deltaenchants.message.TooltipSort
import io.github.neoramm.deltaenchants.registry.EnchantRegistrar
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.config.YamlConfigNode
import io.github.neoramm.triggerengine.paper.parser.PaperLookups
import io.github.neoramm.triggerengine.paper.text.MiniTextAdapter
import io.papermc.paper.registry.keys.tags.EnchantmentTagKeys
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Logger

class BehaviorTest {

  @TempDir
  lateinit var folder: Path

  private fun engine(): Pair<PaperTriggers, EnchantKeys> {
    val plugin = mock(Plugin::class.java)
    val server = mock(Server::class.java)
    `when`(plugin.server).thenReturn(server)
    `when`(plugin.logger).thenReturn(Logger.getLogger("deltaenchants-test"))
    `when`(plugin.name).thenReturn("DeltaEnchants")
    `when`(server.pluginManager).thenReturn(mock(PluginManager::class.java))
    val paper = PaperTriggers.create(
      plugin, { keys -> MiniTextAdapter.builder(keys.player()).build() },
      PaperLookups({ listOf() }, { listOf() }, { listOf() }), { }, { _, _ -> })
    val keys = EnchantExtension.install(paper) { EnchantedItems(EnchantCatalog.of(emptyList(), emptyMap())) }
    return paper to keys
  }

  private fun write(name: String, text: String) {
    val file = folder.resolve(name)
    Files.createDirectories(file.parent)
    Files.writeString(file, text.trimIndent())
  }

  @Test
  fun numeralsGoAboveTen() {
    assertEquals("I", Numerals.roman(1))
    assertEquals("XI", Numerals.roman(11))
    assertEquals("XLIX", Numerals.roman(49))
    assertEquals("CCLV", Numerals.roman(255))
    assertEquals("4000", Numerals.roman(4000))
    assertEquals("7", Numerals.level(7, false))
  }

  @Test
  fun typesHaveDefaultsAndValidation() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    val diagnostics = DiagnosticCollector()
    val types = TypeReader(folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertEquals(listOf("normal", "special"), types.keys.toList())
    assertEquals(1, types.getValue("special").limit)
    assertFalse(types.getValue("special").grindstone)
    assertEquals(0.5, types.getValue("special").highLevelBias)

    write(
      "types.yml", """
            types:
              broken:
                limit: -1
                high-level-bias: 2
                colour: red
        """
    )
    val broken = DiagnosticCollector()
    assertTrue(TypeReader(folder, broken).read().keys == setOf(TypeReader.FALLBACK.id))
    assertEquals(3, broken.all().count { it.isError }, broken.all().toString())

    Files.delete(folder.resolve("types.yml"))
    assertEquals(mapOf(TypeReader.FALLBACK.id to TypeReader.FALLBACK), TypeReader(folder, DiagnosticCollector()).read())
  }

  @Test
  fun obtainAcceptsChances() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "enchants/chancy.yml", """
            name: Chancy
            supported-items: ["#minecraft:swords"]
            obtain: { enchanting-table: 25%, villagers: false, loot: false, fishing: true }
        """
    )
    val diagnostics = DiagnosticCollector()
    val definition = DefinitionReader(folder, diagnostics).read().enchants.getValue("chancy")
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertTrue(Channel.ENCHANTING_TABLE in definition.obtain)
    assertTrue(Channel.FISHING in definition.obtain)
    assertFalse(Channel.LOOT in definition.obtain)
    assertFalse(Channel.VILLAGERS in definition.obtain)
    assertTrue(EnchantmentTagKeys.ON_RANDOM_LOOT in Channel.FISHING.tags)
  }

  @Test
  fun obtainSeparatesLootAndFishing() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "enchants/loot-only.yml", """
            name: Loot Only
            supported-items: ["#minecraft:swords"]
            obtain: { loot: true, fishing: false }
        """
    )
    write(
      "enchants/fish-only.yml", """
            name: Fish Only
            supported-items: ["#minecraft:swords"]
            obtain: { loot: false, fishing: true }
        """
    )
    write(
      "enchants/both.yml", """
            name: Both
            supported-items: ["#minecraft:swords"]
            obtain: { loot: true, fishing: true }
        """
    )
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    val lootOnly = definitions.enchants.getValue("loot-only")
    assertTrue(Channel.LOOT in lootOnly.obtain)
    assertFalse(Channel.FISHING in lootOnly.obtain)
    val fishOnly = definitions.enchants.getValue("fish-only")
    assertTrue(Channel.FISHING in fishOnly.obtain)
    assertFalse(Channel.LOOT in fishOnly.obtain)
    val both = definitions.enchants.getValue("both")
    assertTrue(Channel.LOOT in both.obtain)
    assertTrue(Channel.FISHING in both.obtain)
    assertEquals(
      1, EnchantRegistrar.tags(both).count { it == EnchantmentTagKeys.ON_RANDOM_LOOT },
      "loot and fishing share one tag"
    )
  }

  @Test
  fun fishingInheritsFromFinalLoot() {
    write(
      "rarities.yml", """
            rarities:
              inherited:
                name: Inherited
                obtain: { loot: 50% }
              explicit:
                name: Explicit
                obtain: { fishing: 40% }
              blocked:
                name: Blocked
                obtain: { loot: 100% }
        """
    )
    write(
      "enchants/inherited.yml", """
            name: Inherited
            rarity: inherited
            supported-items: ["#minecraft:swords"]
            obtain: { loot: 100% }
        """
    )
    write(
      "enchants/explicit.yml", """
            name: Explicit
            rarity: explicit
            supported-items: ["#minecraft:swords"]
            obtain: { loot: 100% }
        """
    )
    write(
      "enchants/blocked.yml", """
            name: Blocked
            rarity: blocked
            supported-items: ["#minecraft:swords"]
            obtain: { fishing: false }
        """
    )
    val (paper, keys) = engine()
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    val reader = RulesReader(paper, keys, folder, diagnostics)
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    val inherited = reader.read(
      definitions.enchants.getValue("inherited"),
      definitions.nodes.getValue("inherited"), BookHolder("inherited", keys)
    )
    assertEquals(100.0, inherited.chance(Source.FISHING), "fishing follows the final merged loot")
    val explicit = reader.read(
      definitions.enchants.getValue("explicit"),
      definitions.nodes.getValue("explicit"), BookHolder("explicit", keys)
    )
    assertEquals(40.0, explicit.chance(Source.FISHING), "an explicit fishing chance wins over loot")
    val blocked = reader.read(
      definitions.enchants.getValue("blocked"),
      definitions.nodes.getValue("blocked"), BookHolder("blocked", keys)
    )
    assertEquals(0.0, blocked.chance(Source.FISHING), "fishing: false disables the inheritance")
  }

  @Test
  fun mobAndTradedChancesParse() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "enchants/gear.yml", """
            name: Gear
            supported-items: ["#minecraft:swords"]
            obtain: { mob-equipment: 25%, traded-equipment: 10% }
        """
    )
    val (paper, keys) = engine()
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    val definition = definitions.enchants.getValue("gear")
    val rules = RulesReader(paper, keys, folder, diagnostics).read(
      definition,
      definitions.nodes.getValue("gear"), BookHolder("gear", keys)
    )
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertTrue(Channel.MOB_EQUIPMENT in definition.obtain)
    assertTrue(Channel.TRADED_EQUIPMENT in definition.obtain)
    assertEquals(25.0, rules.chance(Source.MOB_EQUIPMENT))
    assertEquals(10.0, rules.chance(Source.TRADED_EQUIPMENT))
  }

  @Test
  fun chanceZeroRemovesTag() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "enchants/never.yml", """
            name: Never
            supported-items: ["#minecraft:swords"]
            obtain: { mob-equipment: 0% }
        """
    )
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertFalse(Channel.MOB_EQUIPMENT in definitions.enchants.getValue("never").obtain)
  }

  @Test
  fun builderCanSetChances() {
    val chanced = EnchantBuilder("chanced").obtain(Channel.VILLAGERS, 30)
    assertEquals("30%", (chanced.entries()["obtain"] as Map<*, *>)[Channel.VILLAGERS.key])
    val both = EnchantBuilder("both").obtain(Channel.VILLAGERS, 30).obtain(Channel.LOOT, 10)
    val obtain = both.entries()["obtain"] as Map<*, *>
    assertEquals("30%", obtain[Channel.VILLAGERS.key], "existing chances are preserved")
    assertEquals("10%", obtain[Channel.LOOT.key])
    val inherited = EnchantBuilder("inherited").obtain(Channel.LOOT)
    assertFalse((inherited.entries()["obtain"] as Map<*, *>).containsKey(Channel.FISHING.key))
    assertThrows(IllegalArgumentException::class.java) { EnchantBuilder("broken").obtain(Channel.LOOT, 101) }
  }

  @Test
  fun chancesOfZeroAndOneHundredAreAbsolute() {
    assertFalse(Obtaining.shouldKeep(0.0, 0.0))
    assertTrue(Obtaining.shouldKeep(100.0, 99.999))
    assertFalse(Obtaining.shouldKeep(50.0, 50.0))
    assertTrue(Obtaining.shouldKeep(50.0, 49.999))
  }

  @Test
  fun rulesMergeBooksFromConfigRarityAndEnchantment() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "config.yml", """
            books:
              stackable: false
              max-stack: 32
              success: 80-100
              destroy: 5
        """
    )
    write(
      "enchants/custom.yml", """
            name: Custom
            rarity: legendary
            type: special
            supported-items: ["#minecraft:swords"]
            requires: { vampirism: 2, minecraft:sharpness: 1 }
            replaces: [storm]
            drag-and-drop: false
            removable: true
            disabled-worlds: [world_nether]
            minimum-table-level: 20
            applies-to: "Swords only"
            price: { money: 150.5, levels: 3, items: ["DIAMOND 2", "EMERALD"], per-level: true }
            soulbound: { chance: 40%, cost: level }
            obtain: { villagers: 30%, loot: false }
            book:
              item:
                material: PAPER
                name: "<gold>{enchant} {level}"
              stackable: true
        """
    )
    val (paper, keys) = engine()
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    val reader = RulesReader(paper, keys, folder, diagnostics)
    val definition = definitions.enchants.getValue("custom")
    val rules = reader.read(definition, definitions.nodes.getValue("custom"), BookHolder("custom", keys))
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertEquals("special", rules.type.id)
    assertEquals(mapOf("deltaenchants:vampirism" to 2, "minecraft:sharpness" to 1), rules.requires)
    assertEquals(listOf("deltaenchants:storm"), rules.replaces)
    assertFalse(rules.dragAndDrop)
    assertTrue(rules.removable, "the file wins over the grindstone rule of the type")
    assertEquals(setOf("world_nether"), rules.disabledWorlds)
    assertEquals(20, rules.minTableLevel)
    assertEquals("Swords only", rules.appliesTo)
    assertEquals(150.5, rules.price.money)
    assertEquals(mapOf(Material.DIAMOND to 2, Material.EMERALD to 1), rules.price.items)
    assertTrue(rules.price.perLevel)
    assertEquals(40.0, rules.soulbound.chance)
    assertEquals(SoulboundCost.LEVEL, rules.soulbound.cost)
    assertEquals(30.0, rules.chance(Source.VILLAGERS))
    assertEquals(0.0, rules.chance(Source.LOOT))
    assertEquals(0.0, rules.chance(Source.FISHING), "fishing follows loot unless it is set")
    assertEquals(0.0, rules.chance(Source.ENCHANTING_TABLE), "legendary rarity is not on the table")
    assertTrue(rules.book.stackable)
    assertEquals(32, rules.book.maxStack, "max-stack comes from config.yml")
    assertEquals(Rate(80, 100), rules.book.success)
    assertEquals(Rate(5, 5), rules.book.destroy)
    assertEquals(Material.PAPER, rules.book.item!!.material(), "the enchantment wins over the rarity")

    val vampirism = reader.read(
      definitions.enchants.getValue("vampirism"), definitions.nodes.getValue("vampirism"),
      BookHolder("vampirism", keys)
    )
    assertEquals("normal", vampirism.type.id)
    assertNull(vampirism.book.item)
    assertFalse(vampirism.book.stackable)
    assertEquals("Swords, Axes", vampirism.appliesTo)
    val storm = reader.read(
      definitions.enchants.getValue("storm"),
      definitions.nodes.getValue("storm"),
      BookHolder("storm", keys)
    )
    assertEquals(Material.ENCHANTED_BOOK, storm.book.item!!.material(), "legendary books come from rarities.yml")
    assertEquals(50.0, storm.chance(Source.VILLAGERS), "the chance comes from the rarity")
  }

  @Test
  fun invalidRulesAreReported() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    write(
      "enchants/bad.yml", """
            name: Bad
            type: mythic
            supported-items: ["#minecraft:swords"]
            price: { money: -5, items: ["NOT_AN_ITEM 2"] }
            soulbound: { cost: everything }
            book: { max-stack: 500, success: 120, shiny: true }
        """
    )
    write(
      "enchants/often.yml", """
            supported-items: ["#minecraft:swords"]
            obtain: { villagers: often }
        """
    )
    val (paper, keys) = engine()
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    assertFalse("often" in definitions.enchants)
    RulesReader(paper, keys, folder, diagnostics).read(
      definitions.enchants.getValue("bad"), definitions.nodes.getValue("bad"),
      BookHolder("bad", keys)
    )
    val messages = diagnostics.all().filter { it.isError }.map { it.message() }
    assertTrue(messages.any { it.contains("often") }, messages.toString())
    assertTrue(messages.any { it.contains("mythic") }, messages.toString())
    assertTrue(messages.any { it.contains("NOT_AN_ITEM") }, messages.toString())
    assertTrue(messages.any { it.contains("everything") }, messages.toString())
    assertTrue(messages.any { it.contains("max-stack") }, messages.toString())
    assertTrue(messages.any { it.contains("success") }, messages.toString())
    assertTrue(messages.any { it.contains("shiny") }, messages.toString())
  }

  @Test
  fun descriptionsPerLevel() {
    write(
      "text.yml", """
            single: "<gray>One line"
            levels:
              1: ["<gray>Weak"]
              3: ["<gray>Strong", "<gray>Very"]
            broken:
              zero: ["x"]
        """
    )
    val diagnostics = DiagnosticCollector()
    val root = YamlConfigNode.load(folder.resolve("text.yml"), diagnostics)!!
    val plain = PlainTextComponentSerializer.plainText()
    assertEquals(listOf("One line"), Descriptions.read(root.get("single"), diagnostics).general.map(plain::serialize))
    val levels = Descriptions.read(root.get("levels"), diagnostics)
    assertEquals(listOf("Weak"), levels.general.map(plain::serialize))
    assertEquals(listOf("Weak"), levels.levels.floorEntry(2).value.map(plain::serialize))
    assertEquals(listOf("Strong", "Very"), levels.levels.floorEntry(5).value.map(plain::serialize))
    assertFalse(diagnostics.hasErrors())
    Descriptions.read(root.get("broken"), diagnostics)
    assertTrue(diagnostics.all().any { it.message().contains("'zero' is not a level") })
  }

  @Test
  fun ratesRollInsideTheirRange() {
    val rate = Rate(60, 70)
    repeat(200) { assertTrue(rate.roll() in 60..70) }
    assertEquals(100, Rate.ALWAYS.roll())
    assertEquals("60-70", rate.toString())
  }

  @Test
  fun defaultSettingsAreRead() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    val settings = Settings.read(folder.resolve("config.yml"))
    assertTrue(settings.tooltip.enabled)
    assertTrue(settings.tooltip.numerals)
    assertEquals(TooltipSort.RARITY, settings.tooltip.sort)
    assertEquals(6, settings.tooltip.descriptionLimit)
    assertEquals(10, settings.tooltip.collapseAbove)
    assertTrue(settings.apply.dragAndDrop)
    assertFalse(settings.apply.rates)
    assertEquals(0, settings.apply.maxEnchants)
    assertEquals(40, settings.anvil.maxCost)
    assertTrue(settings.anvil.reworkPenalty)
    assertEquals(0, settings.table.maxEnchants)

    write(
      "config.yml", """
            disabled-worlds: [world_the_end]
            tooltip: { enabled: false, sort: name }
            apply: { max-enchants: 5, rates: true }
            anvil: { max-cost: 100, rework-penalty: false }
        """
    )
    val changed = Settings.read(folder.resolve("config.yml"))
    assertFalse(changed.tooltip.enabled)
    assertEquals(TooltipSort.NAME, changed.tooltip.sort)
    assertTrue(changed.tooltip.numerals, "missing keys fall back to the defaults")
    assertEquals(5, changed.apply.maxEnchants)
    assertTrue(changed.apply.rates)
    assertTrue(changed.apply.dragAndDrop)
    assertEquals(setOf("world_the_end"), changed.apply.disabledWorlds)
    assertEquals(100, changed.anvil.maxCost)
    assertFalse(changed.anvil.reworkPenalty)
  }
}
