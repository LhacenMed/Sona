package com.lhacenmed.sona.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

// Every settings file the app keeps, declared in one place: a file added here is one a backup carries,
// rather than one a list somewhere else has to be remembered for.

internal val Context.libraryDataStore by preferencesDataStore(name = "library_settings")
/** Shared with [ShuffleSettings] and [QuickPlaySettings], so whether shuffle is on stays stored where it always was. */
internal val Context.playbackDataStore by preferencesDataStore(name = "playback_settings")
internal val Context.themeDataStore by preferencesDataStore(name = "theme_settings")
internal val Context.equalizerDataStore by preferencesDataStore(name = "equalizer_settings")
internal val Context.sortDataStore by preferencesDataStore(name = "sort_settings")
internal val Context.imageDataStore by preferencesDataStore(name = "image_settings")
internal val Context.playerStyleDataStore by preferencesDataStore(name = "player_style_settings")
internal val Context.lyricsDataStore by preferencesDataStore(name = "lyrics_settings")
internal val Context.updateDataStore by preferencesDataStore(name = "update_settings")
internal val Context.effectDataStore by preferencesDataStore(name = "effect_settings")
internal val Context.videoDataStore by preferencesDataStore(name = "video_settings")
internal val Context.downloadDataStore by preferencesDataStore(name = "download_settings")
internal val Context.backupFolderDataStore by preferencesDataStore(name = "backup_folder_settings")
internal val Context.tipDataStore by preferencesDataStore(name = "tip_settings")
/** The scanner's bookkeeping rather than anything the user chose, so a file a backup leaves out. */
internal val Context.scanDataStore by preferencesDataStore(name = "scan_state")
/** What the settings were searched for - what the user did rather than chose, so a file a backup leaves out too. */
internal val Context.settingsSearchHistoryDataStore by preferencesDataStore(name = "settings_search_history")
/** Whether this device has been set up - never restored, so a restore cannot undo or skip the setup. */
internal val Context.onboardingDataStore by preferencesDataStore(name = "onboarding_state")

/** Every settings file there is, by the name it is stored under - what a backup carries, and those it leaves out. */
internal fun Context.allSettingsFiles(): Map<String, DataStore<Preferences>> = backedUpSettingsFiles() +
    ("scan_state" to scanDataStore) +
    ("settings_search_history" to settingsSearchHistoryDataStore) +
    ("onboarding_state" to onboardingDataStore)

/** Every settings file a backup carries, by the name it is stored under. */
internal fun Context.backedUpSettingsFiles(): Map<String, DataStore<Preferences>> = mapOf(
    "library_settings" to libraryDataStore,
    "playback_settings" to playbackDataStore,
    "theme_settings" to themeDataStore,
    "equalizer_settings" to equalizerDataStore,
    "sort_settings" to sortDataStore,
    "image_settings" to imageDataStore,
    "player_style_settings" to playerStyleDataStore,
    "lyrics_settings" to lyricsDataStore,
    "update_settings" to updateDataStore,
    "effect_settings" to effectDataStore,
    "video_settings" to videoDataStore,
    "download_settings" to downloadDataStore,
    "backup_folder_settings" to backupFolderDataStore,
    "tip_settings" to tipDataStore,
)
