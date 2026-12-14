package io.github.neoramm.deltaenchants.apply

import io.github.neoramm.deltaenchants.definition.SoulboundCost
import io.github.neoramm.deltaenchants.definition.Source
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.tags.EnchantmentTags
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.EnchantmentHelper
import org.bukkit.Material
import org.bukkit.craftbukkit.CraftRegistry
import org.bukkit.craftbukkit.entity.CraftLivingEntity
import org.bukkit.craftbukkit.inventory.CraftItemStack
import org.bukkit.entity.Item
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.CreatureSpawnEvent
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.entity.VillagerAcquireTradeEvent
import org.bukkit.event.player.PlayerFishEvent
import org.bukkit.event.world.LootGenerateEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.MerchantRecipe
import java.util.concurrent.ThreadLocalRandom
import net.minecraft.world.item.ItemStack as NmsItemStack
import net.minecraft.world.item.enchantment.Enchantment as NmsEnchantment

class Obtaining(
  private val catalog: EnchantCatalog,
  private val items: EnchantedItems,
  private val books: Books,
) : Listener {

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onTrade(event: VillagerAcquireTradeEvent) {
    val recipe = event.recipe
    val result = recipe.result
    val adjusted = if (result.type == Material.ENCHANTED_BOOK) {
      adjust(result, Source.VILLAGERS, EnchantmentTags.TRADEABLE)
    } else {
      if (!EnchantmentHelper.hasAnyEnchantments(CraftItemStack.unwrap(result))) return
      adjust(result, Source.TRADED_EQUIPMENT, EnchantmentTags.ON_TRADED_EQUIPMENT)
    } ?: return
    val copy = MerchantRecipe(
      adjusted, recipe.uses, recipe.maxUses, recipe.hasExperienceReward(),
      recipe.villagerExperience, recipe.priceMultiplier, recipe.demand, recipe.specialPrice,
      recipe.shouldIgnoreDiscounts()
    )
    copy.ingredients = recipe.ingredients
    event.recipe = copy
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onLoot(event: LootGenerateEvent) {
    if (event.lootTable.key.key.contains(FISHING_TABLE)) {
      return
    }
    val loot = event.loot
    for (i in loot.indices) {
      val stack = loot[i] ?: continue
      adjust(stack, Source.LOOT, EnchantmentTags.ON_RANDOM_LOOT)?.let { loot[i] = it }
    }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onFish(event: PlayerFishEvent) {
    if (event.state != PlayerFishEvent.State.CAUGHT_FISH) {
      return
    }
    val caught = event.caught as? Item ?: return
    adjust(caught.itemStack, Source.FISHING, EnchantmentTags.ON_RANDOM_LOOT)?.let { caught.itemStack = it }
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  fun onCreatureSpawn(event: CreatureSpawnEvent) {
    if (event.spawnReason == SpawnReason.CUSTOM || !catalog.mobChancesPartial) return
    val handle = (event.entity as? CraftLivingEntity)?.handle ?: return
    for (slot in MOB_SLOTS) {
      val stack = handle.getItemBySlot(slot)
      if (!stack.isEmpty) removeFailed(stack, Source.MOB_EQUIPMENT)
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  fun onDeath(event: PlayerDeathEvent) {
    if (event.keepInventory) {
      return
    }
    val random = ThreadLocalRandom.current()
    val kept = ArrayList<ItemStack>()
    val drops = event.drops.iterator()
    while (drops.hasNext()) {
      val drop = drops.next() ?: continue
      val stack = CraftItemStack.unwrap(drop)
      if (stack.isEmpty || EnchantApplication.isBook(stack)) {
        continue
      }
      val bound = stack.enchantments.entrySet().firstNotNullOfOrNull { entry ->
        catalog.find(entry.key.value())?.takeIf { it.rules.soulbound.enabled }?.let { it to entry.intValue }
      } ?: continue
      val (enchant, level) = bound
      val soulbound = enchant.rules.soulbound
      if (random.nextDouble(100.0) >= soulbound.chance) {
        continue
      }
      val copy = stack.copy()
      when (soulbound.cost) {
        SoulboundCost.NONE -> {}
        SoulboundCost.LEVEL -> items.set(copy, enchant.holder, level - 1)
        SoulboundCost.ALL -> items.set(copy, enchant.holder, 0)
      }
      drops.remove()
      kept += CraftItemStack.asCraftMirror(copy)
    }
    event.itemsToKeep.addAll(kept)
  }

  fun adjust(original: ItemStack, source: Source, fallback: TagKey<NmsEnchantment>): ItemStack? {
    if (original.isEmpty) {
      return null
    }
    var stack = CraftItemStack.unwrap(original).copy()
    var changed = removeFailed(stack, source)
    if (changed && !EnchantmentHelper.hasAnyEnchantments(stack)) {
      val replacement = vanilla(fallback)
      if (replacement != null) {
        items.set(stack, replacement, ThreadLocalRandom.current().nextInt(replacement.value().maxLevel) + 1)
      } else if (stack.`is`(Items.ENCHANTED_BOOK)) {
        return null
      }
    }
    books.restyle(stack)?.let {
      stack = it
      changed = true
    }
    return if (changed) CraftItemStack.asCraftMirror(stack) else null
  }

  private fun removeFailed(stack: NmsItemStack, source: Source): Boolean {
    if (stack.isEmpty) return false
    val random = ThreadLocalRandom.current()
    var changed = false
    for (entry in EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
      val enchant = catalog.find(entry.key.value()) ?: continue
      val chance = enchant.rules.chance(source)
      if (chance >= 100.0) continue
      if (!shouldKeep(chance, random.nextDouble(100.0))) {
        items.set(stack, entry.key, 0)
        changed = true
      }
    }
    return changed
  }

  private fun vanilla(tag: TagKey<NmsEnchantment>): Holder<NmsEnchantment>? {
    val options = CraftRegistry.getMinecraftRegistry(Registries.ENCHANTMENT).get(tag).orElse(null) ?: return null
    val pool = options.filter { catalog.find(it.value()) == null }
    return if (pool.isEmpty()) null else pool[ThreadLocalRandom.current().nextInt(pool.size)]
  }

  companion object {

    private const val FISHING_TABLE = "gameplay/fishing"

    private val MOB_SLOTS = arrayOf(
      EquipmentSlot.MAINHAND,
      EquipmentSlot.OFFHAND,
      EquipmentSlot.FEET,
      EquipmentSlot.LEGS,
      EquipmentSlot.CHEST,
      EquipmentSlot.HEAD,
      EquipmentSlot.BODY,
    )

    internal fun shouldKeep(chance: Double, roll: Double): Boolean = roll < chance
  }
}
