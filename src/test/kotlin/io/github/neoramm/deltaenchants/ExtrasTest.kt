package io.github.neoramm.deltaenchants

import io.github.neoramm.deltaenchants.definition.DefaultFiles
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.engine.EnchantExtension
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.deltaenchants.engine.ItemSpecs
import io.github.neoramm.deltaenchants.extras.*
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.Settings
import io.github.neoramm.deltaenchants.message.TinkererSettings
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.parser.PaperLookups
import io.github.neoramm.triggerengine.paper.text.MiniTextAdapter
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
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

class ExtrasTest {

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

  private fun withoutEnchantments(vararg files: String) {
    for (name in files) {
      val file = folder.resolve(name)
      Files.writeString(file, Files.readString(file).replace(Regex("\\n\\s+enchantments:\\n\\s+sharpness: \\d+"), ""))
    }
  }

  private fun plain(settings: Settings, key: String): String =
    PlainTextComponentSerializer.plainText().serialize(settings.messages.get(key))

  @Test
  fun defaultSpecialItemsKitsAndSetsLoad() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    withoutEnchantments("kits/starter.yml", "sets/reaper-scythe.yml")
    val phantom = folder.resolve("sets/phantom.yml")
    Files.writeString(phantom, Files.readString(phantom).substringBefore("  fast:"))
    val (paper, keys) = engine()
    val specs = ItemSpecs(paper, keys)
    val diagnostics = DiagnosticCollector()
    val specials = SpecialReader(specs, folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    assertTrue(specials.enabled)
    assertEquals(SpecialKind.MAGIC_DUST, specials.items["magic-dust"]?.kind)
    assertEquals("1-10", specials.items["magic-dust"]?.value.toString())
    assertEquals(Stat.SOULS, specials.items["soul-tracker"]?.stat)
    assertEquals(2, specials.items["secret-dust"]?.rewards?.size)
    assertEquals(1L, specials.soulsPerPlayerKill)
    assertEquals(5, specials.display.trackers.size)

    val kits = KitReader(specs, folder, diagnostics).read()
    assertFalse(diagnostics.hasErrors(), diagnostics.all().toString())
    val starter = kits.getValue("starter")
    assertEquals(86_400_000L, starter.cooldown)
    assertNull(starter.permission)
    assertEquals(6, starter.entries.size)
    assertEquals(2, starter.entries[0].amount)
    assertEquals("deltaenchants:random-book/common", starter.entries[0].give)

    val session = paper.engine().beginLoad("deltaenchants-test")
    val sets = SetReader(specs, folder, session) { TriggerHolder.GLOBAL }.read()
    assertFalse(session.diagnostics().hasErrors(), session.diagnostics().all().toString())
    assertEquals(4, sets.getValue("phantom").required)
    assertEquals(PieceSlot.FEET, sets.getValue("phantom").pieces.getValue("boots").slot)
    assertEquals(1, sets.getValue("reaper-scythe").required)
    assertEquals(PieceSlot.HAND, sets.getValue("reaper-scythe").pieces.getValue("scythe").slot)
  }

  @Test
  fun brokenSpecialItemsAreReported() {
    write(
      "items.yml", """
            items:
              odd:
                kind: teleporter
                item: {material: PAPER}
              tracker:
                kind: tracker
                item: {material: NAME_TAG}
              box:
                kind: box
                item: {material: CHEST}
              "Bad Id":
                item: {material: PAPER}
        """
    )
    write(
      "kits/broken.yml", """
            cooldown: soon
            items: []
        """
    )
    val (paper, keys) = engine()
    val specs = ItemSpecs(paper, keys)
    val diagnostics = DiagnosticCollector()
    SpecialReader(specs, folder, diagnostics).read()
    KitReader(specs, folder, diagnostics).read()
    val messages = diagnostics.all().filter { it.isError }.map { it.message() }
    assertTrue(messages.any { it.contains("teleporter") }, messages.toString())
    assertTrue(messages.any { it.contains("needs 'stat'") }, messages.toString())
    assertTrue(messages.any { it.contains("needs 'rewards'") }, messages.toString())
    assertTrue(messages.any { it.contains("Bad Id") }, messages.toString())
    assertTrue(messages.any { it.contains("soon") }, messages.toString())
    assertTrue(messages.any { it.contains("needs 'items'") }, messages.toString())
  }

  @Test
  fun languagesAndOverrides() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    assertEquals("Only a player can use this.", plain(Settings.read(folder.resolve("config.yml")), "players-only"))
    write(
      "config.yml", """
            language: es-es
            messages:
              reload-busy: "<red>Wait"
        """
    )
    val spanish = Settings.read(folder.resolve("config.yml"))
    assertEquals("es-es", spanish.language)
    assertEquals("Solo un jugador puede usar esto.", plain(spanish, "players-only"))
    assertEquals("Wait", plain(spanish, "reload-busy"))
    write(
      "lang/es-es.yml", """
            messages:
              players-only: "Solo jugadores"
        """
    )
    val local = Settings.read(folder.resolve("config.yml"))
    assertEquals("Solo jugadores", plain(local, "players-only"))
    assertEquals("Wait", plain(local, "reload-busy"), "config.yml wins over the language file")
    assertEquals("gratis", plain(local, "price-free"), "missing keys come from the bundled language")
    write("config.yml", "language: xx-yy")
    assertEquals("Only a player can use this.", plain(Settings.read(folder.resolve("config.yml")), "players-only"))
  }

  @Test
  fun extraSettingsHaveDefaults() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    val extras = Settings.read(folder.resolve("config.yml")).extras
    assertTrue(extras.sets && extras.kits && extras.enchanter)
    assertEquals(20, extras.tinkerer.experience("epic"))
    assertEquals(60, extras.tinkerer.experience("legendary"))
    assertEquals(10, extras.tinkerer.experience(null))
    assertEquals("deltaenchants:item/secret-dust", extras.tinkerer.book("rare"))
    assertEquals(2, extras.alchemist.bookPrice.levels)
    assertTrue(extras.alchemist.bookPrice.perLevel)
    assertEquals(100, extras.alchemist.maxDust)
    val refusing = TinkererSettings(true, "", mapOf("default" to 5), mapOf("default" to "none", "rare" to "DIAMOND"))
    assertNull(refusing.book("common"))
    assertEquals("DIAMOND", refusing.book("rare"))
    assertEquals(0, refusing.experience(null), "vanilla pays nothing unless it is listed")
  }

  @Test
  fun durationsAndAlchemy() {
    assertEquals(30_000L, Durations.parse("30"))
    assertEquals(90_000L, Durations.parse("1m30s"))
    assertEquals(129_600_000L, Durations.parse("1d12h"))
    assertEquals(604_800_000L, Durations.parse("1w"))
    assertEquals(0L, Durations.parse("0"))
    assertNull(Durations.parse("soon"))
    assertNull(Durations.parse("5x"))
    assertEquals("1d 12h", Durations.format(129_600_000L))
    assertEquals("1m 30s", Durations.format(89_500L))
    assertEquals("0s", Durations.format(0))
    assertEquals(15.0, Alchemy.dust(7.0, 8.0, 100))
    assertEquals(100.0, Alchemy.dust(70.0, 80.0, 100))
    assertEquals(75, Alchemy.average(60, 90))
  }
}
