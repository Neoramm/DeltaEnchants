package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.TriggerScope
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.gui.MenuParseContext
import io.github.neoramm.triggerengine.paper.item.ItemSpec
import io.github.neoramm.triggerengine.paper.parser.PaperParsers
import org.bukkit.entity.Player

class ItemSpecs(private val paper: PaperTriggers, private val keys: EnchantKeys) {

  fun parse(
    node: ConfigNode,
    name: String,
    diagnostics: Diagnostics,
    holder: TriggerHolder = BookHolder(name, keys)
  ): ItemSpec? {
    val registry = paper.engine().keys()
    val scope = TriggerScope(name, keys.passive, holder, registry, registry.layout(0).varBase())
    val ctx = MenuParseContext(diagnostics, scope, paper.engine().expressions(), paper.engine().parsers())
    return paper.engine().parsers().require(PaperParsers.ITEM).parse(node, ctx)
  }

  fun context(viewer: Player?): TriggerContext {
    val ctx = TriggerContext(paper.engine().keys().layout(0), 0).prepare(keys.passive)
    viewer?.let { ctx.set(keys.paper.player(), it) }
    return ctx
  }
}
