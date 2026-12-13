package de.mm20.launcher2

import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserManager
import androidx.core.content.getSystemService
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import de.mm20.launcher2.search.Application as SearchApplication
import de.mm20.launcher2.searchable.PinnedLevel
import de.mm20.launcher2.applications.LauncherAppDeserializer
import de.mm20.launcher2.applications.applicationsModule
import de.mm20.launcher2.appshortcuts.appShortcutsModule
import de.mm20.launcher2.backup.backupModule
import de.mm20.launcher2.badges.badgesModule
import de.mm20.launcher2.calculator.calculatorModule
import de.mm20.launcher2.calendar.calendarModule
import de.mm20.launcher2.contacts.contactsModule
import de.mm20.launcher2.data.customattrs.CustomAttributesRepository
import de.mm20.launcher2.data.customattrs.customAttrsModule
import de.mm20.launcher2.data.i18nDataModule
import de.mm20.launcher2.database.databaseModule
import de.mm20.launcher2.debug.initDebugMode
import de.mm20.launcher2.files.filesModule
import de.mm20.launcher2.globalactions.globalActionsModule
import de.mm20.launcher2.icons.IconService
import de.mm20.launcher2.icons.iconsModule
import de.mm20.launcher2.music.musicModule
import de.mm20.launcher2.notifications.notificationsModule
import de.mm20.launcher2.permissions.permissionsModule
import de.mm20.launcher2.preferences.GestureAction
import de.mm20.launcher2.preferences.SystemBarColors
import de.mm20.launcher2.preferences.WidgetScreenTarget
import de.mm20.launcher2.preferences.preferencesModule
import de.mm20.launcher2.preferences.ui.GestureSettings
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.profiles.profilesModule
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.search.searchModule
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.searchableModule
import de.mm20.launcher2.searchactions.searchActionsModule
import de.mm20.launcher2.services.favorites.FavoritesService
import de.mm20.launcher2.services.favorites.favoritesModule
import de.mm20.launcher2.services.tags.servicesTagsModule
import de.mm20.launcher2.services.widgets.widgetsServiceModule
import de.mm20.launcher2.themes.themesModule
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppWidgetConfig
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.FavoritesWidgetConfig
import de.mm20.launcher2.widgets.Widget
import de.mm20.launcher2.widgets.WidgetRepository
import de.mm20.launcher2.widgets.widgetsModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import java.io.File
import java.util.UUID
import kotlin.coroutines.CoroutineContext

class LauncherApplication : Application(), CoroutineScope, ImageLoaderFactory {

    override val coroutineContext: CoroutineContext = Dispatchers.Main + SupervisorJob()

    override fun onCreate() {
        super.onCreate()

        if (BuildConfig.BUILD_TYPE == "debug") initDebugMode()

        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.ERROR else Level.NONE)
            androidContext(this@LauncherApplication)
            modules(
                listOf(
                    applicationsModule,
                    appShortcutsModule,
                    baseModule,
                    calculatorModule,
                    badgesModule,
                    calendarModule,
                    contactsModule,
                    customAttrsModule,
                    databaseModule,
                    favoritesModule,
                    searchableModule,
                    filesModule,
                    globalActionsModule,
                    iconsModule,
                    musicModule,
                    notificationsModule,
                    permissionsModule,
                    preferencesModule,
                    searchModule,
                    searchActionsModule,
                    themesModule,
                    widgetsModule,
                    servicesTagsModule,
                    widgetsServiceModule,
                    backupModule,
                    profilesModule,
                    i18nDataModule,
                )
            )
        }

        runProfileHooksIfPresent()
    }

    private fun runProfileHooksIfPresent() {
        val extDir = getExternalFilesDir(null) ?: return
        val profileFile = File(extDir, "profile.json")
        val exportReq = File(extDir, "export-profile.request")
        if (!profileFile.exists() && !exportReq.exists()) return

        val widgetRepository: WidgetRepository by inject()
        val customAttributesRepository: CustomAttributesRepository by inject()
        val favoritesService: FavoritesService by inject()
        val uiSettings: UiSettings by inject()
        val gestureSettings: GestureSettings by inject()
        val searchableRepository: SavableSearchableRepository by inject()

        launch(Dispatchers.IO) {
            if (profileFile.exists()) {
                val result = reconcileProfile(
                    profileFile = profileFile,
                    widgetRepository = widgetRepository,
                    customAttributesRepository = customAttributesRepository,
                    favoritesService = favoritesService,
                    uiSettings = uiSettings,
                    gestureSettings = gestureSettings,
                    searchableRepository = searchableRepository,
                )
                File(extDir, "profile-result.json").writeText(result.toString(2))
            }
            if (exportReq.exists()) {
                val exported = exportLiveProfile(
                    widgetRepository = widgetRepository,
                    customAttributesRepository = customAttributesRepository,
                    favoritesService = favoritesService,
                    uiSettings = uiSettings,
                    gestureSettings = gestureSettings,
                )
                File(extDir, "profile-export.json").writeText(exported.toString(2))
                exportReq.delete()
            }
        }
    }

    private suspend fun reconcileProfile(
        profileFile: File,
        widgetRepository: WidgetRepository,
        customAttributesRepository: CustomAttributesRepository,
        favoritesService: FavoritesService,
        uiSettings: UiSettings,
        gestureSettings: GestureSettings,
        searchableRepository: SavableSearchableRepository,
    ): JSONObject {
        val resultObj = JSONObject()
        try {
            val spec = JSONObject(profileFile.readText())
            resultObj.put("schemaVersion", spec.optInt("schemaVersion", 1))
            resultObj.put("owner", spec.optString("owner", "unknown"))
            resultObj.put("device", spec.optString("device", "unknown"))

            val launcherApps = getSystemService<LauncherApps>()
            val userManager = getSystemService<UserManager>()
            val appWidgetManager = AppWidgetManager.getInstance(this@LauncherApplication)
            val host = AppWidgetHost(this@LauncherApplication, 44203)
            val profiles = launcherApps?.profiles ?: listOf(Process.myUserHandle())
            val myHandle = Process.myUserHandle()
            val workHandle = profiles.firstOrNull { it != myHandle } ?: myHandle
            val mySerial = userManager?.getSerialNumberForUser(myHandle) ?: 0L
            val workSerial = userManager?.getSerialNumberForUser(workHandle) ?: mySerial
            val deserializer = LauncherAppDeserializer(this@LauncherApplication)

            val mainApps = launcherApps?.getActivityList(null, myHandle).orEmpty().mapNotNull { info ->
                val serialized = JSONObject()
                    .put("package", info.componentName.packageName)
                    .put("activity", info.componentName.className)
                    .put("user", mySerial)
                    .toString()
                info.componentName.packageName to (deserializer.deserialize(serialized) ?: return@mapNotNull null)
            }
            val workApps = if (workHandle != myHandle) {
                launcherApps?.getActivityList(null, workHandle).orEmpty().mapNotNull { info ->
                    val serialized = JSONObject()
                        .put("package", info.componentName.packageName)
                        .put("activity", info.componentName.className)
                        .put("user", workSerial)
                        .toString()
                    info.componentName.packageName to (deserializer.deserialize(serialized) ?: return@mapNotNull null)
                }
            } else emptyList()

            // 1. Home screen settings & w1 AppsWidget (creates if missing so fresh installs work)
            val home = spec.optJSONObject("home")
            val hideEditButton = home?.optBoolean("hideEditButton", true) ?: true
            if (home != null) {
                if (home.has("widgetsOnHomeScreen")) {
                    uiSettings.setHomeScreenWidgets(home.getBoolean("widgetsOnHomeScreen"))
                }
                if (home.has("dockEnabled")) {
                    uiSettings.setDock(home.getBoolean("dockEnabled"))
                }
                if (home.has("dockRows")) {
                    uiSettings.setDockRows(home.getInt("dockRows"))
                }
                uiSettings.setWidgetEditButton(!hideEditButton)
                if (home.optBoolean("lightSystemBars", false)) {
                    uiSettings.setNavigationBarColor(SystemBarColors.Light)
                    uiSettings.setStatusBarColor(SystemBarColors.Light)
                }
                val appsWidgetSpec = home.optJSONObject("appsWidget")
                if (appsWidgetSpec != null && appsWidgetSpec.optBoolean("enabled", true)) {
                    val tagOrderArr = appsWidgetSpec.optJSONArray("tagOrder")
                    val tagOrder = buildList {
                        if (tagOrderArr != null) {
                            for (i in 0 until tagOrderArr.length()) add(tagOrderArr.getString(i))
                        }
                    }
                    val w1Id = WidgetScreenTarget.Widgets1.id
                    val currentW1 = widgetRepository.get(w1Id).first()
                    val existingAppsWidget = currentW1.filterIsInstance<AppsWidget>().firstOrNull()
                    val desiredConfig = FavoritesWidgetConfig(
                        customTags = appsWidgetSpec.optBoolean("customTags", tagOrder.isNotEmpty()),
                        editButton = !hideEditButton,
                        tagsMultiline = appsWidgetSpec.optBoolean("tagsMultiline", true),
                        compactTags = appsWidgetSpec.optBoolean("compactTags", false),
                        tagList = tagOrder,
                        skipRows = appsWidgetSpec.optInt("skipRows", 0),
                    )
                    val updatedW1 = if (existingAppsWidget != null) {
                        currentW1.map { w ->
                            if (w is AppsWidget && w.id == existingAppsWidget.id) w.copy(config = desiredConfig) else w
                        }
                    } else {
                        currentW1 + AppsWidget(
                            id = UUID.fromString("00000000-0000-0000-0000-000000000101"),
                            config = desiredConfig,
                        )
                    }
                    widgetRepository.set(updatedW1, w1Id)
                    resultObj.put("w1Widgets", updatedW1.size)
                }
            }

            // 2. Pages (headers + widgets for widgets2, widgets3, widgets4)
            val pagesObj = spec.optJSONObject("pages")
            val headerPrefs = getSharedPreferences("bifrost_page_headers", Context.MODE_PRIVATE)
            val headerEditor = headerPrefs.edit()
            val pageTargets = mapOf(
                "widgets2" to WidgetScreenTarget.Widgets2,
                "widgets3" to WidgetScreenTarget.Widgets3,
                "widgets4" to WidgetScreenTarget.Widgets4,
            )
            val availableHostIds = host.appWidgetIds.toMutableList()
            val activeWidgetIds = mutableSetOf<Int>()
            val pagesResult = JSONObject()

            if (pagesObj != null) {
                for ((pageKey, target) in pageTargets) {
                    val pageSpec = pagesObj.optJSONObject(pageKey)
                    if (pageSpec == null) {
                        headerEditor.remove("${pageKey}_title")
                            .remove("${pageKey}_subtitle")
                            .remove("${pageKey}_openAppPackage")
                        continue
                    }
                    headerEditor.putString("${pageKey}_title", pageSpec.optString("title", ""))
                    headerEditor.putString("${pageKey}_subtitle", pageSpec.optString("subtitle", ""))
                    headerEditor.putString("${pageKey}_openAppPackage", pageSpec.optString("openAppPackage", ""))

                    val widgetsArr = pageSpec.optJSONArray("widgets")
                    if (widgetsArr != null) {
                        val pageWidgets = mutableListOf<Widget>()
                        val pageWidgetsDbg = JSONArray()
                        for (i in 0 until widgetsArr.length()) {
                            val item = widgetsArr.getJSONObject(i)
                            val pkg = item.getString("pkg")
                            val cls = item.getString("cls")
                            val isWork = item.optBoolean("isWork", false)
                            val targetProfile = if (isWork) workHandle else myHandle
                            val component = ComponentName(pkg, cls)
                            val entityId = UUID.fromString(item.optString("id", UUID.randomUUID().toString()))
                            val height = item.optInt("height", 280)
                            val borderless = item.optBoolean("borderless", false)
                            val background = item.optBoolean("background", true)
                            val themeColors = item.optBoolean("themeColors", true)

                            var matchedId = availableHostIds.firstOrNull { id ->
                                val info = appWidgetManager.getAppWidgetInfo(id)
                                info != null && info.profile == targetProfile && info.provider == component
                            }
                            var bound = matchedId != null
                            if (matchedId == null) {
                                val newId = host.allocateAppWidgetId()
                                bound = appWidgetManager.bindAppWidgetIdIfAllowed(newId, targetProfile, component, null)
                                matchedId = newId
                            } else {
                                availableHostIds.remove(matchedId)
                            }
                            activeWidgetIds.add(matchedId)
                            pageWidgets.add(
                                AppWidget(
                                    id = entityId,
                                    config = AppWidgetConfig(
                                        widgetId = matchedId,
                                        height = height,
                                        borderless = borderless,
                                        background = background,
                                        themeColors = themeColors,
                                    ),
                                )
                            )
                            pageWidgetsDbg.put(
                                JSONObject()
                                    .put("id", entityId.toString())
                                    .put("widgetId", matchedId)
                                    .put("pkg", pkg)
                                    .put("cls", cls)
                                    .put("isWork", isWork)
                                    .put("bound", bound)
                            )
                        }
                        widgetRepository.set(pageWidgets, target.id)
                        pagesResult.put(pageKey, pageWidgetsDbg)
                    }
                }
                headerEditor.apply()

                val deallocated = JSONArray()
                for (id in host.appWidgetIds) {
                    if (id !in activeWidgetIds) {
                        runCatching {
                            host.deleteAppWidgetId(id)
                            deallocated.put(id)
                        }
                    }
                }
                resultObj.put("pages", pagesResult)
                resultObj.put("deallocatedWidgetIds", deallocated)
            }

            // 3. Dock
            val dockArr = spec.optJSONArray("dock")
            if (dockArr != null) {
                val dockItems = mutableListOf<SavableSearchable>()
                for (idx in 0 until dockArr.length()) {
                    val pkg = dockArr.getString(idx)
                    val found = mainApps.firstOrNull { it.first == pkg }?.second
                        ?: workApps.firstOrNull { it.first == pkg }?.second
                    if (found != null) dockItems.add(found)
                }
                favoritesService.updateFavorites(
                    manuallySorted = dockItems,
                    automaticallySorted = emptyList(),
                )
                resultObj.put("dockUpdated", dockItems.size)
            }

            // 4. Collections (tags)
            val collectionsObj = spec.optJSONObject("collections")
            if (collectionsObj != null) {
                val colSummary = JSONObject()
                val keys = collectionsObj.keys()
                while (keys.hasNext()) {
                    val tagName = keys.next()
                    val colSpec = collectionsObj.getJSONObject(tagName)
                    val preferWork = colSpec.optBoolean("workProfile", false)
                    val pkgsArr = colSpec.optJSONArray("apps") ?: JSONArray()
                    val pkgSet = mutableSetOf<String>()
                    for (j in 0 until pkgsArr.length()) pkgSet.add(pkgsArr.getString(j))

                    val matched = if (preferWork && workApps.isNotEmpty()) {
                        val workMatched = workApps.filter { it.first in pkgSet }
                        val workPkgs = workMatched.map { it.first }.toSet()
                        val personalExtras = mainApps.filter { it.first in pkgSet && it.first !in workPkgs }
                        (workMatched + personalExtras).map { it.second }
                    } else {
                        mainApps.filter { it.first in pkgSet }.map { it.second }
                    }
                    customAttributesRepository.setItemsForTag(tagName, matched).join()
                    colSummary.put(tagName, matched.size)
                }
                resultObj.put("collectionsUpdated", colSummary)
            }

            // 5. Gestures
            val gesturesObj = spec.optJSONObject("gestures")
            if (gesturesObj != null) {
                fun parseGestureAction(raw: String): GestureAction {
                    val trimmed = raw.trim()
                    if (trimmed.startsWith("launch:", ignoreCase = true)) {
                        val pkg = trimmed.substringAfter(":").trim()
                        val app = mainApps.firstOrNull { it.first == pkg }?.second
                            ?: workApps.firstOrNull { it.first == pkg }?.second
                        if (app != null) {
                            searchableRepository.upsert(app)
                            return GestureAction.Launch(app.key)
                        }
                    }
                    return when (trimmed.lowercase()) {
                        "search" -> GestureAction.Search
                        "widgets2" -> GestureAction.Widgets(WidgetScreenTarget.Widgets2)
                        "widgets3" -> GestureAction.Widgets(WidgetScreenTarget.Widgets3)
                        "widgets4" -> GestureAction.Widgets(WidgetScreenTarget.Widgets4)
                        else -> GestureAction.NoAction
                    }
                }
                val gResult = JSONObject()
                if (gesturesObj.has("swipeUp")) {
                    val raw = gesturesObj.getString("swipeUp")
                    gestureSettings.setSwipeUp(parseGestureAction(raw))
                    gResult.put("swipeUp", raw)
                }
                if (gesturesObj.has("swipeDown")) {
                    val raw = gesturesObj.getString("swipeDown")
                    gestureSettings.setSwipeDown(parseGestureAction(raw))
                    gResult.put("swipeDown", raw)
                }
                if (gesturesObj.has("swipeLeft")) {
                    val raw = gesturesObj.getString("swipeLeft")
                    gestureSettings.setSwipeLeft(parseGestureAction(raw))
                    gResult.put("swipeLeft", raw)
                }
                if (gesturesObj.has("swipeRight")) {
                    val raw = gesturesObj.getString("swipeRight")
                    gestureSettings.setSwipeRight(parseGestureAction(raw))
                    gResult.put("swipeRight", raw)
                }
                resultObj.put("gesturesUpdated", gResult)
            }

            profileFile.delete()
            resultObj.put("ok", true)
        } catch (e: Exception) {
            resultObj.put("ok", false)
            resultObj.put("error", e.toString())
        }
        return resultObj
    }

    private suspend fun exportLiveProfile(
        widgetRepository: WidgetRepository,
        customAttributesRepository: CustomAttributesRepository,
        favoritesService: FavoritesService,
        uiSettings: UiSettings,
        gestureSettings: GestureSettings,
    ): JSONObject {
        val out = JSONObject()
        try {
            val dock = favoritesService.getFavorites(minPinnedLevel = PinnedLevel.ManuallySorted).first()
            val dockArr = JSONArray()
            for (item in dock) {
                val pkg = (item as? SearchApplication)?.componentName?.packageName ?: item.key
                dockArr.put(pkg)
            }
            out.put("dock", dockArr)

            val collections = JSONObject()
            val tags = customAttributesRepository.getAllTags().first().sorted()
            for (tag in tags) {
                val items = customAttributesRepository.getItemsForTag(tag).first()
                val arr = JSONArray()
                for (item in items) {
                    val pkg = (item as? SearchApplication)?.componentName?.packageName ?: item.key
                    arr.put(pkg)
                }
                collections.put(tag, arr)
            }
            out.put("collections", collections)

            fun formatGesture(action: GestureAction): String = when (action) {
                is GestureAction.Search -> "search"
                is GestureAction.Widgets -> action.target.name.lowercase()
                is GestureAction.Launch -> "launch:${action.key}"
                else -> action.javaClass.simpleName.lowercase()
            }
            out.put(
                "gestures",
                JSONObject()
                    .put("swipeUp", formatGesture(gestureSettings.swipeUp.first()))
                    .put("swipeDown", formatGesture(gestureSettings.swipeDown.first()))
                    .put("swipeLeft", formatGesture(gestureSettings.swipeLeft.first()))
                    .put("swipeRight", formatGesture(gestureSettings.swipeRight.first()))
            )

            out.put("widgetsOnHomeScreen", uiSettings.homeScreenWidgets.first())
            out.put("w1Count", widgetRepository.get(WidgetScreenTarget.Widgets1.id).first().size)
            out.put("w2Count", widgetRepository.get(WidgetScreenTarget.Widgets2.id).first().size)
            out.put("w3Count", widgetRepository.get(WidgetScreenTarget.Widgets3.id).first().size)
            out.put("w4Count", widgetRepository.get(WidgetScreenTarget.Widgets4.id).first().size)
            out.put("ok", true)
        } catch (e: Exception) {
            out.put("ok", false)
            out.put("error", e.toString())
        }
        return out
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching { getKoin().getOrNull<IconService>()?.trimMemory(level) }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(applicationContext)
            .memoryCache {
                MemoryCache.Builder(applicationContext)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(applicationContext.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(32L * 1024 * 1024)
                    .build()
            }
            .components {
                add(SvgDecoder.Factory())
            }
            .crossfade(200)
            .build()
    }
}
