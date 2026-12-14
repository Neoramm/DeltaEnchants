package io.github.neoramm.deltaenchants.display

import io.netty.channel.Channel
import io.netty.channel.ChannelDuplexHandler
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelPromise
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.*
import net.minecraft.world.item.trading.MerchantOffer
import net.minecraft.world.item.trading.MerchantOffers
import org.bukkit.Bukkit
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.plugin.Plugin
import java.util.*
import java.util.logging.Level
import net.minecraft.world.item.ItemStack as NmsItemStack

class PacketDisplay(private val plugin: Plugin, private val renderer: TooltipRenderer) : Listener {

  @Volatile
  private var failed = false

  fun start() {
    Bukkit.getOnlinePlayers().forEach(::inject)
  }

  fun stop() {
    for (player in Bukkit.getOnlinePlayers()) {
      val channel = channel(player) ?: continue
      channel.eventLoop().execute {
        if (channel.pipeline().get(NAME) != null) {
          channel.pipeline().remove(NAME)
        }
      }
    }
  }

  fun refresh() {
    renderer.invalidate()
    for (player in Bukkit.getOnlinePlayers()) {
      player.scheduler.run(plugin, { player.updateInventory() }, null)
    }
  }

  @EventHandler(priority = EventPriority.LOWEST)
  fun onJoin(event: PlayerJoinEvent) {
    inject(event.player)
    val player = event.player
    player.scheduler.run(plugin, { player.updateInventory() }, null)
  }

  private fun inject(player: Player) {
    val channel = channel(player) ?: return
    val viewer = player.uniqueId
    channel.eventLoop().execute {
      val pipeline = channel.pipeline()
      if (pipeline.get(NAME) == null && pipeline.get(PACKET_HANDLER) != null) {
        pipeline.addBefore(PACKET_HANDLER, NAME, Handler(viewer))
      }
    }
  }

  private fun channel(player: Player): Channel? = (player as? CraftPlayer)?.handle?.connection?.connection?.channel

  private inner class Handler(private val viewer: UUID) : ChannelDuplexHandler() {

    override fun write(ctx: ChannelHandlerContext, msg: Any, promise: ChannelPromise) {
      ctx.write(safely(msg) { outgoing(it) }, promise)
    }

    override fun channelRead(ctx: ChannelHandlerContext, msg: Any) {
      ctx.fireChannelRead(safely(msg) { incoming(it) })
    }

    private inline fun safely(msg: Any, change: (Any) -> Any): Any = try {
      change(msg)
    } catch (error: RuntimeException) {
      if (!failed) {
        failed = true
        plugin.logger.log(
          Level.WARNING,
          "Could not change the enchantment tooltip of an item; it is shown as vanilla",
          error
        )
      }
      msg
    }

    private fun incoming(msg: Any): Any {
      if (msg !is ServerboundSetCreativeModeSlotPacket) {
        return msg
      }
      val stripped = renderer.strip(msg.itemStack())
      return if (stripped === msg.itemStack()) msg else ServerboundSetCreativeModeSlotPacket(msg.slotNum(), stripped)
    }

    private fun outgoing(msg: Any): Any = when (msg) {
      is ClientboundContainerSetContentPacket -> {
        val items = renderAll(msg.items())
        val carried = render(msg.carriedItem())
        if (items !== msg.items() || carried !== msg.carriedItem()) {
          ClientboundContainerSetContentPacket(msg.containerId(), msg.stateId(), items, carried)
        } else {
          msg
        }
      }

      is ClientboundContainerSetSlotPacket -> {
        val item = render(msg.item)
        if (item === msg.item) msg else ClientboundContainerSetSlotPacket(msg.containerId, msg.stateId, msg.slot, item)
      }

      is ClientboundSetCursorItemPacket -> {
        val item = render(msg.contents())
        if (item === msg.contents()) msg else ClientboundSetCursorItemPacket(item)
      }

      is ClientboundSetPlayerInventoryPacket -> {
        val item = render(msg.contents())
        if (item === msg.contents()) msg else ClientboundSetPlayerInventoryPacket(msg.slot(), item)
      }

      is ClientboundMerchantOffersPacket -> offers(msg)
      is ClientboundBundlePacket -> bundle(msg)
      else -> msg
    }

    private fun renderAll(items: List<NmsItemStack>): List<NmsItemStack> {
      var copy: MutableList<NmsItemStack>? = null
      for (index in items.indices) {
        val item = items[index]
        val rendered = render(item)
        if (copy == null && rendered !== item) {
          copy = ArrayList(items.size)
          for (before in 0 until index) {
            copy += items[before]
          }
        }
        copy?.add(rendered)
      }
      return copy ?: items
    }

    @Suppress("UNCHECKED_CAST")
    private fun bundle(msg: ClientboundBundlePacket): Any {
      var copy: MutableList<Packet<in ClientGamePacketListener>>? = null
      var index = 0
      for (packet in msg.subPackets()) {
        val changed = outgoing(packet) as Packet<in ClientGamePacketListener>
        if (copy == null && changed !== packet) {
          copy = ArrayList()
          for (before in msg.subPackets()) {
            if (copy.size == index) {
              break
            }
            copy += before
          }
        }
        copy?.add(changed)
        index++
      }
      return if (copy == null) msg else ClientboundBundlePacket(copy)
    }

    private fun offers(msg: ClientboundMerchantOffersPacket): Any {
      var changed = false
      val offers = MerchantOffers()
      for (offer in msg.offers) {
        val result = render(offer.result)
        if (result === offer.result) {
          offers += offer
          continue
        }
        changed = true
        val copy = MerchantOffer(
          offer.itemCostA, offer.itemCostB, result, offer.uses, offer.maxUses, offer.xp, offer.priceMultiplier,
          offer.demand
        )
        copy.ignoreDiscounts = offer.ignoreDiscounts
        copy.specialPriceDiff = offer.specialPriceDiff
        copy.rewardExp = offer.rewardExp
        offers += copy
      }
      return if (!changed) msg else ClientboundMerchantOffersPacket(
        msg.containerId, offers, msg.villagerLevel, msg.villagerXp,
        msg.showProgress(), msg.canRestock()
      )
    }

    private fun render(item: NmsItemStack): NmsItemStack = renderer.render(item, viewer)
  }

  companion object {

    const val NAME = "deltaenchants_display"
    private const val PACKET_HANDLER = "packet_handler"
  }
}
