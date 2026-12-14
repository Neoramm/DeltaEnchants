package io.github.neoramm.deltaenchants.debug

import io.github.neoramm.triggerengine.paper.metrics.PluginMetrics
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.lang.management.ManagementFactory
import java.util.*

class DebugService(private val plugin: Plugin, private val metrics: PluginMetrics) : Listener {

  private val sessions = HashMap<CommandSender, Session>()
  private var spark: SparkStats? = null
  private var sparkRetry = 0

  fun start() {
    plugin.server.pluginManager.registerEvents(this, plugin)
  }

  @Synchronized
  fun toggle(sender: CommandSender): Boolean =
    if (sessions.containsKey(sender)) stop(sender, true) else start(sender, true)

  @Synchronized
  fun start(sender: CommandSender, notify: Boolean): Boolean {
    if (sessions.containsKey(sender)) {
      if (notify) {
        sender.sendMessage(Component.text("The debug monitor is already running.", NamedTextColor.YELLOW))
      }
      return false
    }
    val player = sender as? Player
    val session = Session(sender, player, metrics.snapshot())
    val task = if (player != null) {
      player.scheduler.runAtFixedRate(plugin, { sample(session) }, null, PERIOD_TICKS, PERIOD_TICKS)
    } else {
      plugin.server.globalRegionScheduler.runAtFixedRate(plugin, { sample(session) }, PERIOD_TICKS, PERIOD_TICKS)
    }
    if (task == null) {
      if (notify) {
        sender.sendMessage(Component.text("The debug monitor could not be scheduled.", NamedTextColor.RED))
      }
      return false
    }
    session.task = task
    sessions[sender] = session
    metrics.isEnabled = true
    if (notify) {
      val source = if (spark() != null) "Source: Spark." else "Source: Paper (Spark unavailable)."
      sender.sendMessage(
        Component.text("Debug monitor started; it refreshes every 2 ticks. ", NamedTextColor.GREEN)
          .append(Component.text(source, NamedTextColor.GRAY))
      )
    }
    return true
  }

  @Synchronized
  fun stop(sender: CommandSender, notify: Boolean): Boolean {
    val session = sessions.remove(sender)
    if (session == null) {
      if (notify) {
        sender.sendMessage(Component.text("The debug monitor is not running.", NamedTextColor.YELLOW))
      }
      return false
    }
    session.cancel()
    if (sessions.isEmpty()) {
      metrics.isEnabled = false
    }
    if (notify) {
      sender.sendMessage(Component.text("Debug monitor stopped.", NamedTextColor.GRAY))
    }
    return true
  }

  @Synchronized
  fun stopAll() {
    sessions.values.forEach(Session::cancel)
    sessions.clear()
    metrics.isEnabled = false
    HandlerList.unregisterAll(this)
  }

  @Synchronized
  fun status(sender: CommandSender): Component {
    val running = sessions.containsKey(sender)
    return Component.text("Debug monitor: ", NamedTextColor.GRAY)
      .append(
        Component.text(
          if (running) "running" else "stopped",
          if (running) NamedTextColor.GREEN else NamedTextColor.YELLOW
        )
      )
      .append(Component.text(" | engine metrics: ", NamedTextColor.GRAY))
      .append(Component.text(if (metrics.isEnabled) "on" else "off", NamedTextColor.WHITE))
      .append(Component.text(" | source: ", NamedTextColor.GRAY))
      .append(Component.text(if (spark() != null) "Spark" else "Paper fallback", NamedTextColor.WHITE))
  }

  @EventHandler(priority = EventPriority.MONITOR)
  fun onQuit(event: PlayerQuitEvent) {
    stop(event.player, false)
  }

  private fun sample(session: Session) {
    val player = session.player
    if (player != null && !player.isOnline) {
      stop(session.sender, false)
      return
    }
    val now = metrics.snapshot()
    val delta = now.delta(session.previous)
    session.previous = now
    session.samples++
    if (player == null && session.samples % CONSOLE_EVERY != 0L) {
      return
    }
    val line = line(delta, player != null)
    if (player != null) {
      player.sendActionBar(line)
    } else {
      session.sender.sendMessage(line)
    }
  }

  private fun line(delta: PluginMetrics.Delta, compact: Boolean): Component {
    val stats = spark()
    var mspt = stats?.mspt() ?: -1.0
    var tps = stats?.tps() ?: -1.0
    if (mspt < 0.0) mspt = plugin.server.averageTickTime
    if (tps < 0.0) tps = plugin.server.tps.firstOrNull() ?: -1.0
    val engineMillis = delta.millisPerTick()
    val engineCpu = delta.cpuMillisPerTick()
    val engineAllocated = delta.allocatedBytesPerTick()
    val share = if (mspt > 0.0) engineMillis / mspt * 100.0 else -1.0
    val msptColor = when {
      mspt < 0.0 -> NamedTextColor.GRAY
      mspt <= 40.0 -> NamedTextColor.GREEN
      mspt <= 50.0 -> NamedTextColor.YELLOW
      else -> NamedTextColor.RED
    }
    val tpsColor = when {
      tps < 0.0 -> NamedTextColor.GRAY
      tps >= 19.5 -> NamedTextColor.GREEN
      tps >= 15.0 -> NamedTextColor.YELLOW
      else -> NamedTextColor.RED
    }
    val shareColor = when {
      share < 0.0 -> NamedTextColor.GRAY
      share <= 5.0 -> NamedTextColor.GREEN
      share <= 15.0 -> NamedTextColor.YELLOW
      else -> NamedTextColor.RED
    }
    val line = Component.text()
      .append(Component.text("MSPT ", NamedTextColor.GRAY))
      .append(Component.text(decimals(mspt, 2), msptColor))
      .append(Component.text(" | TPS ", NamedTextColor.GRAY))
      .append(Component.text(decimals(tps, 2), tpsColor))
      .append(Component.text(if (compact) " | T " else " | Tick ", NamedTextColor.GRAY))
      .append(Component.text(plugin.server.currentTick.toString(), NamedTextColor.WHITE))
      .append(Component.text(if (compact) " | E " else " | Engine ", NamedTextColor.GRAY))
      .append(Component.text(decimals(engineMillis, 2) + "ms/t", shareColor))
      .append(Component.text(" ", NamedTextColor.GRAY))
      .append(Component.text(if (share < 0.0) "--" else decimals(share, 1) + "%", shareColor))
      .append(Component.text(" | CPU ", NamedTextColor.GRAY))
      .append(
        Component.text(
          if (metrics.isCpuSupported) {
            decimals(engineCpu, 2) + if (compact) "" else "ms/t"
          } else {
            "--"
          }, NamedTextColor.WHITE
        )
      )
      .append(Component.text(" | Alloc ", NamedTextColor.GRAY))
      .append(
        Component.text(
          if (metrics.isAllocationSupported) {
            bytes(engineAllocated.toLong()) + "/t"
          } else {
            "--"
          }, NamedTextColor.WHITE
        )
      )
    if (!compact) {
      val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage
      line.append(Component.text(" | Heap ", NamedTextColor.GRAY))
        .append(Component.text(bytes(heap.used), NamedTextColor.WHITE))
    }
    return line.build()
  }

  @Synchronized
  private fun spark(): SparkStats? {
    spark?.let { return it }
    if (sparkRetry > 0) {
      sparkRetry--
      return null
    }
    sparkRetry = SPARK_RETRY
    if (!plugin.server.pluginManager.isPluginEnabled("spark")) {
      return null
    }
    return SparkStats.create().also { spark = it }
  }

  private fun decimals(value: Double, digits: Int): String =
    if (value < 0.0) "--" else String.format(Locale.ROOT, "%.${digits}f", value)

  private fun bytes(value: Long): String = when {
    value < 1024L -> "${value}B"
    value < 1024L * 1024L -> String.format(Locale.ROOT, "%.1fKB", value / 1024.0)
    value < 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.1fMB", value / (1024.0 * 1024.0))
    else -> String.format(Locale.ROOT, "%.2fGB", value / (1024.0 * 1024.0 * 1024.0))
  }

  private class Session(
    val sender: CommandSender,
    val player: Player?,
    var previous: PluginMetrics.Snapshot,
  ) {
    var task: ScheduledTask? = null
    var samples = 0L

    fun cancel() {
      task?.cancel()
    }
  }

  private companion object {
    const val PERIOD_TICKS = 2L
    const val CONSOLE_EVERY = 10L
    const val SPARK_RETRY = 20
  }
}
