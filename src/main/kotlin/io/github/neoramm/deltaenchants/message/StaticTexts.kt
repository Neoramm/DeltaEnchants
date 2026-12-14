package io.github.neoramm.deltaenchants.message

import io.github.neoramm.triggerengine.core.api.value.TextNode
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.core.text.PreparedTemplate
import io.github.neoramm.triggerengine.paper.text.MiniTextAdapter
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.format.TextDecoration

object StaticTexts {

  private val adapter: MiniTextAdapter = MiniTextAdapter.builder(null).build()

  fun render(
    raw: String,
    position: SourcePosition = SourcePosition.UNKNOWN,
    diagnostics: Diagnostics = DiagnosticCollector()
  ): Component {
    val text = adapter.compile(PreparedTemplate(raw, emptyArray(), emptyArray<TextNode>()), position, diagnostics)
    return text?.render(null) ?: Component.text(raw)
  }

  fun lore(raw: String): Component = render(raw).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)

  fun replace(component: Component, vararg values: Pair<String, Component>): Component =
    values.fold(component) { current, (name, value) ->
      current.replaceText(TextReplacementConfig.builder().matchLiteral("%$name%").replacement(value).build())
    }
}
