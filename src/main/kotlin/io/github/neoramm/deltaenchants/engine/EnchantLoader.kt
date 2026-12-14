package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.definition.*
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.enchant.EnchantDisplay
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.enchant.VanillaInfo
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.registry.CodeEnchant
import io.github.neoramm.triggerengine.core.compile.CompileResult
import io.github.neoramm.triggerengine.core.compile.Diagnostics
import io.github.neoramm.triggerengine.core.compile.LoadSession
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.ConfigNode
import io.github.neoramm.triggerengine.core.config.NodeKind
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.kotlin.triggers
import io.github.neoramm.triggerengine.paper.PaperTriggers
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import org.bukkit.Material
import org.bukkit.craftbukkit.CraftRegistry
import java.nio.file.Path
import java.util.*
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class EnchantLoader(
  private val paper: PaperTriggers,
  private val folder: Path,
  private val catalog: EnchantCatalog,
  private val keys: EnchantKeys,
  private val items: EnchantedItems,
  private val code: Map<String, CodeEnchant> = emptyMap(),
  private val references: (EnchantDefinition, ConfigNode, Diagnostics) -> Unit = ReferenceCheck::check,
  private val worlds: () -> Set<String> = { emptySet() },
) {

  class Staged(
    val session: LoadSession,
    val displays: Map<DeltaEnchant, EnchantDisplay>,
    val rules: Map<DeltaEnchant, EnchantRules> = emptyMap(),
    val types: Map<String, EnchantType> = mapOf(TypeReader.FALLBACK.id to TypeReader.FALLBACK),
    val books: BookStyle = BookStyle.VANILLA,
    val vanilla: Map<NmsEnchantment, VanillaInfo> = emptyMap(),
  )

  @Synchronized
  fun stage(session: LoadSession = paper.engine().beginLoad(EnchantHolder.NAMESPACE)): Staged {
    val diagnostics = session.diagnostics()
    val fresh = DefinitionReader(folder, diagnostics).read()
    val reader = RulesReader(paper, keys, folder, diagnostics)
    val displays = LinkedHashMap<DeltaEnchant, EnchantDisplay>()
    val rules = LinkedHashMap<DeltaEnchant, EnchantRules>()
    for (enchant in catalog.enchants) {
      val written = code[enchant.id]
      val root = written?.root ?: fresh.nodes[enchant.id]
      if (root == null) {
        diagnostics.warning(
          SourcePosition.of("${enchant.id}.yml", enchant.id, -1),
          "enchantment file '${enchant.id}' no longer exists; it stays registered but triggerless until restart"
        )
        continue
      }
      val definition = if (written == null) fresh.enchants[enchant.id] else null
      references(enchant.definition, root, diagnostics)
      if (definition != null && definition != enchant.definition) {
        diagnostics.warning(
          root.position(), "registry data for '${enchant.id}' changed (levels, weights, items, slots " +
            "or tags); they will apply after a server restart"
        )
      }
      displays[enchant] = display(enchant, root, diagnostics)
      val holder = EnchantHolder(enchant, keys, items, worlds)
      rules[enchant] = reader.read(enchant.definition, root, holder)
      val triggers = if (written?.triggers != null) fromCode(enchant, written, diagnostics) else root.get("triggers")
      if ((triggers == null || triggers.kind() == NodeKind.EMPTY) && !rules.getValue(enchant).soulbound.enabled) {
        diagnostics.warning(root.position(), "enchantment '${enchant.id}' has no triggers, so it will do nothing")
      }
      session.add(triggers, root.get("placeholders"), holder)
    }
    for (id in fresh.nodes.keys - catalog.ids) {
      diagnostics.warning(
        fresh.nodes.getValue(id).position(),
        "'$id' is a new enchantment; restart the server to register it"
      )
    }
    checkReferences(rules, diagnostics)
    return Staged(session, displays, rules, reader.types, reader.books, vanilla(reader, diagnostics))
  }

  private fun vanilla(reader: RulesReader, diagnostics: Diagnostics): Map<NmsEnchantment, VanillaInfo> {
    val nodes = VanillaReader(folder, diagnostics).nodes()
    if (nodes.isEmpty()) {
      return emptyMap()
    }
    val registry = CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT)
    val result = IdentityHashMap<NmsEnchantment, VanillaInfo>()
    for ((key, node) in nodes) {
      val value = Identifier.tryParse(key)?.let(registry::getValue)
      if (value == null) {
        diagnostics.warning(node.position(), "'$key' is not an enchantment and is ignored")
        continue
      }
      val fields = Fields(node, diagnostics)
      val typeId = fields.string("type", reader.types.keys.first()).trim().lowercase(Locale.ROOT)
      val type = reader.types[typeId] ?: run {
        fields.fail(
          node.get("type"),
          "type '$typeId' does not exist",
          Suggestions.hintOrList(typeId, reader.types.keys)
        )
        reader.types.values.first()
      }
      val descriptions = Descriptions.read(node.get("description"), diagnostics)
      result[value] =
        VanillaInfo(descriptions, type, fields.bool("removable", type.grindstone), fields.string("applies-to", ""))
    }
    return result
  }

  private fun checkReferences(rules: Map<DeltaEnchant, EnchantRules>, diagnostics: Diagnostics) {
    if (rules.values.all { it.requires.isEmpty() && it.replaces.isEmpty() }) {
      return
    }
    val registry = CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT)
    for ((enchant, rule) in rules) {
      val missing =
        (rule.requires.keys + rule.replaces).filter { Identifier.tryParse(it)?.let(registry::getValue) == null }
      if (missing.isNotEmpty()) {
        diagnostics.warning(
          SourcePosition.of("${enchant.id}.yml", "requires", -1),
          "'${enchant.id}' mentions enchantments that do not exist: ${missing.joinToString(", ")}"
        )
      }
    }
  }

  private fun fromCode(enchant: DeltaEnchant, written: CodeEnchant, diagnostics: Diagnostics): ConfigNode? = try {
    paper.engine().triggers("code:${enchant.id}") { written.triggers!!.invoke(this) }
  } catch (error: RuntimeException) {
    diagnostics.error(written.root.position(), "code triggers for '${enchant.id}' failed: ${error.message}")
    null
  }

  fun commit(staged: Staged): CompileResult {
    val result = staged.session.commit()
    if (result.published()) {
      apply(staged)
    }
    return paper.report(result)
  }

  fun apply(staged: Staged) {
    staged.displays.forEach { (enchant, display) -> enchant.display = display }
    staged.rules.forEach { (enchant, rules) -> enchant.rules = rules }
    catalog.configure(staged.types, staged.books, staged.vanilla)
  }

  fun reload(): CompileResult {
    val staged = stage()
    return commit(staged)
  }

  private fun display(enchant: DeltaEnchant, root: ConfigNode, diagnostics: Diagnostics): EnchantDisplay {
    val descriptions = Descriptions.read(root.get("description"), diagnostics)
    var icon = Material.ENCHANTED_BOOK
    root.get("display-item")?.takeIf { it.isScalar }?.let { node ->
      val material = Material.matchMaterial(node.text().orEmpty().trim())
      if (material == null || !material.isItem) {
        diagnostics.error(node.position(), "'${node.text()}' is not a valid item material")
      } else {
        icon = material
      }
    }
    val activation =
      Fields(root, diagnostics).choice("activation", EQUIPMENT, ACTIVATIONS) { it.takeIf(ACTIVATIONS::contains) }
    return EnchantDisplay.of(
      enchant.definition,
      descriptions.general,
      icon,
      activation == EVENT_ITEM,
      descriptions.levels
    )
  }

  companion object {

    private const val EQUIPMENT = "equipment"
    private const val EVENT_ITEM = "event-item"
    private val ACTIVATIONS = listOf(EQUIPMENT, EVENT_ITEM)
  }
}
