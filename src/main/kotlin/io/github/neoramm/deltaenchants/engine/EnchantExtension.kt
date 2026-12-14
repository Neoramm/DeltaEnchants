package io.github.neoramm.deltaenchants.engine

import io.github.neoramm.deltaenchants.definition.SlotGroup
import io.github.neoramm.deltaenchants.enchant.DeltaEnchant
import io.github.neoramm.deltaenchants.extras.Marks
import io.github.neoramm.deltaenchants.extras.Stat
import io.github.neoramm.deltaenchants.item.EnchantedItem
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.item.EquipmentScan
import io.github.neoramm.triggerengine.core.api.*
import io.github.neoramm.triggerengine.core.api.value.ConstantNumber
import io.github.neoramm.triggerengine.core.api.value.NumberNode
import io.github.neoramm.triggerengine.core.api.value.ObjectNode
import io.github.neoramm.triggerengine.core.compile.impl.Suggestions
import io.github.neoramm.triggerengine.core.config.Comparison
import io.github.neoramm.triggerengine.core.config.Parsers
import io.github.neoramm.triggerengine.core.config.impl.CoreParsers
import io.github.neoramm.triggerengine.core.runtime.TriggerContext
import io.github.neoramm.triggerengine.kotlin.*
import io.github.neoramm.triggerengine.kotlin.paper.binder
import io.github.neoramm.triggerengine.kotlin.paper.on
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.context.PaperKeys
import io.github.neoramm.triggerengine.paper.parser.PaperParsers
import net.minecraft.world.entity.EquipmentSlot
import org.bukkit.craftbukkit.enchantments.CraftEnchantment
import org.bukkit.craftbukkit.entity.CraftEntity
import org.bukkit.craftbukkit.entity.CraftLivingEntity
import org.bukkit.entity.*
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityShootBowEvent
import java.util.*

object EnchantExtension {

  private val SINGLE_SLOTS = listOf("mainhand", "offhand", "feet", "legs", "chest", "head", "body")

  fun install(paper: PaperTriggers, items: () -> EnchantedItems): EnchantKeys {
    val engine = paper.engine()
    val pk = paper.keys()
    lateinit var enchant: ContextKey<DeltaEnchant>
    lateinit var enchantedItem: ContextKey<EnchantedItem>
    lateinit var weapon: ContextKey<EnchantedItem>
    lateinit var level: NumberKey
    lateinit var scanned: NumberKey
    lateinit var scan: ScratchKey<EquipmentScan>
    engine.keys {
      enchant = ref("enchant")
      enchantedItem = ref("enchanted_item")
      weapon = ref("weapon")
      level = number("level")
      scanned = number("enchant_scan")
      scan = scratch("equipment_scan") { EquipmentScan() }
    }
    val subject = SubjectResolver { ctx -> ctx.get(pk.player())?.uniqueId }
    val defend = engine.triggerType("defend") {
      provides(pk.player(), pk.target(), pk.entityType(), pk.world())
      provides(pk.cause())
      provides(pk.damage())
      subject(subject)
    }
    val damaged = engine.triggerType("damaged") {
      provides(pk.player(), pk.world(), pk.cause())
      provides(pk.damage())
      subject(subject)
    }
    val bowHit = engine.triggerType("bow-hit") {
      provides(pk.player(), pk.target(), pk.entityType(), pk.world(), pk.cause(), weapon)
      provides(pk.damage())
      subject(subject)
    }
    val shoot = engine.triggerType("shoot") {
      provides(pk.player(), pk.target(), pk.world(), pk.item(), pk.itemType(), weapon)
      provides(pk.amount())
      subject(subject)
    }
    val passive = paper.types().require("passive")
    val keys =
      EnchantKeys(pk, enchant, enchantedItem, weapon, level, scanned, scan, defend, damaged, bowHit, shoot, passive)
    bind(paper, keys, items)
    properties(paper, keys)
    elements(paper, keys, items)
    return keys
  }

  private fun bind(paper: PaperTriggers, keys: EnchantKeys, items: () -> EnchantedItems) {
    val pk = keys.paper
    paper.on<EntityDamageByEntityEvent>(keys.defend, binder = binder({ event, ctx ->
      val victim = event.entity as? Player ?: return@binder false
      val attacker = attacker(event.damager)
      ctx.set(pk.player(), victim).set(pk.world(), victim.world).set(pk.cause(), event.cause.name)
      if (attacker != null) {
        ctx.set(pk.target(), attacker).set(pk.entityType(), attacker.type)
      }
      ctx.setNumber(pk.damage(), event.damage)
      true
    }, { event, ctx -> applyDamage(event, ctx, pk) }))
    paper.on<EntityDamageEvent>(keys.damaged, binder = binder({ event, ctx ->
      val victim = event.entity as? Player ?: return@binder false
      ctx.set(pk.player(), victim).set(pk.world(), victim.world).set(pk.cause(), event.cause.name)
      ctx.setNumber(pk.damage(), event.damage)
      true
    }, { event, ctx -> applyDamage(event, ctx, pk) }))
    paper.on<EntityDamageByEntityEvent>(keys.bowHit, binder = binder({ event, ctx ->
      val projectile = event.damager as? Projectile ?: return@binder false
      val shooter = projectile.shooter as? Player ?: return@binder false
      val target = event.entity
      ctx.set(pk.player(), shooter).set(pk.world(), shooter.world).set(pk.cause(), event.cause.name)
        .set(pk.target(), target).set(pk.entityType(), target.type)
      weaponOf(projectile, items())?.let { ctx.set(keys.weapon, it) }
      ctx.setNumber(pk.damage(), event.damage)
      true
    }, { event, ctx -> applyDamage(event, ctx, pk) }))
    paper.on<EntityShootBowEvent>(keys.shoot, binder = binder({ event, ctx ->
      val shooter = event.entity as? Player ?: return@binder false
      ctx.set(pk.player(), shooter).set(pk.world(), shooter.world).set(pk.target(), event.projectile)
      event.bow?.let { bow ->
        ctx.set(pk.item(), bow).set(pk.itemType(), bow.type)
        items().active(bow)?.let { ctx.set(keys.weapon, it) }
      }
      ctx.setNumber(pk.amount(), event.force.toDouble())
      true
    }, { event, ctx ->
      if (ctx.isCancelled) {
        event.isCancelled = true
      }
    }))
  }

  private fun properties(paper: PaperTriggers, keys: EnchantKeys) {
    val engine = paper.engine()
    val level = keys.level
    engine.properties<DeltaEnchant> {
      text("id") { it.id }
      text("name") { it.display.plainName }
      text("rarity") { it.definition.rarity.id }
      number("max_level") { it.maxLevel.toDouble() }
      number("weight") { it.definition.weight.toDouble() }
      number("level") { _, ctx -> ctx?.getNumber(level) ?: 0.0 }
      bool("curse") { it.definition.curse }
      bool("treasure") { it.definition.treasure }
      defaultText { it.display.plainName }
    }
    engine.properties<EnchantedItem> {
      number("enchants") { it.count.toDouble() }
      bool("present") { it.item != null }
    }
  }

  private fun elements(paper: PaperTriggers, keys: EnchantKeys, items: () -> EnchantedItems) {
    val engine = paper.engine()
    val player = keys.paper.player()
    val level = keys.level
    engine.condition("enchant-level") {
      requires(level)
      cost(Cost.TRIVIAL)
      val value = param("level", Parsers.COMPARISON)
      factory {
        val comparison: Comparison = this[value]
        Condition { ctx -> comparison.test(ctx.getNumber(level), ctx) }
      }
    }
    engine.condition("has-enchant") {
      requires(player)
      cost(Cost.CHEAP)
      val enchantment = param("enchant", PaperParsers.ENCHANTMENT)
      val required = optional("level", Parsers.COMPARISON)
      val slot = optional("slot", Parsers.STRING, "any")
      factory {
        val holder = CraftEnchantment.bukkitToMinecraftHolder(this[enchantment])
        val slots = group(slot) ?: return@factory null
        val comparison = this[required]
        Condition { ctx ->
          val handle = (ctx.get(player) as CraftLivingEntity).handle
          var found = 0
          for (i in slots.indices) {
            val current = handle.getItemBySlot(EquipmentScan.SLOTS[slots[i]]).enchantments.getLevel(holder)
            if (current > found) {
              found = current
            }
          }
          comparison?.test(found.toDouble(), ctx) ?: (found > 0)
        }
      }
    }
    engine.condition("in-slot") {
      requires(player, keys.enchantedItem)
      cost(Cost.CHEAP)
      val slot = param("slot", Parsers.STRING)
      factory {
        val slots = group(slot) ?: return@factory null
        Condition { ctx ->
          val stack = ctx.get(keys.enchantedItem)?.item ?: return@Condition false
          val handle = (ctx.get(player) as CraftLivingEntity).handle
          slots.any { handle.getItemBySlot(EquipmentScan.SLOTS[it]) === stack }
        }
      }
    }
    engine.action("add-enchant") {
      requires(player)
      val enchantment = param("enchant", PaperParsers.ENCHANTMENT)
      val amount = optional("level", Parsers.NUMBER, ConstantNumber.ONE)
      val slot = optional("slot", Parsers.STRING, "mainhand")
      factory {
        val holder = CraftEnchantment.bukkitToMinecraftHolder(this[enchantment])
        val target = single(slot) ?: return@factory null
        val node: NumberNode = this[amount]
        Action { ctx ->
          val stack = (ctx.get(player) as CraftLivingEntity).handle.getItemBySlot(target)
          items().set(stack, holder, node.eval(ctx).toInt().coerceIn(0, 255))
        }
      }
    }
    engine.action("remove-enchant") {
      requires(player)
      val enchantment = param("enchant", PaperParsers.ENCHANTMENT)
      val slot = optional("slot", Parsers.STRING, "mainhand")
      factory {
        val holder = CraftEnchantment.bukkitToMinecraftHolder(this[enchantment])
        val target = single(slot) ?: return@factory null
        Action { ctx ->
          val stack = (ctx.get(player) as CraftLivingEntity).handle.getItemBySlot(target)
          items().set(stack, holder, 0)
        }
      }
    }
    engine.action("stop-other-enchants") {
      requires(keys.enchant)
      factory {
        Action { ctx ->
          val own = ctx.get(keys.enchant)
          ctx.restrictHolders { holder, _ -> holder !is EnchantHolder || holder.enchant === own }
        }
      }
    }
    engine.condition("souls") {
      requires(keys.enchantedItem)
      cost(Cost.CHEAP)
      val value = param("amount", Parsers.COMPARISON)
      factory {
        val comparison: Comparison = this[value]
        Condition { ctx ->
          val stack = ctx.get(keys.enchantedItem)?.item ?: return@Condition false
          val souls = Marks.count(stack, Stat.SOULS) ?: return@Condition false
          comparison.test(souls.toDouble(), ctx)
        }
      }
    }
    for ((name, sign) in listOf("add-souls" to 1, "remove-souls" to -1)) {
      engine.action(name) {
        requires(keys.enchantedItem)
        val amount = param("amount", Parsers.NUMBER)
        factory {
          val node: NumberNode = this[amount]
          Action { ctx ->
            val stack = ctx.get(keys.enchantedItem)?.item ?: return@Action
            Marks.add(stack, Stat.SOULS, sign * node.eval(ctx).toLong())
          }
        }
      }
    }
    engine.action("disable-enchant") {
      val enchantment = param("enchant", Parsers.STRING)
      val duration = param("duration", Parsers.TICKS)
      val entity = optional("entity", CoreParsers.`object`(Entity::class.java))
      factory {
        val raw = this[enchantment].trim().lowercase(Locale.ROOT).removePrefix("deltaenchants:")
        val time: NumberNode = this[duration]
        val target: ObjectNode<*>? = this[entity]
        Action { ctx ->
          val who = (target?.eval(ctx) ?: ctx.get(keys.paper.target()) ?: ctx.get(player)) as? Player ?: return@Action
          keys.locks.lock(who.uniqueId, raw, time.eval(ctx).toLong().coerceAtLeast(1))
        }
      }
    }
    engine.action("damage-item") {
      requires(player)
      val amount = param("amount", Parsers.NUMBER)
      val slot = optional("slot", Parsers.STRING, "mainhand")
      factory {
        val target = single(slot) ?: return@factory null
        val node: NumberNode = this[amount]
        Action { ctx ->
          val handle = (ctx.get(player) as CraftLivingEntity).handle
          val value = node.eval(ctx).toInt()
          val stack = handle.getItemBySlot(target)
          if (value > 0 && stack.isDamageableItem) {
            stack.hurtAndBreak(value, handle, target)
          }
        }
      }
    }
    engine.action("repair-item") {
      requires(player)
      val amount = param("amount", Parsers.NUMBER)
      val slot = optional("slot", Parsers.STRING, "mainhand")
      factory {
        val target = single(slot) ?: return@factory null
        val node: NumberNode = this[amount]
        Action { ctx ->
          val stack = (ctx.get(player) as CraftLivingEntity).handle.getItemBySlot(target)
          val value = node.eval(ctx).toInt()
          if (value > 0 && stack.isDamageableItem) {
            stack.damageValue = (stack.damageValue - value).coerceAtLeast(0)
          }
        }
      }
    }
  }

  private fun ElementArgs.group(slot: Param<String>): IntArray? {
    val raw = this[slot].trim().lowercase(Locale.ROOT)
    val group = SlotGroup.find(raw) ?: return error(
      slot,
      "'$raw' is not a valid slot",
      Suggestions.hintOrList(raw, SlotGroup.KEYS)
    )
    return SlotGroup.ordinals(listOf(group))
  }

  private fun ElementArgs.single(slot: Param<String>): EquipmentSlot? {
    val raw = this[slot].trim().lowercase(Locale.ROOT)
    if (raw !in SINGLE_SLOTS) {
      return error(slot, "'$raw' is not a specific slot", Suggestions.hintOrList(raw, SINGLE_SLOTS))
    }
    return SlotGroup.find(raw)!!.slots.first()
  }

  private fun attacker(damager: Entity): Entity {
    if (damager is Projectile) {
      return damager.shooter as? Entity ?: damager
    }
    return damager
  }

  private fun weaponOf(projectile: Projectile, items: EnchantedItems): EnchantedItem? {
    if (projectile !is AbstractArrow && projectile !is Trident) {
      return null
    }
    val stack = (projectile as CraftEntity).handle.weaponItem ?: return null
    return items.active(stack)
  }

  private fun applyDamage(event: EntityDamageEvent, ctx: TriggerContext, pk: PaperKeys) {
    if (ctx.isCancelled) {
      event.isCancelled = true
    }
    val value = ctx.getNumber(pk.damage())
    if (value.compareTo(event.damage) != 0) {
      event.damage = value.coerceAtLeast(0.0)
    }
  }
}
