package io.github.neoramm.deltaenchants.api

import io.github.neoramm.deltaenchants.definition.Channel
import io.github.neoramm.deltaenchants.definition.SlotGroup
import io.github.neoramm.deltaenchants.definition.SoulboundCost
import io.github.neoramm.deltaenchants.definition.StackMode
import io.github.neoramm.triggerengine.kotlin.TriggersScope
import org.bukkit.Material

/**
 * Fluent builder used with [DeltaEnchantsApi.enchantment] to define a custom enchantment's
 * metadata, obtaining rules, item constraints, application price, and trigger behavior.
 *
 * @property id unique enchantment identifier assigned at registration
 */
class EnchantBuilder internal constructor(val id: String) {

  private val entries = LinkedHashMap<String, Any?>()
  internal var triggers: (TriggersScope.() -> Unit)? = null
    private set

  internal fun entries(): Map<String, Any?> = entries

  /** Sets the display name template, supporting MiniMessage or legacy formatting. */
  fun name(value: String) = apply { entries["name"] = value }

  /** Sets the description lines shown in enchantment tooltips and info menus. */
  fun description(vararg lines: String) = apply { entries["description"] = lines.toList() }

  /** Sets the rarity identifier configured in `rarities.yml`. */
  fun rarity(id: String) = apply { entries["rarity"] = id }

  /**
   * Sets the maximum level (`1..255`) allowed for this enchantment.
   */
  fun maxLevel(value: Int) = apply { entries["max-level"] = value }

  /**
   * Sets the relative selection weight (`1..1024`) used in enchanting tables and random pools.
   */
  fun weight(value: Int) = apply { entries["weight"] = value }

  /** Sets the base anvil repair cost (`0..255`). */
  fun anvilCost(value: Int) = apply { entries["anvil-cost"] = value }

  /** Sets the minimum enchanting table cost curve (`base + perLevel * (level - 1)`). */
  fun minCost(base: Int, perLevel: Int) = apply { entries["min-cost"] = mapOf("base" to base, "per-level" to perLevel) }

  /** Sets the maximum enchanting table cost curve (`base + perLevel * (level - 1)`). */
  fun maxCost(base: Int, perLevel: Int) = apply { entries["max-cost"] = mapOf("base" to base, "per-level" to perLevel) }

  /**
   * Sets the item identifiers (e.g. `minecraft:diamond_sword`) or `#tag` references that can
   * receive this enchantment. Required for every enchantment definition.
   */
  fun supportedItems(vararg references: String) = apply { entries["supported-items"] = references.toList() }

  /**
   * Sets the item identifiers or `#tag` references eligible to roll this enchantment directly in an
   * enchanting table. Defaults to [supportedItems] when omitted.
   */
  fun primaryItems(vararg references: String) = apply { entries["primary-items"] = references.toList() }

  /** Sets the equipment slot groups in which this enchantment is active (defaults to [SlotGroup.MAINHAND]). */
  fun slots(vararg groups: SlotGroup) = apply { entries["slots"] = groups.map { it.key } }

  /**
   * Sets enchantment identifiers or `#tag` references mutually exclusive with this enchantment.
   * Unprefixed identifiers default to the `deltaenchants:` namespace.
   */
  fun incompatible(vararg references: String) = apply { entries["incompatible"] = references.toList() }

  /**
   * Enables [channels] and disables all other obtain channels, overwriting any previous `obtain`
   * configuration on this builder.
   *
   * [Channel.FISHING] inherits from [Channel.LOOT] unless passed explicitly.
   */
  fun obtain(vararg channels: Channel) = apply {
    val obtain = LinkedHashMap<String, Any?>()
    for (channel in Channel.entries) {
      if (channel == Channel.FISHING && channel !in channels) continue
      obtain[channel.key] = channel in channels
    }
    entries["obtain"] = obtain
  }

  /**
   * Sets the drop or roll probability for [channel], preserving other channels already configured
   * on this builder.
   *
   * @param channel obtain channel to configure
   * @param chance percentage from `0` to `100` inclusive
   * @throws IllegalArgumentException if [chance] is outside `0..100`
   */
  fun obtain(channel: Channel, chance: Int) = apply {
    require(chance in 0..100) { "chance must be between 0 and 100" }
    val obtain = LinkedHashMap<String, Any?>()
    (entries["obtain"] as? Map<*, *>)?.forEach { (key, value) ->
      if (key is String) obtain[key] = value
    }
    obtain[channel.key] = "$chance%"
    entries["obtain"] = obtain
  }

  /** Marks whether this enchantment counts as a treasure enchantment. */
  fun treasure(value: Boolean = true) = apply { entries["treasure"] = value }

  /** Marks whether this enchantment is treated as a curse. */
  fun curse(value: Boolean = true) = apply { entries["curse"] = value }

  /** Sets how levels across multiple equipped items combine. */
  fun stack(mode: StackMode) = apply { entries["stack"] = mode.key }

  /** Sets the material icon displayed in menus. */
  fun icon(material: Material) = apply { entries["display-item"] = material.name }

  /** Sets how triggers evaluate equipped versus event-bound items. */
  fun activation(mode: Activation) = apply { entries["activation"] = mode.key }

  /** Assigns the enchantment type identifier from `types.yml`. */
  fun type(id: String) = apply { entries["type"] = id }

  /** Sets prerequisite enchantments and minimum levels required before applying this enchantment. */
  fun requires(vararg enchantments: Pair<String, Int>) = apply { entries["requires"] = enchantments.toMap() }

  /** Sets existing enchantments that are automatically removed when this enchantment is applied. */
  fun replaces(vararg enchantments: String) = apply { entries["replaces"] = enchantments.toList() }

  /** Enables or disables applying this enchantment by dragging a book onto an item. */
  fun dragAndDrop(value: Boolean) = apply { entries["drag-and-drop"] = value }

  /** Enables or disables removing this enchantment via grindstone or tinkerer rules. */
  fun removable(value: Boolean) = apply { entries["removable"] = value }

  /** Sets world names where this enchantment's triggers will not activate. */
  fun disabledWorlds(vararg worlds: String) = apply { entries["disabled-worlds"] = worlds.toList() }

  /** Sets the minimum enchanting table level required to roll this enchantment. */
  fun minimumTableLevel(value: Int) = apply { entries["minimum-table-level"] = value }

  /** Sets the human-readable target summary shown in menus and tooltips. */
  fun appliesTo(text: String) = apply { entries["applies-to"] = text }

  /** Sets the drag-and-drop book application cost. */
  fun price(money: Double = 0.0, levels: Int = 0, items: List<String> = emptyList(), perLevel: Boolean = false) =
    apply {
      entries["price"] = mapOf("money" to money, "levels" to levels, "items" to items, "per-level" to perLevel)
    }

  /**
   * Enables soulbound item retention on death.
   *
   * @param chance activation probability from `0.0` to `100.0`
   * @param cost penalty applied to this enchantment when the item is kept
   */
  fun soulbound(chance: Double = 100.0, cost: SoulboundCost = SoulboundCost.NONE) = apply {
    entries["soulbound"] = mapOf("chance" to chance, "cost" to cost.key)
  }

  /**
   * Overrides book appearance, stacking limits, or success/destroy rate expressions (e.g.
   * `"60-100"` or `"80%"`) for this enchantment; `null` arguments fall back to rarity or global
   * defaults.
   */
  fun book(
    item: Map<String, Any?>? = null, stackable: Boolean? = null, maxStack: Int? = null, success: String? = null,
    destroy: String? = null
  ) = apply {
    val book = LinkedHashMap<String, Any?>()
    item?.let { book["item"] = it }
    stackable?.let { book["stackable"] = it }
    maxStack?.let { book["max-stack"] = it }
    success?.let { book["success"] = it }
    destroy?.let { book["destroy"] = it }
    entries["book"] = book
  }

  /** Defines the trigger DSL block executed for this enchantment. */
  fun triggers(block: TriggersScope.() -> Unit) = apply { triggers = block }
}
