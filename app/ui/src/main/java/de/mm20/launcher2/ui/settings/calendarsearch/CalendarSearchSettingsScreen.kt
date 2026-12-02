package de.mm20.launcher2.ui.settings.calendarsearch

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.PreferenceWithSwitch
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.serialization.Serializable

@Serializable
data object CalendarSearchSettingsRoute: NavKey

@Composable
fun CalendarSearchSettingsScreen() {
    val viewModel: CalendarSearchSettingsScreenVM = viewModel()
    val context = LocalContext.current
    val backStack = LocalBackStack.current

    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsStateWithLifecycle(null)
    val hasTasksPermission by viewModel.hasTasksPermission.collectAsStateWithLifecycle(null)
    val isTasksAppInstalled by viewModel.isTasksAppInstalled.collectAsStateWithLifecycle(false)
    val enabledProviders by viewModel.enabledProviders.collectAsStateWithLifecycle(emptySet())

    PreferenceScreen(title = stringResource(R.string.preference_search_calendar)) {
        item {
            PreferenceCategory {
                GuardedPreference(
                    locked = hasCalendarPermission == false,
                    onUnlock = {
                        viewModel.requestCalendarPermission(context as AppCompatActivity)
                    },
                    description = stringResource(R.string.missing_permission_calendar_search_settings),
                ) {
                    PreferenceWithSwitch(
                        title = stringResource(R.string.preference_search_calendar),
                        summary = stringResource(R.string.preference_search_local_calendar_summary),
                        switchValue = enabledProviders.contains("local") && hasCalendarPermission == true,
                        onSwitchChanged = {
                            viewModel.setProviderEnabled("local", it)
                        },
                        enabled = hasCalendarPermission == true,
                        onClick = {
                            backStack.add(CalendarProviderSettingsRoute(providerId = "local"))
                        }
                    )
                }
                if (isTasksAppInstalled) {
                    GuardedPreference(
                        locked = hasTasksPermission == false,
                        onUnlock = {
                            viewModel.requestTasksPermission(context as AppCompatActivity)
                        },
                        description = stringResource(R.string.missing_permission_tasks_search_settings),
                    ) {
                        PreferenceWithSwitch(
                            title = stringResource(R.string.preference_search_tasks),
                            summary = stringResource(R.string.preference_search_tasks_summary),
                            switchValue = enabledProviders.contains("tasks.org") && hasTasksPermission == true,
                            onSwitchChanged = {
                                viewModel.setProviderEnabled("tasks.org", it)
                            },
                            enabled = hasTasksPermission == true,
                            onClick = {
                                backStack.add(CalendarProviderSettingsRoute(providerId = "tasks.org"))
                            }
                        )
                    }
                }
            }
        }
    }
}
