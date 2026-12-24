package com.lhacenmed.sona.prompts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.datastore.TipSettings
import com.lhacenmed.sona.core.datastore.UpdateSettings
import com.lhacenmed.sona.core.designsystem.component.tip.TipCoach
import com.lhacenmed.sona.feature.feedback.CrashReportPrompt
import com.lhacenmed.sona.feature.feedback.CrashReports
import com.lhacenmed.sona.feature.update.UpdateRegistry
import com.lhacenmed.sona.feature.update.ui.UpdateGate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The prompts raised over every screen: an update found, while its prompt is turned on, the offer to report a crash, the
 * thanks given once after an update, and the tips - which wait for the others, as they wait for anything else over the window.
 */
class SonaAppPrompts @Inject constructor(
    private val updateSettings: UpdateSettings,
    private val crashReports: CrashReports,
    private val tipSettings: TipSettings,
    @ApplicationScope private val scope: CoroutineScope,
) {

    @Composable
    fun Content() {
        val isUpdateAutoPromptEnabled by remember { updateSettings.autoPrompt.flow }
            .collectAsStateWithLifecycle(updateSettings.autoPrompt.value)
        UpdateGate(isAutoPromptEnabled = isUpdateAutoPromptEnabled)
        CrashReportPrompt(crashReports)
        val update by UpdateRegistry.available.collectAsStateWithLifecycle()
        val crash by crashReports.pendingCrash.collectAsStateWithLifecycle()
        // Sona having crashed, no thanks is given all session: it would follow the report as if nothing had happened.
        var hasCrashed by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(crash) { if (crash != null) hasCrashed = true }
        ThanksPrompt(updateSettings, isHeldBack = update != null || hasCrashed)
    }

    /** The window's tips - see `WindowTips`. */
    @Composable
    fun Tips() {
        val areTipsOn by remember { tipSettings.isOn.flow }.collectAsStateWithLifecycle(tipSettings.isOn.value)
        val seenTips by remember { tipSettings.seen.flow }.collectAsStateWithLifecycle(tipSettings.seen.value)
        TipCoach(isOn = areTipsOn, seen = seenTips, onSeen = { tip -> scope.launch { tipSettings.markSeen(tip.name) } })
    }
}
