package io.github.neoramm.deltaenchants.definition

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

object DefaultFiles {

  val ENCHANTS = listOf(
    "seismic-slam",
    "vampirism",
    "storm",
    "wisdom",
    "frost",
    "swiftness",
    "cushioning",
    "fragility",
    "soulbound",
    "lumberjack",
    "telepathy",
    "smelting",
    "nocturnal",
    "springs",
    "vitality",
    "lacerate",
    "thunderlord",
    "executioner",
    "retribution",
    "glacial",
    "grappling",
    "replenish",
    "excavator",
    "burden",
    "sonic-burst",
  )

  val MENUS = listOf("enchants", "enchant-info", "enchanter", "kits")

  val LANGUAGES = listOf("en-us", "es-es")

  val SETS = listOf("phantom", "reaper-scythe")

  val KITS = listOf("starter")

  fun install(folder: Path, warn: (String) -> Unit) {
    copy(folder, "config.yml", warn)
    copy(folder, DefinitionReader.RARITIES, warn)
    copy(folder, TypeReader.FILE, warn)
    copy(folder, VanillaReader.FILE, warn)
    copy(folder, "items.yml", warn)
    MENUS.forEach { copy(folder, "menus/$it.yml", warn) }
    LANGUAGES.forEach { copy(folder, "lang/$it.yml", warn) }
    if (Files.notExists(folder.resolve("sets"))) {
      SETS.forEach { copy(folder, "sets/$it.yml", warn) }
    }
    if (Files.notExists(folder.resolve("kits"))) {
      KITS.forEach { copy(folder, "kits/$it.yml", warn) }
    }
    if (Files.notExists(folder.resolve(DefinitionReader.ENCHANTS))) {
      ENCHANTS.forEach { copy(folder, "${DefinitionReader.ENCHANTS}/$it.yml", warn) }
    }
  }

  private fun copy(folder: Path, resource: String, warn: (String) -> Unit) {
    val target = folder.resolve(resource)
    if (Files.exists(target)) {
      return
    }
    try {
      DefaultFiles::class.java.getResourceAsStream("/$resource").use { input ->
        if (input == null) {
          warn("Missing default resource $resource inside the plugin")
          return
        }
        Files.createDirectories(target.parent)
        Files.copy(input, target)
      }
    } catch (error: IOException) {
      warn("Could not create $resource: ${error.message}")
    }
  }
}
