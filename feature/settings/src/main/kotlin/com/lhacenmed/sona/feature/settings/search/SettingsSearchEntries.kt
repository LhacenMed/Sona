package com.lhacenmed.sona.feature.settings.search

import com.lhacenmed.sona.feature.library.uncounted.CountedCollectionsScreen
import com.lhacenmed.sona.feature.settings.appearance.CustomBackgroundScreen
import com.lhacenmed.sona.core.designsystem.R as DesignR
import androidx.annotation.StringRes
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R as LibraryR
import com.lhacenmed.sona.feature.settings.R
import com.lhacenmed.sona.feature.download.R as DownloadR
import com.lhacenmed.sona.feature.equalizer.R as EqualizerR
import com.lhacenmed.sona.feature.feedback.R as FeedbackR
import com.lhacenmed.sona.feature.settings.SettingsCategory
import com.lhacenmed.sona.feature.download.settings.BrowserSettingsScreen
import com.lhacenmed.sona.feature.download.settings.CookieProfilesScreen
import com.lhacenmed.sona.feature.download.settings.DownloadDirectorySettingsScreen
import com.lhacenmed.sona.feature.download.settings.DownloadsSettingsScreen
import com.lhacenmed.sona.feature.download.settings.GeneralDownloadSettingsScreen
import com.lhacenmed.sona.feature.download.settings.NetworkSettingsScreen
import com.lhacenmed.sona.feature.download.settings.SubtitleSettingsScreen
import com.lhacenmed.sona.feature.settings.screen.LyricsScreen
import com.lhacenmed.sona.feature.settings.screen.purposeRes
import com.lhacenmed.sona.feature.settings.screen.titleRes
import com.lhacenmed.sona.feature.update.R as UpdateR

/**
 * One setting a search can find: the row titled [titleRes] - [summaryRes] under it, where it has one of its own - in
 * the section [sectionRes] of [screen], one of [category]'s. A search opens [screen] scrolled to it, by its title - see
 * [SettingsRowScreen][com.lhacenmed.sona.feature.settings.SettingsRowScreen].
 */
internal class SettingsSearchEntry(
    val category: SettingsCategory,
    @StringRes val sectionRes: Int,
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int?,
    val screen: Screen,
)

/** A row as its section lists it - on its category's own screen, unless another [screen] of the category's holds it. */
private class SectionRow(@StringRes val titleRes: Int, @StringRes val summaryRes: Int?, val screen: Screen?)

private fun row(@StringRes titleRes: Int, @StringRes summaryRes: Int? = null, screen: Screen? = null) =
    SectionRow(titleRes, summaryRes, screen)

/** The [rows] of [this] category's section [sectionRes], in the order the section lists them. */
private fun SettingsCategory.section(@StringRes sectionRes: Int, vararg rows: SectionRow): List<SettingsSearchEntry> =
    rows.map { SettingsSearchEntry(this, sectionRes, it.titleRes, it.summaryRes, it.screen ?: screen) }

/**
 * Every row a settings search finds, by the category and the section it is in - the rows of each screen, in the order
 * the screen lists them. A row added to a settings screen is added here too, to be found - `SettingsSearchEntriesTest`
 * names any that is not; the row itself needs nothing more, as every settings row can be arrived at by its title.
 *
 * Rows that only report - the listening stats' figures, a dialog's choices - are left out: they are nothing to set.
 */
internal val SettingsSearchEntries: List<SettingsSearchEntry> = with(SettingsCategory.Appearance) {
    section(
        R.string.appearance_language_section,
        row(R.string.language_title),
    ) + section(
        R.string.appearance_theme_section,
        row(R.string.theme_title),
        row(R.string.black_theme_title, R.string.black_theme_summary),
        row(R.string.dynamic_colors_title, R.string.dynamic_colors_summary),
        row(R.string.wallpaper_colors_title),
        row(R.string.cover_colors_title, R.string.cover_colors_summary),
        row(R.string.color_palette_title),
        row(R.string.widget_colors_title),
        row(R.string.font_title),
        row(R.string.custom_font_title),
    ) + section(
        R.string.appearance_player_section,
        row(R.string.player_background_title),
        row(R.string.customized_background_title, R.string.customized_background_summary),
        row(R.string.mini_player_background_title),
        row(R.string.mini_player_button_title),
        row(R.string.player_slider_style_title),
        row(R.string.lyrics_preview_title, R.string.lyrics_preview_summary),
        row(R.string.hide_player_thumbnail_title, R.string.hide_player_thumbnail_summary),
        row(R.string.lyrics_title, R.string.lyrics_summary),
    ) + section(
        R.string.custom_background_adjustments,
        row(R.string.custom_background_blur, screen = CustomBackgroundScreen),
        row(R.string.custom_background_contrast, screen = CustomBackgroundScreen),
        row(R.string.custom_background_brightness, screen = CustomBackgroundScreen),
    ) + section(
        R.string.appearance_video_player_section,
        row(R.string.video_keep_aspect_title, R.string.video_keep_aspect_summary),
        row(R.string.video_show_clock_title, R.string.video_show_clock_summary),
        row(R.string.video_show_progress_line_title, R.string.video_show_clock_summary),
        row(R.string.video_subtitle_customization_title, R.string.video_subtitle_customization_summary),
        row(R.string.video_subtitle_text_size_title),
        row(R.string.video_subtitle_backdrop_title),
        row(R.string.video_subtitle_position_title),
        row(R.string.video_subtitle_font_title),
        row(R.string.video_subtitle_custom_font_title, R.string.custom_font_summary),
    ) + section(
        R.string.appearance_motion_section,
        row(R.string.round_mode_title, R.string.round_mode_summary),
        row(R.string.disable_animations_title, R.string.disable_animations_summary),
        row(R.string.high_refresh_rate_title, R.string.high_refresh_rate_summary),
        row(R.string.haptics_title, R.string.haptics_summary),
        row(R.string.fast_scroll_touch_area_title),
        row(R.string.tips_title, R.string.tips_summary),
    ) + section(
        R.string.lyrics_display_section,
        row(R.string.lyrics_click_change_title, screen = LyricsScreen),
        row(R.string.lyrics_blur_title, screen = LyricsScreen),
        row(R.string.lyrics_staggered_scroll_title, R.string.lyrics_staggered_scroll_summary, LyricsScreen),
        row(R.string.lyrics_text_size_title, screen = LyricsScreen),
        row(R.string.lyrics_show_player_controls_title, R.string.lyrics_show_player_controls_summary, LyricsScreen),
    ) + section(
        R.string.lyrics_romanization_section,
        row(R.string.romanize_arabic_title, R.string.romanize_arabic_summary, LyricsScreen),
        row(R.string.romanize_japanese_title, R.string.romanize_japanese_summary, LyricsScreen),
        row(R.string.romanize_korean_title, R.string.romanize_korean_summary, LyricsScreen),
        row(R.string.romanize_chinese_title, R.string.romanize_chinese_summary, LyricsScreen),
        row(R.string.romanize_hindi_title, R.string.romanize_hindi_summary, LyricsScreen),
        row(R.string.romanize_other_languages_title, R.string.romanize_other_languages_summary, LyricsScreen),
    ) + section(
        R.string.lyrics_online_section,
        row(R.string.lyrics_find_missing_title, R.string.lyrics_find_missing_summary, LyricsScreen),
    )
} + with(SettingsCategory.Playback) {
    section(
        R.string.playback_playing_section,
        row(R.string.remember_pause_title, R.string.remember_pause_summary),
        row(R.string.rewind_before_skip_title, R.string.rewind_before_skip_summary),
        row(R.string.seek_amount_title),
        row(R.string.skip_on_error_title, R.string.skip_on_error_summary),
        row(R.string.persistent_queue_title, R.string.persistent_queue_summary),
        row(R.string.stop_after_current_option_title, R.string.stop_after_current_option_summary),
        row(R.string.video_stop_after_current_title, R.string.stop_after_current_option_summary),
    ) + section(
        R.string.playback_shuffle_section,
        row(R.string.shuffle_by_taste_title, R.string.shuffle_by_taste_summary),
        row(R.string.keep_shuffle_title, R.string.keep_shuffle_summary),
        row(R.string.reshuffle_each_time_title, R.string.reshuffle_each_time_summary),
        row(R.string.remember_shuffle_order_title, R.string.remember_shuffle_order_summary),
        row(R.string.shuffle_reset_taste_title, R.string.shuffle_reset_taste_summary),
    ) + section(
        R.string.playback_quick_play_section,
        row(R.string.quick_play_button_title, R.string.quick_play_button_summary),
        row(R.string.quick_play_mode_title),
        row(R.string.quick_play_source_title),
    ) + section(
        R.string.playback_sound_section,
        row(EqualizerR.string.equalizer_title, R.string.equalizer_settings_summary),
        row(R.string.volume_levelling_title),
        row(R.string.volume_levelling_pre_amp_title),
        row(R.string.crossfade_title),
        row(R.string.skip_silence_title, R.string.skip_silence_summary),
        row(R.string.pause_on_mute_title, R.string.pause_on_mute_summary),
        row(R.string.audio_offload_title, R.string.audio_offload_summary),
    ) + section(
        R.string.playback_videos_section,
        row(R.string.video_resume_title, R.string.video_resume_summary),
        row(R.string.video_continue_watching_title),
        row(R.string.video_rotate_to_fit_title, R.string.video_rotate_to_fit_summary),
        row(R.string.video_auto_popup_title, R.string.video_auto_popup_summary),
        row(R.string.video_popup_style_title),
    ) + section(
        R.string.playback_gestures_section,
        row(R.string.swipe_to_change_song_title, R.string.swipe_to_change_song_summary),
        row(R.string.video_gestures_title, R.string.video_gestures_summary),
        row(R.string.video_double_tap_seek_title, R.string.video_double_tap_seek_summary),
        row(R.string.video_long_press_speed_up_title, R.string.video_long_press_speed_up_summary),
        row(R.string.video_long_press_speed_title),
        row(R.string.video_long_press_vibration_title),
        row(R.string.video_zoom_pan_title, R.string.video_zoom_pan_summary),
    ) + section(
        R.string.playback_headphones_section,
        row(R.string.headset_autoplay_title, R.string.headset_autoplay_summary),
        row(R.string.bluetooth_autoplay_title, R.string.bluetooth_autoplay_summary),
        row(R.string.swap_headphone_buttons_title, R.string.swap_headphone_buttons_summary),
    ) + section(
        R.string.playback_closing_section,
        row(R.string.persisted_playback_notification_title, R.string.persisted_playback_notification_summary),
        row(R.string.stop_on_task_clear_title, R.string.stop_on_task_clear_summary),
    )
} + with(SettingsCategory.Library) {
    section(
        R.string.library_scanning_section,
        row(R.string.automatic_reloading_title, R.string.automatic_reloading_summary),
        row(R.string.storage_rescan_title, R.string.storage_rescan_summary),
        row(R.string.pull_to_refresh_title, R.string.pull_to_refresh_summary),
        row(LibraryR.string.library_hide_recordings, LibraryR.string.library_hide_recordings_summary),
        row(R.string.excluded_folders_title, R.string.excluded_folders_summary),
    ) + section(
        R.string.library_tabs_section,
        row(LibraryR.string.library_tabs_title, R.string.library_tabs_summary),
        row(R.string.folder_view_title),
    ) + section(
        R.string.library_playing_section,
        row(R.string.play_from_library_title),
        row(R.string.play_from_details_title),
    ) + section(
        R.string.content_tags_section,
        row(R.string.auto_tag_title, R.string.auto_tag_summary),
        row(R.string.separate_artists_title, R.string.separate_artists_summary),
        row(R.string.intelligent_sorting_title, R.string.intelligent_sorting_summary),
        row(R.string.hide_collaborators_title, R.string.hide_collaborators_summary),
    ) + section(
        R.string.content_sorting_section,
        row(R.string.sort_new_tracks_title),
        row(R.string.sort_default_scope_title),
        row(R.string.sort_reset_title, R.string.sort_reset_summary),
    ) + section(
        R.string.library_covers_section,
        row(R.string.album_covers_title),
        row(R.string.force_square_covers_title, R.string.force_square_covers_summary),
        row(R.string.artist_pictures_title, R.string.artist_pictures_summary),
    ) + section(
        R.string.library_storage_section,
        row(LibraryR.string.clean_up_title, R.string.clean_up_summary),
        row(R.string.storage_used_title),
        row(R.string.storage_delete_unfinished_title),
        row(R.string.storage_clear_image_cache_title, R.string.storage_clear_image_cache_summary),
    )
} + with(SettingsCategory.ListeningStats) {
    section(
        DesignR.string.listening_stats_title,
        row(DesignR.string.pause_listen_history_title, R.string.pause_listen_history_summary),
        row(DesignR.string.clear_listen_history_title, R.string.clear_listen_history_summary),
        row(LibraryR.string.most_played_counted_title, screen = CountedCollectionsScreen),
        row(LibraryR.string.counts_videos_in_most_played_title, LibraryR.string.counts_videos_in_most_played_summary, CountedCollectionsScreen),
    )
} + with(SettingsCategory.Downloads) {
    // Every one of its rows is on the downloads' settings, or on one of their pages.
    fun on(screen: Screen, @StringRes titleRes: Int, @StringRes summaryRes: Int? = null) = row(titleRes, summaryRes, screen)
    section(
        DownloadR.string.downloads_settings_screen_title,
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_general_title, DownloadR.string.downloads_settings_general_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_directory_title, DownloadR.string.downloads_settings_directory_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_network_title, DownloadR.string.downloads_settings_network_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_browser_title, DownloadR.string.downloads_settings_browser_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_subtitles_title, DownloadR.string.downloads_settings_subtitles_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_commands_title, DownloadR.string.downloads_settings_commands_summary),
        on(DownloadsSettingsScreen, DownloadR.string.downloads_settings_watches_title, DownloadR.string.downloads_settings_watches_summary),
        on(DownloadsSettingsScreen, DownloadR.string.download_terminal_title, DownloadR.string.downloads_settings_terminal_summary),
    ) + section(
        DownloadR.string.downloads_settings_general_section,
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_downloader_title, DownloadR.string.downloads_settings_downloader_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_ytdlp_title),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_thumbnail_title, DownloadR.string.downloads_settings_thumbnail_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_library_button_title, DownloadR.string.downloads_settings_library_button_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_at_once_title),
    ) + section(
        DownloadR.string.downloads_settings_privacy_section,
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_incognito_title, DownloadR.string.downloads_settings_incognito_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_preview_title, DownloadR.string.downloads_settings_preview_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_clear_history_title, DownloadR.string.downloads_settings_clear_history_summary),
    ) + section(
        DownloadR.string.downloads_settings_advanced_section,
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_archive_title, DownloadR.string.downloads_settings_archive_summary),
        on(GeneralDownloadSettingsScreen, DownloadR.string.downloads_settings_sponsorblock_title, DownloadR.string.downloads_settings_sponsorblock_summary),
    ) + section(
        DownloadR.string.downloads_settings_general_section,
        on(DownloadDirectorySettingsScreen, DownloadR.string.downloads_settings_video_folder_title),
        on(DownloadDirectorySettingsScreen, DownloadR.string.downloads_settings_audio_folder_title),
        on(DownloadDirectorySettingsScreen, DownloadR.string.downloads_settings_file_folder_title),
        on(DownloadDirectorySettingsScreen, DownloadR.string.downloads_settings_command_folder_title),
    ) + section(
        DownloadR.string.downloads_settings_advanced_section,
        on(DownloadDirectorySettingsScreen, DownloadR.string.downloads_settings_output_template_title, DownloadR.string.downloads_settings_output_template_summary),
    ) + section(
        DownloadR.string.downloads_settings_general_section,
        on(NetworkSettingsScreen, DownloadR.string.downloads_settings_rate_title, DownloadR.string.downloads_settings_rate_summary),
        on(NetworkSettingsScreen, DownloadR.string.downloads_settings_cellular_title, DownloadR.string.downloads_settings_cellular_summary),
    ) + section(
        DownloadR.string.downloads_settings_advanced_section,
        on(NetworkSettingsScreen, DownloadR.string.downloads_settings_proxy_title, DownloadR.string.downloads_settings_proxy_summary),
        on(NetworkSettingsScreen, DownloadR.string.downloads_settings_fragments_title, DownloadR.string.downloads_settings_fragments_summary),
        on(NetworkSettingsScreen, DownloadR.string.downloads_settings_ipv4_title, DownloadR.string.downloads_settings_ipv4_summary),
        on(BrowserSettingsScreen, DownloadR.string.downloads_settings_cookies_title, DownloadR.string.downloads_settings_cookies_summary),
    ) + section(
        DownloadR.string.downloads_settings_general_section,
        on(BrowserSettingsScreen, DownloadR.string.browser_settings_search_engine),
    ) + section(
        DownloadR.string.browser_shields_and_privacy,
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_ad_block),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_https_upgrade, DownloadR.string.browser_shields_https_upgrade_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_block_scripts, DownloadR.string.browser_shields_block_scripts_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_fingerprinting, DownloadR.string.browser_shields_fingerprinting_summary),
        on(CookieProfilesScreen, DownloadR.string.browser_shields_cookies),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_forget, DownloadR.string.browser_shields_forget_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_language, DownloadR.string.browser_shields_language_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_de_amp, DownloadR.string.browser_shields_de_amp_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_debounce, DownloadR.string.browser_shields_debounce_summary),
        on(BrowserSettingsScreen, DownloadR.string.browser_shields_content_filtering, DownloadR.string.browser_shields_content_filtering_summary),
    ) + section(
        DownloadR.string.downloads_settings_general_section,
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_download_subtitles),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_subtitle_languages),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_convert_subtitles),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_auto_subtitles, DownloadR.string.downloads_settings_auto_subtitles_summary),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_embed_subtitles, DownloadR.string.downloads_settings_embed_subtitles_summary),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_keep_subtitle_files),
    ) + section(
        DownloadR.string.downloads_settings_transcription_title,
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_transcription_service_title),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_supadata_title),
        on(SubtitleSettingsScreen, DownloadR.string.downloads_settings_groq_title),
    ) + section(
        DownloadR.string.downloads_settings_cookies_title,
        on(CookieProfilesScreen, DownloadR.string.downloads_settings_use_cookies),
        on(CookieProfilesScreen, DownloadR.string.downloads_settings_generate_cookies),
        on(CookieProfilesScreen, DownloadR.string.downloads_settings_ua_header, DownloadR.string.downloads_settings_ua_header_summary),
    )
} + with(SettingsCategory.Privacy) {
    section(
        R.string.behavior_privacy_section,
        row(R.string.block_screenshots_title, R.string.block_screenshots_summary),
    ) +
        // The very permissions the screen lists, which are those this device asks for.
        section(R.string.permissions_section, *AppPermission.needed.map { row(it.titleRes, it.purposeRes) }.toTypedArray())
} + with(SettingsCategory.Backup) {
    section(
        R.string.backup_section,
        row(R.string.backup_now_title),
        row(R.string.backup_schedule_title),
        row(R.string.backup_encrypt_title),
        row(R.string.backup_drive_title),
        row(R.string.backup_folders_title),
        row(R.string.backup_mobile_data_title),
    ) + section(
        R.string.restore_section,
        row(R.string.restore_from_file_title),
    )
} + with(SettingsCategory.Updates) {
    section(
        R.string.updates_preferences_section,
        row(R.string.updates_channel_title),
        row(R.string.updates_auto_update_title, R.string.updates_auto_update_summary),
        row(R.string.updates_mobile_data_title, R.string.updates_mobile_data_summary),
        row(R.string.updates_auto_prompt_title, R.string.updates_auto_prompt_summary),
        row(R.string.updates_notifications_title, R.string.updates_notifications_summary),
    ) + section(
        R.string.updates_development_section,
        row(R.string.updates_recent_commits, R.string.updates_commits_summary),
        row(UpdateR.string.update_star, UpdateR.string.update_star_summary),
    )
} + with(SettingsCategory.About) {
    section(
        R.string.about_project,
        row(FeedbackR.string.feedback_title, R.string.feedback_category_summary),
        row(R.string.about_licenses, R.string.about_licenses_summary),
    )
}
