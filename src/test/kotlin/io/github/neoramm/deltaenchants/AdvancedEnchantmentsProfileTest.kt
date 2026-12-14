package io.github.neoramm.deltaenchants

import io.github.neoramm.deltaenchants.migrate.AdvancedEnchantmentsProfile
import io.github.neoramm.migrator.Migrator
import io.github.neoramm.migrator.YamlIO
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class AdvancedEnchantmentsProfileTest {

  @TempDir
  lateinit var plugins: Path

  private fun migrate(): Path {
    val source = Files.createDirectories(plugins.resolve("AdvancedEnchantments"))
    Files.writeString(
      source.resolve("groups.yml"), """
            groups:
              SIMPLE:
                global-color: "&7"
                group-name: "Simple"
              MYTHIC:
                global-color: "&5"
                group-name: "Mythic"
        """.trimIndent()
    )
    Files.writeString(
      source.resolve("enchantments.yml"), """
            fury:
              display: '%group-color%Fury'
              description: "Chance to hit harder\nand slow the enemy."
              applies-to: Swords
              type: ATTACK;ATTACK_MOB
              group: SIMPLE
              applies:
                - ALL_SWORD
                - GOLD_AXE
              settings:
                showActionBar: true
                required-enchants:
                  - "sharpener:2"
                removed-enchants:
                  - rage
                not-applyable-with:
                  - calm
                removeable: false
                disabled-worlds: [lobby]
              levels:
                1:
                  chance: 10
                  cooldown: 5
                  conditions:
                    - '%victim health% < 10 : %allow%'
                  effects:
                    - 'INCREASE_DAMAGE:20'
                    - 'POTION:SLOW:0:40 @Victim'
                2:
                  chance: 20
                  souls: 5
                  cooldown: '<math>10 - %level% * 2</math>'
                  description: "Now even harder."
                  conditions:
                    - '%souls on item% >= 20 : %allow%'
                  effects:
                    - 'INCREASE_DAMAGE:40'
                    - 'ADD_SOULS:2'
            stoneskin:
              display: '%group-color%Stoneskin'
              description: Resistance while worn.
              type: EFFECT_STATIC
              group: MYTHIC
              applies:
                - DIAMOND_ARMOR
              levels:
                1:
                  effects:
                    - 'POTION:DAMAGE_RESISTANCE:0'
            phoenix:
              display: Phoenix
              type: DEATH
              group: MYTHIC
              applies: [ALL_CHESTPLATE]
              levels:
                1:
                  chance: 50
                  effects:
                    - REVIVE @Victim
                    - KEEP_ON_DEATH
            hidden:
              enabled: false
              display: Hidden
              type: ATTACK
              applies: [ALL_SWORD]
              levels:
                1:
                  effects: ['KILL @Victim']
        """.trimIndent()
    )
    val result = Migrator.run(
      AdvancedEnchantmentsProfile { setOf("common", "uncommon", "rare", "epic", "legendary") },
      plugins,
      null
    )
    assertEquals(3, result.converted(), result.report())
    assertEquals(0, result.invalid(), result.report())
    return plugins.resolve("DeltaEnchants/migrated")
  }

  private fun on(trigger: Map<*, *>): Any? = trigger["on"] ?: trigger[true]

  @Suppress("UNCHECKED_CAST")
  private fun read(file: Path): Map<String, Any?> = YamlIO.read(file) as Map<String, Any?>

  @Test
  fun convertsTheStructureOfEveryEnchantment() {
    val output = migrate()
    val fury = read(output.resolve("enchants/fury.yml"))
    assertEquals("Fury", fury["name"])
    assertEquals("common", fury["rarity"])
    assertEquals(2, fury["max-level"])
    assertEquals(listOf("#minecraft:swords", "minecraft:golden_axe"), fury["supported-items"])
    assertEquals(listOf("mainhand"), fury["slots"])
    assertEquals(mapOf("sharpener" to 2), fury["requires"])
    assertEquals(listOf("rage"), fury["replaces"])
    assertEquals(listOf("calm"), fury["incompatible"])
    assertEquals(false, fury["removable"])
    assertEquals(listOf("lobby"), fury["disabled-worlds"])
    assertEquals(
      mapOf(
        1 to listOf("<gray>Chance to hit harder", "<gray>and slow the enemy."),
        2 to listOf("<gray>Now even harder.")
      ),
      fury["description"]
    )
    val triggers = fury["triggers"] as Map<*, *>
    assertEquals(setOf("attack-1", "attack-2"), triggers.keys)
    val first = triggers["attack-1"] as Map<*, *>
    assertEquals("attack", on(first))
    assertEquals(listOf("{level} == 1", "{target.health} < 10", mapOf("chance" to "10%")), first["if"])
    assertEquals("5s", first["cooldown"])
    val actions = first["do"] as List<*>
    assertEquals(mapOf("actionbar" to mapOf("text" to "<gray>Fury")), actions[0])
    assertEquals(mapOf("set-damage" to "{damage} * (1 + (20) / 100)"), actions[1])
    val second = triggers["attack-2"] as Map<*, *>
    assertEquals(
      listOf("{level} >= 2", mapOf("souls" to ">= 5"), mapOf("souls" to ">= 20"), mapOf("chance" to "20%")),
      second["if"]
    )
    assertEquals("(10 - {level} * 2)", second["cooldown"])
    val spent = second["do"] as List<*>
    assertEquals(mapOf("add-souls" to 2), spent[spent.size - 2])
    assertEquals(mapOf("remove-souls" to 5), spent.last())
  }

  @Test
  fun wornEffectsDeathAndGroups() {
    val output = migrate()
    val stoneskin = read(output.resolve("enchants/stoneskin.yml"))
    assertEquals("common", stoneskin["rarity"], "unknown groups fall back to the first rarity")
    assertEquals(listOf("armor"), stoneskin["slots"])
    assertEquals(4, (stoneskin["supported-items"] as List<*>).size)
    val worn = (stoneskin["triggers"] as Map<*, *>)["effect-static-1"] as Map<*, *>
    assertEquals("passive", on(worn))
    assertEquals(listOf(mapOf("permanent-effect" to mapOf("type" to "RESISTANCE", "level" to 1))), worn["do"])

    val phoenix = read(output.resolve("enchants/phoenix.yml"))
    assertEquals(true, phoenix["soulbound"])
    val revive = (phoenix["triggers"] as Map<*, *>)["death-1-revive"] as Map<*, *>
    assertEquals("damaged", on(revive))
    assertEquals(listOf("{level} >= 1", mapOf("chance" to "50%")), revive["if"])

    assertFalse(Files.exists(output.resolve("enchants/hidden.yml")))
    val proposal = read(output.resolve(AdvancedEnchantmentsProfile.RARITY_PROPOSAL))
    assertEquals(
      mapOf(
        "simple" to mapOf("name" to "Simple", "color" to "<gray>"),
        "mythic" to mapOf("name" to "Mythic", "color" to "<dark_purple>")
      ),
      proposal["rarities"]
    )
    val report = Files.readString(output.resolve("report-advancedenchantments.md"))
    assertTrue(report.contains("disabled in AdvancedEnchantments"), report)
  }
}
