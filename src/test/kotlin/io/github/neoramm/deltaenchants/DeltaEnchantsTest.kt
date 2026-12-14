package io.github.neoramm.deltaenchants

import io.github.neoramm.deltaenchants.api.Activation
import io.github.neoramm.deltaenchants.api.DeltaEnchantsApi
import io.github.neoramm.deltaenchants.definition.*
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.engine.EnchantExtension
import io.github.neoramm.deltaenchants.engine.EnchantLoader
import io.github.neoramm.deltaenchants.gui.EnchantMenus
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Messages
import io.github.neoramm.deltaenchants.message.RichTexts
import io.github.neoramm.deltaenchants.registry.CodeRegistry
import io.github.neoramm.triggerengine.core.compile.CompileResult
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.gui.MenuService
import io.github.neoramm.triggerengine.paper.parser.PaperLookups
import io.github.neoramm.triggerengine.paper.text.MiniTextAdapter
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.minecraft.core.Holder
import org.bukkit.Material
import org.bukkit.Server
import org.bukkit.entity.Player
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
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class DeltaEnchantsTest {

  @TempDir
  lateinit var folder: Path

  private fun defaults(): Definitions {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    return definitions
  }

  @Test
  fun defaultDefinitionsAreValid() {
    val definitions = defaults()
    assertEquals(DefaultFiles.ENCHANTS.toSet(), definitions.enchants.keys)
    assertEquals(listOf("common", "uncommon", "rare", "epic", "legendary", "curse"), definitions.rarities.keys.toList())
    val vampirismo = definitions.enchants.getValue("vampirism")
    assertEquals("deltaenchants:vampirism", vampirismo.key.asString())
    assertEquals(5, vampirismo.maxLevel)
    assertEquals(1, vampirismo.weight)
    assertEquals(listOf("deltaenchants:seismic-slam"), vampirismo.incompatible)
    val tormenta = definitions.enchants.getValue("storm")
    assertTrue(tormenta.treasure)
    assertFalse(Channel.ENCHANTING_TABLE in tormenta.obtain)
    assertTrue(Channel.LOOT in tormenta.obtain)
    assertTrue(definitions.enchants.getValue("fragility").curse)
    assertEquals(listOf(SlotGroup.FEET), definitions.enchants.getValue("swiftness").slots)
    assertEquals(StackMode.HIGHEST, definitions.enchants.getValue("cushioning").stack)
  }

  @Test
  fun invalidDefinitionsReportEveryError() {
    defaults()
    Files.writeString(
      folder.resolve("enchants/roto.yml"), """
            name: Broken
            rarity: rarisimo
            max-level: 300
            slots: [manos]
            supported-items: ["no valido!"]
            obtain: { mesa: true }
            triggers: {}
        """.trimIndent()
    )
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    assertFalse("roto" in definitions.enchants)
    val errors = diagnostics.all().filter { it.isError }
    assertEquals(5, errors.size, errors.toString())
    assertTrue(errors.any { it.message().contains("rarisimo") && it.hint()!!.contains("rare") }, errors.toString())
    assertTrue(errors.any { it.message().contains("manos") && it.hint()!!.contains("hand") }, errors.toString())
  }

  private fun withoutRegistryElements() {
    Files.list(folder.resolve("enchants")).use { files ->
      files.forEach { file ->
        val text = Files.readString(file)
          .replace(Regex("(?m)^\\s*- (particle|sound):.*\\n"), "")
          .replace(Regex("(?m)^display-item:.*\\n"), "")
          .replace(Regex("- effect:\\n(\\s{10}.*\\n)+"), "- actionbar: \"effect\"\n")
          .replace(Regex("(?m)^(\\s*)- (permanent-effect|attribute): .*$"), "$1- telekinesis")
        Files.writeString(file, text)
      }
    }
  }

  @Test
  fun defaultTriggersCompile() {
    val definitions = defaults()
    withoutRegistryElements()
    val plugin = mock(Plugin::class.java)
    val server = mock(Server::class.java)
    `when`(plugin.server).thenReturn(server)
    `when`(plugin.logger).thenReturn(Logger.getLogger("deltaenchants-test"))
    `when`(plugin.name).thenReturn("DeltaEnchants")
    `when`(server.pluginManager).thenReturn(mock(PluginManager::class.java))
    val paper = PaperTriggers.create(
      plugin, { keys -> MiniTextAdapter.builder(keys.player()).build() },
      // The default enchantments use real block tags, which this mock cannot load.
      PaperLookups({ listOf() }, { listOf() }, { listOf(Material.STONE) }), { }, { _, _ -> })
    val enchants = definitions.enchants.values.mapIndexed { index, definition ->
      @Suppress("UNCHECKED_CAST")
      DeltaEnchant(index, definition, mock(Holder.Reference::class.java) as Holder<NmsEnchantment>)
    }
    val catalog = EnchantCatalog.of(enchants, definitions.rarities)
    val items = EnchantedItems(catalog)
    val keys = EnchantExtension.install(paper) { items }
    val loader = EnchantLoader(paper, folder, catalog, keys, items, references = { _, _, _ -> })
    val result: CompileResult = loader.commit(loader.stage())
    assertTrue(result.published(), result.diagnostics().toString())
    assertEquals(26, result.triggerCount())
    assertTrue(catalog.find("fragility")!!.display.eventItem)
    assertFalse(catalog.find("deltaenchants:vampirism")!!.display.eventItem)
    assertEquals(2, catalog.find("vampirism")!!.display.description.size)

    val diagnostics = DiagnosticCollector()
    val texts = RichTexts(paper, keys, Logger.getLogger("deltaenchants-test"))
    val steve = mock(Player::class.java)
    `when`(steve.name).thenReturn("Steve")
    val message = Messages("", mapOf("hello" to "<green>Hello {player}, %name% level %max_level%"), texts)
      .get(steve, "hello", "name" to Component.text("Vampirism"), "max_level" to Component.text(5))
    assertEquals("Hello Steve, Vampirism level 5", PlainTextComponentSerializer.plainText().serialize(message))
    val enchantMenus =
      EnchantMenus(paper.engine(), keys, catalog, Books(items), texts, MenuService(plugin)) { Messages("", emptyMap()) }
    val menus = enchantMenus.load(folder.resolve("menus"), diagnostics)
    assertTrue(diagnostics.all().isEmpty(), diagnostics.all().toString())
    assertEquals(45, menus!!.list.paged()[0].slots().size)
    assertEquals((28..34).toList(), menus.info.paged()[0].slots())
    assertTrue(menus.info.icons().any { it.action() == "back" && it.slots() == listOf(45) })
    assertTrue(menus.info.icons().any { it.item() == null && it.slots() == listOf(13) })

    Files.writeString(
      folder.resolve("menus/enchants.yml"), """
            title: Broken
            layout: ["EEEE", "EEEEEEEEE"]
            icons:
              E: {content: levels}
        """.trimIndent()
    )
    val broken = DiagnosticCollector()
    assertEquals(null, enchantMenus.load(folder.resolve("menus"), broken))
    assertTrue(broken.all().any { it.message().contains("has 4 characters") }, broken.all().toString())
  }

  @Test
  fun codeEnchantmentsAreValidatedLikeFiles() {
    val files = defaults()
    DeltaEnchantsApi.enchantment("from-code") {
      name("From code")
      description("<gray>Line one", "<gray>Line two")
      rarity("epic")
      maxLevel(4)
      supportedItems("#minecraft:swords")
      slots(SlotGroup.MAINHAND, SlotGroup.OFFHAND)
      incompatible("vampirism")
      obtain(Channel.LOOT)
      treasure()
      stack(StackMode.SUM)
      activation(Activation.EVENT_ITEM)
      triggers {
        trigger("greeting") {
          on("passive")
          actions { "message"("hello {player}") }
        }
      }
    }
    DeltaEnchantsApi.enchantment("roto-de-codigo") {
      rarity("inexistente")
      maxLevel(0)
    }
    DeltaEnchantsApi.enchantment("seismic-slam") {
      supportedItems("#minecraft:swords")
    }
    val diagnostics = DiagnosticCollector()
    val (definitions, code) = CodeRegistry.close(files, diagnostics)
    val definition = definitions.enchants.getValue("from-code")
    assertEquals("deltaenchants:from-code", definition.key.asString())
    assertEquals(4, definition.maxLevel)
    assertEquals(listOf(SlotGroup.MAINHAND, SlotGroup.OFFHAND), definition.slots)
    assertEquals(setOf(Channel.LOOT, Channel.FISHING), definition.obtain)
    assertEquals(StackMode.SUM, definition.stack)
    assertEquals(listOf("deltaenchants:vampirism"), definition.incompatible)
    assertEquals(setOf("from-code"), code.keys)
    assertEquals(DefaultFiles.ENCHANTS.size + 1, definitions.enchants.size)
    val errors = diagnostics.all().filter { it.isError }.map { it.message() }
    assertTrue(errors.any { it.contains("inexistente") }, errors.toString())
    assertTrue(errors.any { it.contains("seismic-slam") && it.contains("already exists") }, errors.toString())
    assertTrue(runCatching { DeltaEnchantsApi.enchantment("late") { } }.exceptionOrNull() is IllegalStateException)
  }
}
