package de.mm20.launcher2.ui.settings.buildinfo

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.flowOf
import org.koin.core.component.KoinComponent

class BuildInfoSettingsScreenVM : ViewModel(), KoinComponent {
    val buildFeatures = flowOf<Map<String, Boolean>>(emptyMap())
}
