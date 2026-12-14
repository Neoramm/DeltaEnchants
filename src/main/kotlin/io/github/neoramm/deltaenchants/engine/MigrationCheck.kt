package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.migrator.MigrationTarget
import io.github.neoramm.triggerengine.core.api.ContextKey
import io.github.neoramm.triggerengine.core.api.NumberKey
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticFormatter
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.paper.PaperTriggers
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

class MigrationCheck(private val paper: PaperTriggers, private val keys: EnchantKeys, private val data: Path) :
  MigrationTarget {

  @Synchronized
  override fun validate(file: Path): List<String> {
    val rarities = DefinitionReader(data, DiagnosticCollector()).rarities()
    val session = paper.engine().beginLoad(EnchantHolder.NAMESPACE)
    val diagnostics = session.diagnostics()
    val id = file.fileName.toString().removeSuffix(".yml").lowercase(Locale.ROOT)
    val definitions = DefinitionReader(data, diagnostics).read(listOf(file), rarities)
    definitions.nodes[id]?.let { root ->
      session.add(root.get("triggers"), root.get("placeholders"), Checked(id, keys))
    }
    val pending = pending(file)
    return diagnostics.all().filter { it.isError }
      .filterNot { error ->
        PENDING.find(error.message())?.groupValues?.get(1)?.removePrefix("${DefinitionReader.NAMESPACE}:") in pending
      }
      .map { DiagnosticFormatter.format(it) }
  }

  private fun pending(file: Path): Set<String> = try {
    Files.list(file.parent).use { files ->
      files.map { it.fileName.toString() }.filter { it.endsWith(".yml") }
        .map { it.removeSuffix(".yml").lowercase(Locale.ROOT) }
        .toList().toSet()
    }
  } catch (_: IOException) {
    emptySet()
  }

  companion object {

    private val PENDING = Regex("'([a-z0-9_:-]+)' is not a valid enchantment")
  }

  private class Checked(private val id: String, private val keys: EnchantKeys) : TriggerHolder {

    override fun id(): String = id

    override fun bind(ctx: TriggerContext): Boolean = false

    override fun provides(key: ContextKey<*>): Boolean = key === keys.enchant || key === keys.enchantedItem

    override fun provides(key: NumberKey): Boolean = key === keys.level
  }
}
