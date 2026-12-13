package de.mm20.launcher2

import android.app.Application
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Process
import android.os.UserManager
import androidx.core.content.getSystemService
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import de.mm20.launcher2.applications.LauncherAppDeserializer
import de.mm20.launcher2.applications.applicationsModule
import de.mm20.launcher2.appshortcuts.appShortcutsModule
import de.mm20.launcher2.backup.BackupManager
import de.mm20.launcher2.backup.backupModule
import de.mm20.launcher2.data.customattrs.CustomAttributesRepository
import de.mm20.launcher2.preferences.GestureAction
import de.mm20.launcher2.preferences.SystemBarColors
import de.mm20.launcher2.preferences.WidgetScreenTarget
import de.mm20.launcher2.preferences.ui.GestureSettings
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.services.favorites.FavoritesService
import de.mm20.launcher2.widgets.AppWidget
import de.mm20.launcher2.widgets.AppWidgetConfig
import de.mm20.launcher2.widgets.AppsWidget
import de.mm20.launcher2.widgets.CalendarWidget
import de.mm20.launcher2.widgets.WidgetRepository
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.koin.android.ext.android.inject
import java.io.File
import java.util.UUID
import de.mm20.launcher2.badges.badgesModule
import de.mm20.launcher2.calculator.calculatorModule
import de.mm20.launcher2.calendar.calendarModule
import de.mm20.launcher2.contacts.contactsModule
import de.mm20.launcher2.data.customattrs.customAttrsModule
import de.mm20.launcher2.data.i18nDataModule
import de.mm20.launcher2.searchable.searchableModule
import de.mm20.launcher2.files.filesModule
import de.mm20.launcher2.icons.IconService
import de.mm20.launcher2.icons.iconsModule
import de.mm20.launcher2.music.musicModule
import de.mm20.launcher2.search.searchModule
import de.mm20.launcher2.widgets.widgetsModule
import de.mm20.launcher2.database.databaseModule
import de.mm20.launcher2.debug.initDebugMode
import de.mm20.launcher2.globalactions.globalActionsModule
import de.mm20.launcher2.notifications.notificationsModule
import de.mm20.launcher2.permissions.permissionsModule
import de.mm20.launcher2.preferences.preferencesModule
import de.mm20.launcher2.profiles.profilesModule
import de.mm20.launcher2.searchactions.searchActionsModule
import de.mm20.launcher2.services.favorites.favoritesModule
import de.mm20.launcher2.services.tags.servicesTagsModule
import de.mm20.launcher2.services.widgets.widgetsServiceModule
import de.mm20.launcher2.themes.themesModule
import kotlinx.coroutines.*
import org.koin.android.ext.android.getKoin
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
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

        runAutoProvisionIfPresent()
    }

    private fun runAutoProvisionIfPresent() {
        val extDir = getExternalFilesDir(null) ?: return
        val layoutZip = File(extDir, "thor-layout.zip")
        val widgetsJson = File(extDir, "provision-widgets.json")
        val fixUxJson = File(extDir, "fix-ux.json")

        val backupManager: BackupManager by inject()
        val widgetRepository: WidgetRepository by inject()
        val customAttributesRepository: CustomAttributesRepository by inject()
        val favoritesService: FavoritesService by inject()
        val uiSettings: UiSettings by inject()
        val gestureSettings: GestureSettings by inject()
        val searchableRepository: SavableSearchableRepository by inject()
        launch(Dispatchers.IO) {
            try {
                val allCategoryTags = listOf("Daily", "Microsoft", "Commute", "Entertainment", "Sports", "Personal")
                val w1Id = UUID.fromString("00000000-0000-0000-0000-000000000001")
                val currentW1 = widgetRepository.get(w1Id).first()
                if (currentW1.any { it is AppsWidget && (it.config.tagList != allCategoryTags || !it.config.customTags || !it.config.tagsMultiline) }) {
                    val updatedW1 = currentW1.map { w ->
                        if (w is AppsWidget) {
                            w.copy(
                                config = w.config.copy(
                                    customTags = true,
                                    tagList = allCategoryTags,
                                    tagsMultiline = true
                                )
                            )
                        } else w
                    }
                    widgetRepository.set(updatedW1, w1Id)
                }
                val currentPinnedTags = favoritesService.getFavorites(
                    includeTypes = listOf("tag"),
                    minPinnedLevel = de.mm20.launcher2.searchable.PinnedLevel.AutomaticallySorted
                ).first()
                if (currentPinnedTags.isNotEmpty()) {
                    for (t in currentPinnedTags) {
                        favoritesService.unpinItem(t)
                    }
                }
            } catch (_: Exception) {}

            if (!layoutZip.exists() && !widgetsJson.exists() && !fixUxJson.exists()) return@launch
            val resultObj = JSONObject()
            try {
                if (layoutZip.exists()) {
                    backupManager.restore(Uri.fromFile(layoutZip))
                    layoutZip.delete()
                    resultObj.put("layoutRestored", true)
                }
                if (fixUxJson.exists()) {
                    val spec = JSONObject(fixUxJson.readText())
                    val launcherApps = getSystemService<LauncherApps>()
                    val appWidgetManager = AppWidgetManager.getInstance(this@LauncherApplication)
                    val host = AppWidgetHost(this@LauncherApplication, 44203)
                    val profiles = launcherApps?.profiles ?: listOf(Process.myUserHandle())
                    val myHandle = Process.myUserHandle()
                    val workHandle = profiles.firstOrNull { it != myHandle } ?: myHandle

                    // 1. Split Left Side (Widgets2 = Calendars) and Right Side (Widgets3 = Emails), and disable Swipe Up
                    // Left (Widgets2): Personal Calendar -> Work Calendar (fitted to screen)
                    // Right (Widgets3): Work Email -> Personal Email (fitted to screen)
                    val allCategoryTags = listOf("Daily", "Microsoft", "Commute", "Entertainment", "Sports", "Personal")
                    val w1Id = UUID.fromString("00000000-0000-0000-0000-000000000001")
                    val currentW1 = widgetRepository.get(w1Id).first()
                    if (currentW1.isNotEmpty()) {
                        val updatedW1 = currentW1.map { w ->
                            if (w is AppsWidget) {
                                w.copy(
                                    config = w.config.copy(
                                        tagList = allCategoryTags,
                                        tagsMultiline = true
                                    )
                                )
                            } else w
                        }
                        widgetRepository.set(updatedW1, w1Id)
                    }

                    val w2Id = UUID.fromString("00000000-0000-0000-0000-000000000002")
                    val w3Id = UUID.fromString("00000000-0000-0000-0000-000000000003")
                    val allSecondaryWidgets = (widgetRepository.get(w2Id).first() + widgetRepository.get(w3Id).first())
                        .distinctBy { it.id }
                        .filter { it !is AppsWidget }

                    fun isCalendarItem(w: de.mm20.launcher2.widgets.Widget): Boolean {
                        return when (w) {
                            is CalendarWidget -> true
                            is AppWidget -> {
                                val info = appWidgetManager.getAppWidgetInfo(w.config.widgetId)
                                val cls = info?.provider?.className.orEmpty()
                                cls.contains("Agenda", ignoreCase = true)
                            }
                            else -> false
                        }
                    }

                    fun isInboxItem(w: de.mm20.launcher2.widgets.Widget): Boolean {
                        return when (w) {
                            is AppWidget -> {
                                val info = appWidgetManager.getAppWidgetInfo(w.config.widgetId)
                                val cls = info?.provider?.className.orEmpty()
                                cls.contains("Inbox", ignoreCase = true)
                            }
                            else -> false
                        }
                    }

                    val calendarHeight = spec.optInt("workCalendarHeight", 350)
                    val inboxHeight = spec.optInt("inboxHeight", 270)

                    val hasOutlookCalendars = allSecondaryWidgets.any { w ->
                        w is AppWidget && isCalendarItem(w)
                    }
                    val orderedW2 = allSecondaryWidgets
                        .filter { w ->
                            if (hasOutlookCalendars && w is CalendarWidget) false else isCalendarItem(w)
                        }
                        .sortedBy { w ->
                            when (w) {
                                is CalendarWidget -> 0
                                is AppWidget -> {
                                    val info = appWidgetManager.getAppWidgetInfo(w.config.widgetId)
                                    val isWork = info?.profile != null && info.profile != myHandle
                                    if (!isWork) 0 else 1
                                }
                                else -> 2
                            }
                        }
                        .map { w ->
                            if (w is AppWidget) w.copy(config = w.config.copy(height = calendarHeight)) else w
                        }

                    val orderedW3 = allSecondaryWidgets
                        .filter { isInboxItem(it) }
                        .sortedBy { w ->
                            if (w is AppWidget) {
                                val info = appWidgetManager.getAppWidgetInfo(w.config.widgetId)
                                val isWork = info?.profile != null && info.profile != myHandle
                                if (isWork) 0 else 1
                            } else 2
                        }
                        .map { w ->
                            if (w is AppWidget) w.copy(config = w.config.copy(height = inboxHeight)) else w
                        }

                    fun debugWidgets(list: List<de.mm20.launcher2.widgets.Widget>): JSONArray {
                        val arr = JSONArray()
                        for ((idx, w) in list.withIndex()) {
                            val itemDbg = JSONObject().put("id", w.id.toString()).put("pos", idx)
                            if (w is AppWidget) {
                                val info = appWidgetManager.getAppWidgetInfo(w.config.widgetId)
                                itemDbg.put("widgetId", w.config.widgetId)
                                itemDbg.put("height", w.config.height)
                                itemDbg.put("cls", info?.provider?.className ?: "null")
                                itemDbg.put("profile", info?.profile?.toString() ?: "null")
                            } else {
                                itemDbg.put("type", w.javaClass.simpleName)
                            }
                            arr.put(itemDbg)
                        }
                        return arr
                    }

                    val w4Id = UUID.fromString("00000000-0000-0000-0000-000000000004")
                    val existingW4 = widgetRepository.get(parent = w4Id).first()
                    widgetRepository.set(orderedW2, w2Id)
                    widgetRepository.set(orderedW3, w3Id)
                    resultObj.put("w2Calendars", debugWidgets(orderedW2))
                    resultObj.put("w3Inboxes", debugWidgets(orderedW3))
                    resultObj.put("w4HomeAssistant", debugWidgets(existingW4))

                    val activeWidgetIds = (orderedW2 + orderedW3 + existingW4).filterIsInstance<AppWidget>().map { it.config.widgetId }.toSet()
                    val deallocated = JSONArray()
                    for (id in host.appWidgetIds) {
                        if (id !in activeWidgetIds) {
                            try {
                                host.deleteAppWidgetId(id)
                                deallocated.put(id)
                            } catch (_: Exception) {}
                        }
                    }
                    // 2. Resolve installed apps first so gestures can target launch:<package>
                    val userManager = getSystemService<UserManager>()
                    val deserializer = LauncherAppDeserializer(this@LauncherApplication)
                    val mySerial = userManager?.getSerialNumberForUser(myHandle) ?: 0L
                    val workSerial = userManager?.getSerialNumberForUser(workHandle) ?: mySerial

                    val mainApps = launcherApps?.getActivityList(null, myHandle).orEmpty().mapNotNull { info ->
                        val s = JSONObject().put("package", info.componentName.packageName)
                            .put("activity", info.componentName.className)
                            .put("user", mySerial).toString()
                        info.componentName.packageName to (deserializer.deserialize(s) ?: return@mapNotNull null)
                    }
                    val workApps = launcherApps?.getActivityList(null, workHandle).orEmpty().mapNotNull { info ->
                        val s = JSONObject().put("package", info.componentName.packageName)
                            .put("activity", info.componentName.className)
                            .put("user", workSerial).toString()
                        info.componentName.packageName to (deserializer.deserialize(s) ?: return@mapNotNull null)
                    }

                    gestureSettings.setSwipeRight(GestureAction.Widgets(WidgetScreenTarget.Widgets2))
                    gestureSettings.setSwipeLeft(GestureAction.Widgets(WidgetScreenTarget.Widgets3))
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
                    gestureSettings.setSwipeUp(parseGestureAction(spec.optString("swipeUp", "launch:io.homeassistant.companion.android")))
                    gestureSettings.setSwipeDown(parseGestureAction(spec.optString("swipeDown", "search")))
                    resultObj.put("deallocatedWidgetIds", deallocated)

                    if (spec.optBoolean("hideEditButton", true)) {
                        uiSettings.setWidgetEditButton(false)
                        uiSettings.setNavigationBarColor(SystemBarColors.Light)
                        uiSettings.setStatusBarColor(SystemBarColors.Light)
                    }

                    val dockArr = spec.optJSONArray("dock")
                    if (dockArr != null) {
                        val dockItems = mutableListOf<SavableSearchable>()
                        for (idx in 0 until dockArr.length()) {
                            val pkg = dockArr.getString(idx)
                            val found = mainApps.firstOrNull { it.first == pkg }?.second
                            if (found != null) dockItems.add(found)
                        }
                        if (dockItems.isNotEmpty()) {
                            favoritesService.updateFavorites(
                                manuallySorted = dockItems,
                                automaticallySorted = emptyList()
                            )
                            resultObj.put("dockUpdated", dockItems.size)
                        }
                    }

                    val tagsObj = spec.optJSONObject("tags")
                    if (tagsObj != null) {
                        val tagSummary = JSONObject()
                        val keys = tagsObj.keys()
                        while (keys.hasNext()) {
                            val tagName = keys.next()
                            val pkgArray = tagsObj.getJSONArray(tagName)
                            val pkgSet = mutableSetOf<String>()
                            for (idx in 0 until pkgArray.length()) pkgSet.add(pkgArray.getString(idx))
                            val matched = if (tagName == "Microsoft") {
                                val workMatched = workApps.filter { it.first in pkgSet }
                                val workPkgs = workMatched.map { it.first }.toSet()
                                val personalExtras = mainApps.filter { it.first in pkgSet && it.first !in workPkgs }
                                (workMatched + personalExtras).map { it.second }
                            } else {
                                mainApps.filter { it.first in pkgSet }.map { it.second }
                            }
                            customAttributesRepository.setItemsForTag(tagName, matched).join()
                            tagSummary.put(tagName, matched.size)
                        }
                        resultObj.put("tagsUpdated", tagSummary)
                    }

                    // 3. Optionally launch Work Profile Teams to register push notifications
                    if (spec.optBoolean("launchWorkTeams", false)) {
                        val workTeams = launcherApps?.getActivityList("com.microsoft.teams", workHandle)?.firstOrNull()
                        if (workTeams != null) {
                            withContext(Dispatchers.Main) {
                                launcherApps.startMainActivity(workTeams.componentName, workHandle, null, null)
                            }
                            resultObj.put("workTeamsLaunched", workTeams.componentName.flattenToShortString())
                        }
                    }
                    fixUxJson.delete()
                }
                if (widgetsJson.exists()) {
                    val specArray = JSONArray(widgetsJson.readText())
                    val appWidgetManager = AppWidgetManager.getInstance(this@LauncherApplication)
                    val host = AppWidgetHost(this@LauncherApplication, 44203)
                    val launcherApps = getSystemService<LauncherApps>()
                    val profiles = launcherApps?.profiles ?: listOf(Process.myUserHandle())
                    val myHandle = Process.myUserHandle()
                    val workHandle = profiles.firstOrNull { it != myHandle } ?: myHandle

                    val existingIds = host.appWidgetIds.toMutableList()
                    val boundResults = JSONArray()

                    for (i in 0 until specArray.length()) {
                        val item = specArray.getJSONObject(i)
                        val isWork = item.optBoolean("isWork", false)
                        val pkg = item.getString("pkg")
                        val cls = item.getString("cls")
                        val parentId = UUID.fromString(item.getString("parentId"))
                        val position = item.getInt("position")
                        val height = item.optInt("height", 280)
                        val entityId = UUID.fromString(item.optString("id", UUID.randomUUID().toString()))
                        val targetProfile = if (isWork) workHandle else myHandle
                        val component = ComponentName(pkg, cls)

                        var matchedWidgetId: Int? = existingIds.firstOrNull { id ->
                            val info = appWidgetManager.getAppWidgetInfo(id)
                            info != null && info.profile == targetProfile && info.provider == component
                        }
                        var bound = matchedWidgetId != null
                        if (matchedWidgetId == null) {
                            val newId = host.allocateAppWidgetId()
                            bound = appWidgetManager.bindAppWidgetIdIfAllowed(newId, targetProfile, component, null)
                            matchedWidgetId = newId
                        } else {
                            existingIds.remove(matchedWidgetId)
                        }

                        val info = appWidgetManager.getAppWidgetInfo(matchedWidgetId)
                        val borderless = item.optBoolean("borderless", false)
                        val background = item.optBoolean("background", true)
                        val themeColors = item.optBoolean("themeColors", true)
                        val appWidget = AppWidget(
                            id = entityId,
                            config = AppWidgetConfig(
                                widgetId = matchedWidgetId,
                                height = height,
                                borderless = borderless,
                                background = background,
                                themeColors = themeColors,
                            ),
                        )
                        widgetRepository.create(appWidget, position, parentId)

                        val texts = JSONArray()
                        try {
                            withContext(Dispatchers.Main) {
                                val hv = host.createView(this@LauncherApplication, matchedWidgetId, info)
                                fun collect(v: android.view.View) {
                                    if (v is android.widget.TextView && !v.text.isNullOrBlank()) {
                                        texts.put(v.text.toString())
                                    }
                                    if (v is android.view.ViewGroup) {
                                        for (c in 0 until v.childCount) collect(v.getChildAt(c))
                                    }
                                }
                                collect(hv)
                            }
                        } catch (_: Exception) {}

                        boundResults.put(
                            JSONObject()
                                .put("id", entityId.toString())
                                .put("widgetId", matchedWidgetId)
                                .put("isWork", isWork)
                                .put("pkg", pkg)
                                .put("cls", cls)
                                .put("bound", bound)
                                .put("configure", info?.configure?.flattenToShortString() ?: "")
                                .put("texts", texts)
                        )
                    }
                    widgetsJson.delete()
                    resultObj.put("widgets", boundResults)
                }
                resultObj.put("ok", true)
            } catch (e: Exception) {
                resultObj.put("ok", false)
                resultObj.put("error", e.toString())
            }
            File(extDir, "provision-result.json").writeText(resultObj.toString(2))
        }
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