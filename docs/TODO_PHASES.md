# Sona - todos grouped into phases

Every line of `todos.txt` sorted into phases, one system per phase, ordered by risk: data loss first, then broken
behaviour, then new features, then polish. Each entry is tagged **Bug**, **Behavior** (works, but not as wanted) or
**Feature** (new), with the code it lands in where known.

## Phase 0 - Ground rules and inputs

- [x] **0.1 Read the crash logs from the feedback emails** (todo line 8). All 17 feedback emails (8 Nov to 28 Nov 2026,
  versions 1.7.0 to 1.9.1) are read, and each crash or report is filed under its system in phase 1b below.
- [x] **0.2 Project instructions for development** (line 46). `CLAUDE.md` now has three new sections, each written
  from what the code already does: **What the user sees** (one main action per screen, defaults that work untouched,
  plain one-line labels, the shared spacing values and the 4 dp grid, touch targets), **Words** (one name per thing,
  string naming, shared strings, never renaming a string) and **Code** (naming, file suffixes, the `Sona` prefix, one
  source of truth, comments).
- [x] **0.3 Bring existing code in line with 0.2.**
  - **"track" in user text.** 101 strings now say "song" where they mean a song, and "item" (or no noun at all:
    "Deleted", "Plays next") where a song or a video can be meant: selections, playlists, the playlist picker. "Track"
    stays where it means something else: the track number and count, a video's audio tracks, ReplayGain's track gain.
  - **The same text defined more than once.** 114 copies of 26 action words (`Save`, `Cancel`, `Delete`, `Play`,
    `Try again` and the rest) are gone. Every module now uses the one in `:core:designsystem`: the existing shared
    strings under their own names, and 16 new `action_*` ones. Nouns, section titles and mode names that happen to
    share a word (`Shuffle` as a settings section, `Search` as a field's hint) keep their own.
  - **Delete, Remove and Clear.** Deleting a site's cookies now says `Delete`, and clearing all of them says what it
    does ("You will be signed out of every site"). `Clear` joined the vocabulary in `CLAUDE.md`.
  - **Spacing.** 29 screen-edge paddings now use `ContentHorizontalPadding`. Seven that pad the inside of a card, a
    tile or a bubble keep their own value.
- [ ] **0.4 Off-grid spacing, screen by screen.** 76 paddings and gaps sit off the 4 dp grid (10 dp 32 times, 6 dp 18,
  14 dp 16, 18 dp 5). Each is moved as its screen is next looked at on a device: two dp changes how a screen reads,
  and a fixed-height layout can break, so they are not changed blind.

## Phase 1 - Backup and restore (data integrity)

- [x] **1.1 A playlist of videos restores empty** (line 3). **Bug.** The name and cover come back but not the entries,
  though the videos are still on the device.
  **Cause:** a restore matches each backed-up entry to a song or video already in the library. A file the library
  cannot see at that moment is skipped, and its entry is lost for good, because the merge never runs again. Until
  1.9.0, videos were read under a permission of their own (`VIDEO_LIBRARY`, see `ScanSignature.kt`), so a restore made
  before it was given found no videos: the playlist came back, its entries did not. The backup and the matching
  themselves handle videos like songs. **Fixed:** both restore buttons (Settings and the setup) now ask for storage
  access first, through `hasRestoreAccess` in `feature/backup/.../RestoreAccess.kt`. Before, the Settings one asked
  only when files were to be downloaded.
- [x] **1.2 The folders chosen for backup are not backed up** (line 19). **Bug.** On a new device the restore selects
  every folder.
  **Cause:** the choice lived in `BackupSettings`, a store in `noBackupFilesDir` that is never backed up.
  **Fixed:** it is now `BackupFolderSettings` (`backup_folder_settings`, in `backedUpSettingsFiles()`), so it travels
  with the other settings and a restore brings it back. `BackupFolders` moves an existing choice over from the old
  store the first time it is read. The encryption key and Drive's connection state stay device-only.

## Phase 1b - Crashes and reports from the feedback emails

Thirteen crash reports and four written reports. Every crash is now fixed.

### Fixed in this change

- [x] **C1 Every play crashed on Android 10** (2 reports, 1.9.1, API 29). `PlayStatsDao` used SQLite's upsert
  (`ON CONFLICT ... DO UPDATE`, SQLite 3.24), which Android 10 and older cannot read (minSdk 26 ships 3.18). It now
  inserts the row if missing and updates it, in one transaction. The same sweep found `MIGRATION_4_5` using a window
  function (`ROW_NUMBER() OVER`, SQLite 3.25), which would crash every launch on Android 8 to 10 when upgrading from
  schema 4. It now counts positions with a subquery, checked against `ROW_NUMBER()` to give identical results.
- [x] **C2 Foreign-key failure writing a video's extras** (3 reports, 1.8.0 to 1.9.1, retraced). `VideoExtrasDao.keep`
  now returns early, inside its transaction, when the track has been removed while its file was being read. The same
  race applied to every row the player writes for an item while it plays: play stats, resume positions, replay heatmaps
  and bookmarks, in the library and in the Private Folder. Each is now written with `INSERT ... SELECT ... FROM tracks`
  (or `vault_items`) `WHERE id = ...`, so a removed item gets no row instead of a crash. One rule, in the database's own
  SQL.
- [x] **C3 Fetching lyrics from Genius ran out of memory** (1.9.1, retraced). `GeniusSource.divRanges` now always moves
  past each marker and passes over one on a tag other than a `<div>`. Covered by `GeniusSourceTest`.
- [x] **C4 Index 0 out of bounds opening an artist** (3 reports, 1.8.1, retraced to `LibraryComponents.kt:867`).
  Already fixed in 1.8.2 by `bf176cce`: a lazy list read a section title from a list made during composition, a frame
  behind the sections. No other screen has the pattern; the equalizer's similar loop reads both lists from one state.
- [x] **Mapping kept with each release.** The shared `upload-release` action now uploads
  `sona-<version>-mapping.txt` with the APKs, so future crashes can be retraced without a rebuild.

### Fixed since the report

- **`DownloadQueue` read a flow before it was made** (1.8.1 and 1.8.1-debug, NPE on `MutableStateFlow.getValue()` at
  `DownloadQueue.kt:273`). Its properties now come before the `init` block that launches work using them.
- **Quick download needed an AppCompat theme** (1.8.0). `Theme.Sona.Translucent` now extends `Theme.AppCompat.NoActionBar`.
- **yt-dlp's error stream closed mid-read** (1.7.0-debug, `InterruptedIOException`). It is now read inside
  `runCatching` in `YtDlp.kt`.

### Reports without a crash

- [x] **R1 Arabic can be picked but the app stays in English** (HONOR, 1.8.1 and 1.9.0, twice). **Bug.** Sona had no
  Arabic strings, and the manifest lacked `android:supportsRtl`, so even a full translation would have stayed left to
  right. **Fixed:** every module has `values-ar/strings.xml` (all 2,144 strings and plurals, the six Arabic plural
  forms), the manifest turns RTL on, and the picker lists only languages Sona ships (`translatedLocales` in
  `app/build.gradle.kts`). RTL fixes on the way: the library tab row is placed and dragged from its start edge, the
  lyrics editor's edited mark sits on the start edge, two text icons mirror, and subtitle files are written with ASCII
  digits whatever the language (`CaptionTranslation.srtTime`). The `origin/translations` branch holds only empty
  Weblate stubs and is not merged.
- [ ] **R2 Spanish** (1.8.0). **Feature.** A translation request, which goes through `docs/TRANSLATING.md`.
- [ ] **R3 Skipping while paused starts playback** (1.8.0). **Behavior.** On the player, moving to the next song while
  paused should stay paused, and play only if playback was on.
- [ ] **R4 Play counts in the track list, and listening stats that don't update** (1.9.1, Android 16). **Feature + Bug.**
  Show the play count on rows. Stats don't update although sorting by play count works, so the stats screen probably
  reads a different source or doesn't observe it.
- [ ] **R5 Player style and lyrics** (1.8.0, Samsung, Android 17). **Bug + Behavior.** The song repeat button is gone.
  Immersive and default styles barely differ ("bring the og back"). Static lyrics don't start centred, so the top half is
  faded.

## Phase 2 - Download reliability

- [ ] **2.1 A download hangs after the subtitles and thumbnail are written** (lines 23-37). **Bug.** The log shows
  `[sona] Stopped`, a restart, subtitles downloaded and converted, the thumbnail written, and then nothing: the
  `140-en-US.4+299` streams never start, and the download neither fails nor resumes. Needed: a stall watchdog in
  `YtDlp.kt` that ends a run that has written no progress for a set time and retries it, so no download can sit stuck.
  Also check that the stop before it left no half-written state (`.part` files, a lock) behind for the restart to
  stall on.
- [ ] **2.2 Extras never fail the media** (line 7). **Bug + Behavior.** A video that downloads fully but fails at the end
  over chapters, heatmap, subtitles, tags, the thumbnail or SponsorBlock must still be saved. The extras come from
  `YtDlpArguments.kt:61-106` (`--embed-subs`, `--embed-thumbnail`, `--embed-metadata`, `--embed-chapters`,
  `--sponsorblock-remove`). When a run fails after the media file exists, keep the file and retry or skip only the step
  that failed. yt-dlp changes often, so each extra must be allowed to fail on its own.
- [ ] **2.3 Resume after a failure** (line 22). **Feature.** A download cut off by the network or another error picks up
  where it stopped (yt-dlp's `--continue` with the `.part` file kept) instead of starting over, retried when the network
  comes back (`NetworkMonitor` exists in `core/common`).

## Phase 3 - Download options and naming consistency

- [ ] **3.1 Options can be changed while the link is read** (line 6). **Behavior.** The download sheet keeps its controls
  enabled while the info loads. Choices made early are kept and checked against the formats once they arrive. Ones the
  link cannot honour fall back visibly, not silently.
- [ ] **3.2 Subtitle and transcription choices are remembered** (lines 6, 17). **Bug.** The Supadata subtitles and
  transcription toggles reset on each download for video and audio, while the subtitles download keeps its choice. One
  rule for all three: the last choice is saved and restored.
- [ ] **3.3 Transcribed downloads can be translated** (line 17). **Bug.** Transcribing with Supadata offers no
  translation languages, unlike subtitles. It should offer the same choices.
- [ ] **3.4 A watched channel's automatic download uses its own format** (line 4). **Bug.** The background download of a
  channel's newest video takes whatever the download sheet last used, so a song downloaded earlier makes the next video
  arrive as audio. The automatic download needs its own saved format (per channel, or a default), never the sheet's
  last state.
- [ ] **3.5 The name typed before downloading is used everywhere** (lines 20-21). **Bug.** A renamed download changes the
  file name but not the toast, the notification or the title tag. The chosen name is one value used for the file, the
  title tag, the toast, the notification and the queue row, for audio, music, video and subtitles alike.

## Phase 4 - Recognising what was already downloaded

- [ ] **4.1 "Already downloaded" for a deleted file** (line 9). **Bug.** The cause is confirmed: yt-dlp's archive
  (`--download-archive`, `YtDlpArguments.kt:136`) remembers every id it has fetched, deleted or not. Keep the archive as
  history, but check whether the file still exists (on the library or `DownloadDao`) before calling it a duplicate.
- [ ] **4.2 A duplicate is the same content in the same form** (line 10). **Feature.** Store with each download what it
  was saved as: video or audio, quality, subtitles, sections. A request that differs in any of these is a new download,
  not a duplicate. `AlreadySavedSheet.kt` shows what matched and how.
- [ ] **4.3 Match by similarity, not exact title** (lines 9, 11). **Feature.** Score a candidate against the library on
  several signals: source id and link first (certain), then normalised title, artist, duration, file fingerprint
  (`MediaFingerprints` in `core/data/fingerprint` exists) and tags. The result is a confidence percentage, and the sheet
  acts on it: certain means it is saved, likely means it asks, low means it downloads. This needs tests over real
  near-duplicate titles before it ships.

## Phase 5 - Video player fixes

- [ ] **5.1 A swipe from the system bars triggers the player's gestures** (line 38). **Bug.** With the controls hidden,
  pulling down the status bar or up the navigation bar changes brightness, volume or position. Gestures that start
  inside the system gesture insets must be ignored.
- [ ] **5.2 The "repeat once, then stop" icon is stale** (line 47). **Bug.** Choosing it shows the "repeat once" icon
  until the player is reopened. The icon reads a value that is not observed. It should follow the live repeat mode
  (`RepeatMode.kt`).
- [ ] **5.3 The popup setting is ignored** (line 48). **Bug.** Turning the popup off in `VideoSettings` does not stop
  the player shrinking to a popup when leaving the app or closing the video.
- [ ] **5.4 Playback carries on with the screen off** (line 48). **Behavior.** Today a video only keeps playing with the
  screen off when the user went through the equalizer screen. That should be the normal case: screen off, the video
  keeps playing as itself, never switching to a track.
- [ ] **5.5 Progress is exact at the start and end** (line 42). **Bug.** Progress snaps to 0 or the end near the edges.
  It should be drawn and stored to the exact position, with no rounding.
- [ ] **5.6 Seeking pauses the video, and the snap to where it is lasts three seconds** (line 50). **Behavior.**
  Today the video plays on while the user scrubs (`VideoScrubState.kt`), and the snap back to where it is gets released
  when the finger trembles further than `ScrubSnapReleaseRadius`. Instead, seeking by swipe or by dragging the thumb
  pauses the video at that very frame, and playback resumes on release if it was playing. The movement-measuring
  release is dropped: the thumb snaps to where the video is whenever it comes near, until it has been held for three
  seconds, after which it moves freely past that point, as YouTube's player does.

## Phase 6 - Gestures and playback controls

- [ ] **6.1 One swipe-action system** (line 2). **Behavior.** Every row swipe in the app goes through one definition.
  A swipe right means "play next" while something is playing and "play" when nothing is, including in playlists. Other
  swipe actions follow the same rules, so they are easier to control and to extend.
- [ ] **6.2 Long-press repeat to repeat N times** (line 1). **Feature.** Long-pressing the repeat button asks how many
  times to repeat the current song, then returns to the previous repeat mode. Needs a new value beside `RepeatMode` in
  the player, shown on the button as a count.
- [ ] **6.3 Mini player skip hints sit beside it** (line 14). **Behavior.** The skip buttons revealed by swiping the
  mini player appear in the space between the mini player and the screen edge, not on top of it.

## Phase 7 - Library, playlists and lists

- [ ] **7.1 Playlists screen layouts** (line 40). **Feature.** A "List" and "Grid" layout for the playlists screen, the
  same names and switch the other screens use.
- [ ] **7.2 Pin and reorder playlists** (line 40). **Feature.** Pinned playlists stay on top. A custom order is set by
  dragging (`ArrangementDao` already stores hand-made orders). This needs an additive migration if a pinned column is
  added.
- [ ] **7.3 Watched and unwatched videos** (line 41). **Feature.** A video is marked watched when it finishes, without
  changing playback or its saved position. Watched videos are drawn faded. They can be marked by hand from the selection
  bar. Playing a playlist offers to resume from the first unwatched video in its current order. This needs an additive
  migration.
- [ ] **7.4 Choose what counts in Most played on its own screen** (lines 43-44). **Behavior.** Drop the "Count / Don't
  count in Most played" option from the sheets. Most played gets a screen that lists every kind it can include (artists,
  albums, folders, playlists) with search and selection, simple by default and detailed when wanted (`PlayStatsDao`).
- [ ] **7.5 Renaming moves into Edit metadata** (line 39). **Behavior.** Remove "Rename" from the options sheet for
  tracks and videos. Edit metadata gains a File section where the name and extension are edited in place, with
  validation for names that are empty, taken or have an unsupported extension.

## Phase 8 - Smoothness and speed

- [ ] **8.1 Animations drop frames on slow devices** (line 12). **Behavior.** Swiping the mini player to skip, the dynamic
  colour change and other animations stutter when they run together or when work is running in the background.
  Profile on a low-end device: move palette extraction off the main thread, stop running several animations at once,
  and use shorter animations.
- [ ] **8.2 Covers load late on detail screens** (line 16). **Behavior.** A detail screen's cover, single or stacked,
  appears late the first time it opens or after a favourite is added. Prefetch it from the list's already-loaded
  thumbnail and keep the stacked cover in the cache (`MediaThumbnailFetcher`, `PlaylistCoverImages`).

## Phase 9 - Translation

- [ ] **9.1 Translate a video's subtitles** (line 18). **Feature.** In the captions panel, each subtitle in the list
  (embedded or from a file) gets a translate action that makes a translated track.
- [ ] **9.2 Translate a song's lyrics** (line 18). **Feature.** The lyrics sheet's options offer translation the same
  way, through the same translator as 9.1.
