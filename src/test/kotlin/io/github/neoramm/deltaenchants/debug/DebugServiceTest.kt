package io.github.neoramm.deltaenchants.debug

import io.github.neoramm.triggerengine.paper.metrics.PluginMetrics
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import org.bukkit.Server
import org.bukkit.command.CommandSender
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.PluginManager
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.*
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class DebugServiceTest {

  private val plugin = mock(Plugin::class.java)
  private val server = mock(Server::class.java)
  private val pluginManager = mock(PluginManager::class.java)
  private val scheduler = mock(GlobalRegionScheduler::class.java)
  private val metrics = PluginMetrics()

  @BeforeEach
  fun setUp() {
    `when`(plugin.server).thenReturn(server)
    `when`(server.pluginManager).thenReturn(pluginManager)
    `when`(server.globalRegionScheduler).thenReturn(scheduler)
    `when`(pluginManager.isPluginEnabled("spark")).thenReturn(false)
    `when`(scheduler.runAtFixedRate(eq(plugin), any(), anyLong(), anyLong()))
      .thenReturn(mock(ScheduledTask::class.java))
  }

  @Test
  fun statusReportsPaperFallbackWhenSparkIsAbsent() {
    val service = DebugService(plugin, metrics)
    val status = plain(service.status(mock(CommandSender::class.java)))
    assertTrue(status.contains("stopped"))
    assertTrue(status.contains("Paper fallback"))
  }

  @Test
  fun toggleStartsAndStopsTheMonitor() {
    val service = DebugService(plugin, metrics)
    val sender = mock(CommandSender::class.java)
    assertTrue(service.toggle(sender))
    assertTrue(metrics.isEnabled)
    assertTrue(service.toggle(sender))
    assertFalse(metrics.isEnabled)
  }

  private fun plain(component: Component): String {
    val builder = StringBuilder()
    append(component, builder)
    return builder.toString()
  }

  private fun append(component: Component, builder: StringBuilder) {
    if (component is TextComponent) {
      builder.append(component.content())
    }
    component.children().forEach { append(it, builder) }
  }
}
