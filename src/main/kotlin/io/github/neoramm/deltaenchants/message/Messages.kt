package io.github.neoramm.deltaenchants.message

import net.kyori.adventure.text.Component
import org.bukkit.command.CommandSender
import java.util.concurrent.ConcurrentHashMap

class Messages(private val prefix: String, private val raw: Map<String, String>, private val texts: RichTexts? = null) {

  private val compiled = ConcurrentHashMap<String, Component>()

  fun get(key: String, vararg values: Pair<String, Component>): Component = get(null, key, *values)

  fun get(viewer: CommandSender?, key: String, vararg values: Pair<String, Component>): Component {
    val template = raw[key] ?: key
    if (texts != null) {
      return texts.render(template, viewer, *values)
    }
    return StaticTexts.replace(compiled.computeIfAbsent(key) { StaticTexts.render(template) }, *values)
  }

  fun send(sender: CommandSender, key: String, vararg values: Pair<String, Component>) {
    val head = texts?.render(prefix, sender) ?: compiled.computeIfAbsent("prefix") { StaticTexts.render(prefix) }
    sender.sendMessage(head.append(get(sender, key, *values)))
  }
}
