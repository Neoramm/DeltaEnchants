package io.github.neoramm.deltaenchants.apply

import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.extras.Marks
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.ApplySettings
import io.github.neoramm.deltaenchants.message.StaticTexts
import io.papermc.paper.adventure.PaperAdventure
import net.kyori.adventure.text.Component
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.ItemEnchantments
import org.bukkit.craftbukkit.CraftRegistry
import org.bukkit.entity.Player
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class EnchantApplication(
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val settings: () -> ApplySettings,
) {

  enum class Denial(val message: String) {
    NOT_SUPPORTED("apply-not-supported"),
    INCOMPATIBLE("apply-incompatible"),
    REQUIRES("apply-requires"),
    LIMIT("apply-limit"),
    TYPE_LIMIT("apply-type-limit"),
    MAX_LEVEL("apply-max-level"),
  }

  class Plan(val holder: Holder<NmsEnchantment>, val level: Int, val removes: List<Holder<NmsEnchantment>>)

  sealed interface Verdict

  class Allowed(val plan: Plan) : Verdict

  class Denied(val reason: Denial, val detail: Component, val limit: Int = 0) : Verdict

  fun check(player: Player?, target: NmsItemStack, holder: Holder<NmsEnchantment>, level: Int): Verdict {
    val existing = EnchantmentHelper.getEnchantmentsForCrafting(target)
    val book = isBook(target)
    if (!book && !holder.value().canEnchant(target)) {
      return Denied(Denial.NOT_SUPPORTED, name(holder, level))
    }
    val rules = catalog.find(holder.value())?.rules
    val replaced = rules?.replaces.orEmpty().mapNotNull(::holder).filter { existing.getLevel(it) > 0 }
    val others =
      existing.keySet().filter { it.value() !== holder.value() && replaced.none { r -> r.value() === it.value() } }
    val conflict = others.firstOrNull { !NmsEnchantment.areCompatible(it, holder) }
    if (conflict != null) {
      return Denied(Denial.INCOMPATIBLE, name(conflict, existing.getLevel(conflict)))
    }
    val current = existing.getLevel(holder)
    val maxLevel = holder.value().maxLevel
    val next = when {
      current == 0 || level > current -> level
      level == current && current < maxLevel -> current + 1
      else -> return Denied(Denial.MAX_LEVEL, name(holder, current))
    }
    for ((key, minimum) in rules?.requires.orEmpty()) {
      val required = holder(key) ?: continue
      val found =
        if (required.value() === holder.value()) next else others.firstOrNull { it.value() === required.value() }
          ?.let { existing.getLevel(it) } ?: 0
      if (found < minimum) {
        return Denied(Denial.REQUIRES, name(required, minimum))
      }
    }
    if (!book) {
      val counted = others.count { counts(it) } + if (counts(holder)) 1 else 0
      val limit = limit(player, target)
      if (limit > 0 && counted > limit) {
        return Denied(Denial.LIMIT, name(holder, next), limit)
      }
      val type = catalog.type(holder)
      if (type.limit > 0 && others.count { catalog.type(it) === type } + 1 > type.limit) {
        return Denied(Denial.TYPE_LIMIT, StaticTexts.render(type.name), type.limit)
      }
    }
    return Allowed(Plan(holder, next, replaced))
  }

  fun apply(target: NmsItemStack, plan: Plan) {
    for (removed in plan.removes) {
      items.set(target, removed, 0)
    }
    items.set(target, plan.holder, plan.level)
  }

  fun valid(player: Player?, target: NmsItemStack, enchantments: ItemEnchantments): Boolean {
    if (isBook(target)) {
      return true
    }
    val all = enchantments.keySet()
    for (holder in all) {
      val rules = catalog.find(holder.value())?.rules ?: continue
      for ((key, minimum) in rules.requires) {
        val required = holder(key) ?: continue
        if (enchantments.getLevel(required) < minimum) {
          return false
        }
      }
    }
    val limit = limit(player, target)
    if (limit > 0 && all.count { counts(it) } > limit) {
      return false
    }
    val byType = all.groupBy { catalog.type(it) }
    return byType.none { (type, members) -> type.limit > 0 && members.size > type.limit }
  }

  fun limit(player: Player?, target: NmsItemStack): Int {
    val base = limit(player)
    return if (base > 0) base + Marks.slots(target) else base
  }

  fun limit(player: Player?): Int {
    val base = settings().maxEnchants
    if (player == null) {
      return base
    }
    var best = -1
    for (permission in player.effectivePermissions) {
      if (!permission.value || !permission.permission.startsWith(LIMIT_PREFIX)) {
        continue
      }
      val amount = permission.permission.substring(LIMIT_PREFIX.length).toIntOrNull() ?: continue
      if (amount > best) {
        best = amount
      }
    }
    return if (best >= 0) best else base
  }

  private fun counts(holder: Holder<NmsEnchantment>): Boolean =
    settings().countVanilla || catalog.find(holder.value()) != null

  companion object {

    const val LIMIT_PREFIX = "deltaenchants.limit."

    fun isBook(stack: NmsItemStack): Boolean = stack.`is`(Items.BOOK) || stack.`is`(Items.ENCHANTED_BOOK)

    fun holder(key: String): Holder<NmsEnchantment>? {
      val identifier = Identifier.tryParse(key) ?: return null
      return CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT).get(identifier).orElse(null)
    }

    fun name(holder: Holder<NmsEnchantment>, level: Int): Component =
      PaperAdventure.asAdventure(NmsEnchantment.getFullname(holder, level.coerceAtLeast(1)))
  }
}
