package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.api.EnchantActivateEvent
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.triggerengine.core.api.ContextKey
import io.github.neoramm.triggerengine.core.api.NumberKey
import io.github.neoramm.triggerengine.core.api.TriggerHolder
import io.github.neoramm.triggerengine.core.placeholder.PlaceholderTable
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.paper.lasting.PassiveOwner

class EnchantHolder(
  val enchant: DeltaEnchant,
  private val keys: EnchantKeys,
  private val items: EnchantedItems,
  private val worlds: () -> Set<String> = { emptySet() },
) : TriggerHolder, PassiveOwner {

  override fun id(): String = enchant.id

  override fun passiveOwner(): String = NAMESPACE

  override fun bind(ctx: TriggerContext): Boolean {
    val weapon = ctx.get(keys.weapon)
    val eventItem = if (enchant.display.eventItem) ctx.get(keys.paper.item()) else null
    val level: Int
    if (weapon != null || eventItem != null) {
      val source = weapon ?: items.active(eventItem)
      level = source?.level(enchant) ?: 0
      ctx.set(keys.enchantedItem, source)
    } else {
      val player = ctx.get(keys.paper.player()) ?: return false
      val scan = ctx.scratch(keys.scan)
      if (ctx.getNumber(keys.scanned) == 0.0) {
        scan.fill(player, items)
        ctx.setNumber(keys.scanned, 1.0)
      }
      level = scan.level(enchant)
      ctx.set(keys.enchantedItem, scan.source)
    }
    if (level <= 0 || disabled(ctx) || locked(ctx)) {
      return false
    }
    ctx.set(keys.enchant, enchant)
    ctx.setNumber(keys.level, level.toDouble())
    return !EnchantActivateEvent.listened() || activate(ctx, level)
  }

  private fun disabled(ctx: TriggerContext): Boolean {
    val own = enchant.rules.disabledWorlds
    val global = worlds()
    if (own.isEmpty() && global.isEmpty()) {
      return false
    }
    val world = ctx.get(keys.paper.player())?.world?.name ?: ctx.get(keys.paper.world())?.name ?: return false
    return world in own || world in global
  }

  private fun locked(ctx: TriggerContext): Boolean {
    val player = ctx.get(keys.paper.player()) ?: return false
    return keys.locks.locked(player.uniqueId, enchant.id)
  }

  private fun activate(ctx: TriggerContext, level: Int): Boolean {
    val player = ctx.get(keys.paper.player()) ?: return true
    return EnchantActivateEvent(player, enchant.bukkit, level, ctx.type().name()).callEvent()
  }

  override fun placeholderInstance(ctx: TriggerContext, create: Boolean): Any? {
    val item = ctx.get(keys.enchantedItem) ?: return null
    return items.instance(item, enchant, create)
  }

  override fun provides(key: ContextKey<*>): Boolean = key === keys.enchant || key === keys.enchantedItem

  override fun provides(key: NumberKey): Boolean = key === keys.level

  companion object {

    const val NAMESPACE = "deltaenchants"

    fun placeholderKey(enchantId: String): String = PlaceholderTable.key(NAMESPACE, enchantId)
  }
}
