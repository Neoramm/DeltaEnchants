package io.github.neoramm.deltaenchants

import io.github.neoramm.deltaenchants.definition.DefaultFiles
import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.engine.EnchantExtension
import io.github.neoramm.deltaenchants.engine.MigrationCheck
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.migrate.EcoEnchantsProfile
import io.github.neoramm.migrator.Chains
import io.github.neoramm.migrator.Session
import io.github.neoramm.migrator.YamlIO
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.parser.PaperLookups
import io.github.neoramm.triggerengine.paper.text.MiniTextAdapter
import net.minecraft.core.Holder
import org.bukkit.Server
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Path
import java.util.logging.Logger
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class EcoEnchantsProfileTest {

  @TempDir
  lateinit var folder: Path

  @Test
  fun enchantmentsBecomeDeltaEnchantFiles() {
    val session = Session(Chains.empty())
    val enchant = EcoEnchantsProfile().convert("rage", YamlIO.parse(RAGE), session)
    assertEquals("Rage", enchant["name"])
    assertEquals(listOf("<gray>Deal <green>2-6<reset> extra damage"), enchant["description"])
    assertEquals("legendary", enchant["rarity"])
    assertEquals(listOf("#minecraft:swords", "#minecraft:axes"), enchant["supported-items"])
    assertEquals(listOf("mainhand"), enchant["slots"])
    assertEquals(listOf("minecraft:sharpness", "custom_thing"), enchant["incompatible"])
    assertEquals(mapOf("enchanting-table" to true, "villagers" to false, "loot" to true), enchant["obtain"])
    assertEquals(false, enchant["treasure"])
    assertEquals(mapOf("damage_value" to "{level} * 2"), enchant["placeholders"])
    @Suppress("UNCHECKED_CAST")
    val triggers = enchant["triggers"] as Map<String, Any>
    assertEquals(setOf("add-damage-melee-attack", "add-damage-bow-hit", "passive-passive"), triggers.keys)
    assertTrue(session.notes().warnings().any { it.contains("veryspecial") }, session.notes().warnings().toString())
  }

  @Test
  fun migratedEnchantmentsPassTheCheckOfDeltaEnchants() {
    DefaultFiles.install(folder) { throw AssertionError(it) }
    val plugin = mock(Plugin::class.java)
    val server = mock(Server::class.java)
    `when`(plugin.server).thenReturn(server)
    `when`(plugin.logger).thenReturn(Logger.getLogger("deltaenchants-migration-test"))
    `when`(plugin.name).thenReturn("DeltaEnchants")
    `when`(server.pluginManager).thenReturn(mock(PluginManager::class.java))
    val paper = PaperTriggers.create(
      plugin, { keys -> MiniTextAdapter.builder(keys.player()).build() },
      PaperLookups({ listOf() }, { listOf() }, { listOf() }), { }, { _, _ -> })
    val definitions = DefinitionReader(folder, DiagnosticCollector()).read()
    val enchants = definitions.enchants.values.mapIndexed { index, definition ->
      @Suppress("UNCHECKED_CAST")
      DeltaEnchant(index, definition, mock(Holder.Reference::class.java) as Holder<NmsEnchantment>)
    }
    val items = EnchantedItems(EnchantCatalog.of(enchants, definitions.rarities))
    val keys = EnchantExtension.install(paper) { items }
    val source = YamlIO.parse(RAGE)
    (source["effects"] as MutableList<*>).removeAt(1)
    val converted = EcoEnchantsProfile().convert("rage", source, Session(Chains.empty()))
    val file = folder.resolve("migrated/rage.yml")
    YamlIO.write(file, converted)
    assertEquals(emptyList<String>(), MigrationCheck(paper, keys, folder).validate(file))
  }

  companion object {

    private val RAGE = """
            display-name: "&cRage"
            description: "Deal &a%damage%&r extra damage"
            placeholders:
              damage: "%level% * 2"
            type: normal
            targets: [ sword, axe ]
            conflicts: [ sharpness, custom_thing ]
            rarity: veryspecial
            max-level: 3
            tradeable: false
            discoverable: true
            enchantable: true
            effects:
              - id: add_damage
                args:
                  damage: "%damage%"
                triggers: [ melee_attack, bow_attack ]
              - id: movement_speed_multiplier
                args:
                  multiplier: "1 + %level% * 0.1"
        """.trimIndent()
  }

  @Test
  fun soulboundBecomesTheSoulboundOption() {
    val keep = EcoEnchantsProfile().convert(
      "soulbound",
      YamlIO.parse("display-name: Soulbound\nmax-level: 1\n"),
      Session(Chains.empty())
    )
    assertEquals(true, keep["soulbound"])
    val once = EcoEnchantsProfile().convert(
      "soulbound", YamlIO.parse("display-name: Soulbound\nmax-level: 1\nsingle-use: true\n"),
      Session(Chains.empty())
    )
    assertEquals(mapOf("cost" to "all"), once["soulbound"])
  }
}
