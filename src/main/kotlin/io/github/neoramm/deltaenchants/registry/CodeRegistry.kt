package io.github.neoramm.deltaenchants.registry

import io.github.neoramm.deltaenchants.api.EnchantBuilder
import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.deltaenchants.definition.Definitions
import io.github.neoramm.deltaenchants.definition.EnchantDefinition
import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.core.config.impl.MemoryConfigNode
import io.github.neoramm.triggerengine.kotlin.TriggersScope
import io.github.neoramm.triggerengine.paper.PaperTriggers
import java.nio.file.Path

class CodeEnchant(val definition: EnchantDefinition, val root: ConfigNode, val triggers: (TriggersScope.() -> Unit)?)

object CodeRegistry {

  private val builders = LinkedHashMap<String, EnchantBuilder>()
  private val extensions = ArrayList<(PaperTriggers, EnchantKeys) -> Unit>()
  private var frozen = false

  @Synchronized
  fun add(id: String, build: EnchantBuilder.() -> Unit) {
    check(!frozen) { "The enchantment registry is already frozen; register '$id' in your plugin's bootstrap" }
    require(DefinitionReader.ID.matches(id)) { "'$id' is not a valid identifier; use lowercase letters, numbers, '-' or '_'" }
    require(id !in builders) { "Enchantment '$id' is already registered from code" }
    builders[id] = EnchantBuilder(id).apply(build)
  }

  @Synchronized
  fun extend(block: (PaperTriggers, EnchantKeys) -> Unit) {
    extensions += block
  }

  @Synchronized
  internal fun extensions(): List<(PaperTriggers, EnchantKeys) -> Unit> = extensions.toList()

  @Synchronized
  internal fun close(files: Definitions, diagnostics: Diagnostics): Pair<Definitions, Map<String, CodeEnchant>> {
    frozen = true
    val reader = DefinitionReader(Path.of(""), diagnostics)
    val enchants = LinkedHashMap(files.enchants)
    val code = LinkedHashMap<String, CodeEnchant>()
    for ((id, builder) in builders) {
      if (id in files.enchants || id in files.nodes) {
        diagnostics.error(
          SourcePosition.of("code:$id", id, -1),
          "enchantment '$id' already exists as a file in the enchants folder"
        )
        continue
      }
      val root = MemoryConfigNode.from("code:$id", id, builder.entries())
      val definition = reader.enchant(id, root, files.rarities) ?: continue
      enchants[id] = definition
      code[id] = CodeEnchant(definition, root, builder.triggers)
    }
    return Definitions(files.rarities, enchants, files.nodes) to code
  }
}
