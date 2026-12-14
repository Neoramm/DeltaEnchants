package io.github.neoramm.deltaenchants

import io.github.neoramm.metacore.MetaCore
import io.github.neoramm.metacore.MetaModule
import io.github.neoramm.deltaenchants.apply.*
import io.github.neoramm.deltaenchants.command.DebugCommand
import io.github.neoramm.deltaenchants.command.ExtraCommands
import io.github.neoramm.deltaenchants.command.ForceEnchantCommand
import io.github.neoramm.deltaenchants.command.DeltaEnchantsCommand
import io.github.neoramm.deltaenchants.debug.DebugService
import io.github.neoramm.deltaenchants.definition.DefinitionReader
import io.github.neoramm.deltaenchants.display.DescriptionToggles
import io.github.neoramm.deltaenchants.display.PacketDisplay
import io.github.neoramm.deltaenchants.display.TooltipRenderer
import io.github.neoramm.deltaenchants.enchant.EnchantCatalog
import io.github.neoramm.deltaenchants.engine.*
import io.github.neoramm.deltaenchants.extras.*
import io.github.neoramm.deltaenchants.gui.EnchantMenus
import io.github.neoramm.deltaenchants.gui.ExtraMenus
import io.github.neoramm.deltaenchants.hook.BookItems
import io.github.neoramm.deltaenchants.hook.PlaceholderHook
import io.github.neoramm.deltaenchants.item.Books
import io.github.neoramm.deltaenchants.item.EnchantedItems
import io.github.neoramm.deltaenchants.message.RichTexts
import io.github.neoramm.deltaenchants.message.Settings
import io.github.neoramm.deltaenchants.migrate.AdvancedEnchantmentsProfile
import io.github.neoramm.deltaenchants.migrate.AdvancedItems
import io.github.neoramm.deltaenchants.migrate.EcoEnchantsProfile
import io.github.neoramm.deltaenchants.registry.BootstrapState
import io.github.neoramm.deltaenchants.registry.CodeRegistry
import io.github.neoramm.triggerengine.core.compile.CompileResult
import io.github.neoramm.triggerengine.core.compile.Diagnostic
import io.github.neoramm.triggerengine.core.compile.LoadSession
import io.github.neoramm.triggerengine.core.compile.Severity
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticCollector
import io.github.neoramm.triggerengine.core.compile.impl.DiagnosticFormatter
import io.github.neoramm.triggerengine.core.config.SourcePosition
import io.github.neoramm.triggerengine.paper.PaperTriggers
import io.github.neoramm.triggerengine.paper.gui.MenuService
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import org.bukkit.event.EventPriority
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level

class DeltaEnchantsPlugin : JavaPlugin() {

  private val io: ExecutorService = Executors.newSingleThreadExecutor { task ->
    Thread(task, "DeltaEnchants-IO").apply { isDaemon = true }
  }
  private val reloading = AtomicBoolean()

  @Volatile
  private var settings: Settings? = null
  private var paper: PaperTriggers? = null
  private lateinit var loader: EnchantLoader
  private lateinit var menus: EnchantMenus
  private lateinit var texts: RichTexts
  private var packets: PacketDisplay? = null
  private var placeholderHook: (() -> Unit)? = null
  private var debug: DebugService? = null

  @Volatile
  private var changes: List<String> = emptyList()
  private lateinit var specs: ItemSpecs
  private lateinit var specialItems: SpecialItems
  private lateinit var keys: EnchantKeys
  private lateinit var setTracker: SetTracker
  private lateinit var kits: Kits
  private lateinit var extraMenus: ExtraMenus

  override fun onEnable() {
    if (BootstrapState.files == null) {
      logger.warning("Bootstrap did not run; enchantments will not be in the vanilla registry")
      BootstrapState.files = DefinitionReader(dataPath, DiagnosticCollector()).read()
    }
    val merged = BootstrapState.merged()
    val catalog = EnchantCatalog.resolve(merged.definitions) { logger.warning(it) }
    val items = EnchantedItems(catalog)
    val triggers = MetaCore.triggers()
    paper = triggers
    keys = EnchantExtension.install(triggers) { items }
    texts = RichTexts(triggers, keys, logger)
    val current = Settings.read(dataPath.resolve("config.yml"), texts)
    settings = current
    val books = Books(items, catalog, triggers, keys) { (settings ?: current).apply.rates }
    val application = EnchantApplication(catalog, items) { (settings ?: current).apply }
    val toggles = DescriptionToggles()
    specs = ItemSpecs(triggers, keys)
    specialItems = SpecialItems(specs)
    val gifts = Gifts(specs)
    val renderer = TooltipRenderer(catalog, books, toggles, { (settings ?: current).tooltip }, specialItems::lines)
    val placeholders = triggers.engine().placeholders()
    CodeRegistry.extensions().forEach { it(triggers, keys) }
    loader = EnchantLoader(
      triggers,
      dataPath,
      catalog,
      keys,
      items,
      merged.code,
      worlds = { (settings ?: current).apply.disabledWorlds })
    val menuService = MenuService.register(this)
    menus = EnchantMenus(triggers.engine(), keys, catalog, books, texts, menuService) { (settings ?: current).messages }
    if (current.legacyMenu) {
      logger.warning("The 'menu' section in config.yml is no longer used: menus live in the menus/ folder")
    }
    MetaCore.migration(EcoEnchantsProfile(), MigrationCheck(triggers, keys, dataPath))
    MetaCore.migration(
      AdvancedEnchantmentsProfile { DefinitionReader(dataPath, DiagnosticCollector()).rarities().keys },
      MigrationCheck(triggers, keys, dataPath)
    )
    val events = server.pluginManager
    events.registerEvents(PlaceholderPreloader(placeholders) { items }, this)
    val payments = Payments(triggers.wallets())
    val specialListener =
      SpecialListener(this, specialItems, catalog, items, books, gifts) { (settings ?: current).messages }
    events.registerEvents(specialListener, this)
    setTracker = SetTracker(specs, texts) { (settings ?: current).extras.sets }
    events.registerEvents(setTracker, this)
    kits = Kits(specs, gifts)
    extraMenus =
      ExtraMenus(triggers.engine(), keys, kits, gifts, payments, texts, menuService) { (settings ?: current).messages }
    val trades = TradeMenus(this, catalog, books, specialItems, gifts, payments) { settings ?: current }
    events.registerEvents(trades, this)
    val extraCommands = ExtraCommands(extraMenus, trades, kits, setTracker) { settings ?: current }
    MetaCore.registerModule(MetaModule.of(MODULE, ::load))
    events.registerEvents(
      DragAndDrop(
        this,
        catalog,
        application,
        books,
        payments,
        { settings ?: current },
        specialListener::protect
      ), this
    )
    events.registerEvents(Workstations(catalog, items, books, application) { settings ?: current }, this)
    events.registerEvents(Obtaining(catalog, items, books), this)
    events.registerEvents(toggles, this)
    val advanced = AdvancedItems(catalog, items, books, logger) { (settings ?: current).advanced }
    events.registerEvents(advanced, this)
    events.registerEvent(
      PlayerQuitEvent::class.java, toggles, EventPriority.MONITOR,
      { _, event -> keys.locks.forget((event as PlayerQuitEvent).player.uniqueId) }, this
    )
    val display = PacketDisplay(this, renderer)
    events.registerEvents(display, this)
    display.start()
    packets = display
    triggers.externalItemRegistry().register(BookItems(catalog, books, keys.paper.player(), specialItems, setTracker))
    if (events.isPluginEnabled("PlaceholderAPI")) {
      placeholderHook = PlaceholderHook.register(this, catalog, items, application)
    }
    triggers.passive().interval(EnchantHolder.NAMESPACE, current.passiveInterval)
    val force = ForceEnchantCommand { items }
    val main =
      DeltaEnchantsCommand(
        catalog, items, books, menus, { (settings ?: current).messages }, ::reload, application, toggles,
        { changes }, advanced, specialItems, extraCommands::attach
      )
    val debugService = DebugService(this, triggers.metrics())
    debugService.start()
    debug = debugService
    lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
      event.registrar().register(force.build(), "Enchant the held item ignoring the max level")
      event.registrar().register(main.build(), "DeltaEnchants menu and administration", listOf("denchants", "dench"))
      event.registrar().register(DebugCommand.build(debugService), "Shows live server and trigger engine performance")
    }
    logger.info("DeltaEnchants ready with ${catalog.size} enchantments")
  }

  override fun onDisable() {
    debug?.stopAll()
    debug = null
    packets?.stop()
    placeholderHook?.invoke()
    paper?.externalItemRegistry()?.unregister(DefinitionReader.NAMESPACE)
    MetaCore.unregisterModule(MODULE)
    MetaCore.removeMigration("ecoenchants")
    MetaCore.removeMigration("advancedenchantments")
    paper?.passive()?.forget(EnchantHolder.NAMESPACE)
    paper?.engine()?.placeholders()?.flush()
    io.shutdown()
    try {
      io.awaitTermination(5, TimeUnit.SECONDS)
    } catch (_: InterruptedException) {
      Thread.currentThread().interrupt()
    }
  }

  fun reload(callback: (CompileResult?) -> Unit) {
    if (!reloading.compareAndSet(false, true)) {
      callback(null)
      return
    }
    io.execute {
      val prepared = try {
        settings = Settings.read(dataPath.resolve("config.yml"), texts)
        MetaCore.prepare(MODULE)
      } catch (error: RuntimeException) {
        logger.log(Level.SEVERE, "Could not prepare reload", error)
        val failure = Diagnostic(Severity.ERROR, SourcePosition.UNKNOWN, "reload failed: ${error.message}", null)
        server.globalRegionScheduler.execute(this) { callback(CompileResult(false, 0, listOf(failure))) }
        reloading.set(false)
        return@execute
      }
      server.globalRegionScheduler.execute(this) {
        try {
          val result = prepared.publish()
          settings?.let { paper?.passive()?.interval(EnchantHolder.NAMESPACE, it.passiveInterval) }
          packets?.refresh()
          callback(result)
        } finally {
          reloading.set(false)
        }
      }
    }
  }

  private fun load(session: LoadSession): Runnable {
    val staged = loader.stage(session)
    val loadedMenus = menus.load(dataPath.resolve("menus"), session.diagnostics())
    val loadedSpecials = SpecialReader(specs, dataPath, session.diagnostics()).read()
    val loadedSets = SetReader(specs, dataPath, session) { SetHolder(it, keys, setTracker) }.read()
    val loadedKits = KitReader(specs, dataPath, session.diagnostics()).read()
    val loadedExtras = extraMenus.load(dataPath.resolve("menus"), session.diagnostics())
    return Runnable {
      loader.apply(staged)
      specialItems.specials = loadedSpecials
      setTracker.sets = loadedSets
      kits.kits = loadedKits
      extraMenus.publish(loadedExtras)
      menus.publish(loadedMenus)
      changes = staged.session.diagnostics().all().filter { !it.isError }.map(DiagnosticFormatter::format)
      packets?.refresh()
    }
  }

  companion object {

    const val MODULE = EnchantHolder.NAMESPACE
  }
}
