package com.lhacenmed.sona.prompts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.datastore.TipSettings
import com.lhacenmed.sona.core.datastore.UpdateSettings
import com.lhacenmed.sona.core.designsystem.component.tip.TipCoach
import com.lhacenmed.sona.core.navigation.AppPrompts
import com.lhacenmed.sona.feature.feedback.CrashReportPrompt
import com.lhacenmed.sona.feature.feedback.CrashReports
import com.lhacenmed.sona.feature.update.ui.UpdateGate
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The prompts every activity raises: an update found, while its prompt is turned on, the offer to report a crash, and the
 * tips - which wait for the others, as they wait for anything else over the window.
 */
class SonaAppPrompts @Inject constructor(
    private val updateSettings: UpdateSettings,
    private val crashReports: CrashReports,
    private val tipSettings: TipSettings,
    @ApplicationScope private val scope: CoroutineScope,
) : AppPrompts {

    @Composable
    override fun Content() {
        val isUpdateAutoPromptEnabled by remember { updateSettings.autoPrompt.flow }
            .collectAsStateWithLifecycle(updateSettings.autoPrompt.value)
        UpdateGate(isAutoPromptEnabled = isUpdateAutoPromptEnabled)
        CrashReportPrompt(crashReports)
        val areTipsOn by remember { tipSettings.isOn.flow }.collectAsStateWithLifecycle(tipSettings.isOn.value)
        val seenTips by remember { tipSettings.seen.flow }.collectAsStateWithLifecycle(tipSettings.seen.value)
        TipCoach(isOn = areTipsOn, seen = seenTips, onSeen = { tip -> scope.launch { tipSettings.markSeen(tip.name) } })
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppPromptsModule {
    @Binds
    abstract fun bindAppPrompts(prompts: SonaAppPrompts): AppPrompts
}
