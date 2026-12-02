package com.lhacenmed.sona.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.lhacenmed.sona.core.common.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

private val TIPS_ON = booleanPreferencesKey("tips_on")
private val SEEN_TIPS = stringSetPreferencesKey("seen_tips")

/** The tips the app shows on what people might miss: whether it shows them at all, and which are done with. */
@Singleton
class TipSettings @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val dataStore = context.tipDataStore
    private val cache = PreferencesCache(dataStore, scope)

    internal suspend fun awaitLoaded() = cache.awaitLoaded()

    /** Whether tips are shown: on until turned off. */
    val isOn: Setting<Boolean> = cache.setting { it[TIPS_ON] ?: true }

    suspend fun setOn(on: Boolean) {
        dataStore.edit { it[TIPS_ON] = on }
    }

    /** The tips already shown and let go, by name: each is shown once. */
    val seen: Setting<Set<String>> = cache.setting { it[SEEN_TIPS] ?: emptySet() }

    suspend fun markSeen(tip: String) {
        dataStore.edit { it[SEEN_TIPS] = (it[SEEN_TIPS] ?: emptySet()) + tip }
    }

    /** Back to before any tip: on, and every tip due again. */
    suspend fun reset() {
        dataStore.edit {
            it.remove(TIPS_ON)
            it.remove(SEEN_TIPS)
        }
    }
}
