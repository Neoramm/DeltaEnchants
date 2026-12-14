package io.github.neoramm.deltaenchants.registry

import io.github.neoramm.deltaenchants.definition.Definitions
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticFormatter
import io.papermc.paper.plugin.bootstrap.BootstrapContext

class Merged(val definitions: Definitions, val code: Map<String, CodeEnchant>)

object BootstrapState {

  @Volatile
  var files: Definitions? = null

  @Volatile
  var context: BootstrapContext? = null

  private var merged: Merged? = null

  @Synchronized
  fun merged(): Merged {
    merged?.let { return it }
    val base = files ?: Definitions(emptyMap(), emptyMap())
    val diagnostics = DiagnosticCollector()
    val (definitions, code) = CodeRegistry.close(base, diagnostics)
    val logger = context?.logger
    for (diagnostic in diagnostics.all()) {
      val line = DiagnosticFormatter.format(diagnostic)
      if (diagnostic.isError) logger?.error(line) else logger?.warn(line)
    }
    logger?.info("Registered ${definitions.enchants.size} enchantments in the vanilla registry (${code.size} from code)")
    return Merged(definitions, code).also { merged = it }
  }
}
