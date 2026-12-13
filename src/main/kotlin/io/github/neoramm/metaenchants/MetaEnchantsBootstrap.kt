package io.github.neoramm.metaenchants

import io.github.neoramm.metaenchants.definition.DefaultFiles
import io.github.neoramm.metaenchants.definition.DefinitionReader
import io.github.neoramm.metaenchants.definition.VanillaReader
import io.github.neoramm.metaenchants.registry.BootstrapState
import io.github.neoramm.metaenchants.registry.EnchantRegistrar
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticFormatter
import io.papermc.paper.plugin.bootstrap.BootstrapContext
import io.papermc.paper.plugin.bootstrap.PluginBootstrap

class MetaEnchantsBootstrap : PluginBootstrap {

  override fun bootstrap(context: BootstrapContext) {
    val logger = context.logger
    val folder = context.dataDirectory
    DefaultFiles.install(folder) { logger.warn(it) }
    val diagnostics = DiagnosticCollector()
    val definitions = DefinitionReader(folder, diagnostics).read()
    val vanilla = VanillaReader(folder, diagnostics).overrides()
    for (diagnostic in diagnostics.all()) {
      if (diagnostic.isError) logger.error(DiagnosticFormatter.format(diagnostic)) else logger.warn(
        DiagnosticFormatter.format(
          diagnostic
        )
      )
    }
    BootstrapState.files = definitions
    BootstrapState.context = context
    EnchantRegistrar({ BootstrapState.merged().definitions }, { vanilla }).register(context)
  }
}
