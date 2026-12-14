package io.github.neoramm.deltaenchants.message

import io.github.neoramm.deltaenchants.engine.EnchantKeys
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticFormatter
import io.github.neoramm.triggerengine.core.compile.impl.TriggerScope
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.core.text.CompiledText
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.text.StaticText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

class RichTexts(private val paper: PaperTriggers, private val keys: EnchantKeys, private val logger: Logger) {

  private class Entry(val text: CompiledText<Component>, val names: Set<String>)

  private val cache = ConcurrentHashMap<String, Entry>()

  fun render(raw: String, viewer: CommandSender?, vararg values: Pair<String, Component>): Component {
    val entry = cache.computeIfAbsent(raw, ::compile)
    val engine = paper.engine()
    val ctx = engine.borrow(0)
    val rendered = try {
      ctx.prepare(keys.passive)
      if (viewer is Player) {
        ctx.set(keys.paper.player(), viewer)
      }
      entry.text.render(ctx)
    } finally {
      engine.giveBack(ctx)
    }
    var result = rendered
    for ((name, value) in values) {
      if (name in entry.names) {
        result =
          result.replaceText(TextReplacementConfig.builder().matchLiteral(marker(name)).replacement(value).build())
      }
    }
    return result
  }

  fun lore(raw: String, viewer: CommandSender?, vararg values: Pair<String, Component>): Component =
    render(raw, viewer, *values).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)

  private fun compile(raw: String): Entry {
    val names = OWN.filterTo(HashSet()) { "%$it%" in raw }
    val marked = names.fold(raw) { current, name -> current.replace("%$name%", marker(name)) }
    val position = SourcePosition.of("config.yml", "messages", -1)
    val diagnostics = DiagnosticCollector()
    val registry = paper.engine().keys()
    val scope = TriggerScope("messages", keys.passive, TriggerHolder.GLOBAL, registry, registry.layout(0).varBase())
    val prepared = paper.engine().expressions().prepareTemplate(marked, position, scope, diagnostics)
    val text = prepared?.let { paper.text().compile(it, position, diagnostics) }
    diagnostics.all().forEach { logger.warning("Text '$raw': ${DiagnosticFormatter.format(it)}") }
    return Entry(if (text == null || diagnostics.hasErrors()) StaticText(StaticTexts.render(marked)) else text, names)
  }

  companion object {

    val OWN = listOf(
      "name",
      "id",
      "rarity",
      "max_level",
      "weight",
      "anvil_cost",
      "slots",
      "items",
      "incompatible",
      "obtain",
      "treasure",
      "curse",
      "count",
      "tracked",
      "level",
      "triggers",
      "warnings",
      "errors",
      "page",
      "pages",
      "item",
      "money",
      "levels",
      "items",
      "limit",
      "line",
      "type",
      "price",
      "value",
      "amount",
      "kit",
      "time",
      "set",
      "souls",
      "rarity_name",
    )

    private fun marker(name: String): String = "⁅$name⁆"
  }
}
