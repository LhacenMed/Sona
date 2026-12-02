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
- [x] **R4 Play counts in the track list, and listening stats that don't update** (1.9.1, Android 16). **Feature + Bug.**
  Show the play count on rows. **Done:** Stats now come from real listens, on the Listening stats screen,
  which shows each item's plays. Not on rows, by choice: a list can be sorted by play count, and a number on every row
  would be in the way.
- [ ] **R5 Player style and lyrics** (1.8.0, Samsung, Android 17). **Bug + Behavior.** The song repeat button is gone.
  Immersive and default styles barely differ ("bring the og back"). Static lyrics don't start centred, so the top half is
  faded.

## Phase 2 - Download reliability

- [x] **2.1 A download hangs after the subtitles and thumbnail are written** (lines 23-37). **Bug.** **Fixed:** a
  watchdog in `YtDlp.run` ends a run once yt-dlp has written nothing and its download's folder has not grown for two
  minutes (FFmpeg writes as it works but says nothing). The run is tried again from what it fetched, up to three times
  while online, and waits for the connection otherwise. A run that is ended now also closes its output, so a program it
  started cannot keep the stop from finishing. A stop leaves only `.part` and `.ytdl` files behind, which yt-dlp
  carries on from.
- [x] **2.2 Extras never fail the media** (line 7). **Bug + Behavior.** **Fixed:** `DownloadExtra` names each extra
  (captions, cover, tags and chapters, SponsorBlock cuts, chapter files) by the yt-dlp steps and words it fails with.
  When a run fails at one, it is left out of the arguments and the run tried again. yt-dlp finds the media already
  fetched, so only the remaining steps run, and the file is saved without that extra. Sona's own tagging, covers and
  chapters are still written afterwards.
- [x] **2.3 Resume after a failure** (line 22). **Feature.** Most of it was already there: yt-dlp and the direct
  download carry on from their `.part` files, a failed download keeps its folder for Retry, and one cut off while offline
  is queued again for when the connection returns. **Added:** a connection lost or a stall while still online is tried
  again at once, from where it stopped, with a growing wait, instead of failing.

## Phase 3 - Download options and naming consistency

- [x] **3.1 Options can be changed while the link is read** (line 6). **Behavior.** **Fixed:** the quality and More
  options rows open while the link is read, offering every quality and keeping what is picked. Once the read is in, a
  quality the video lacks shows as the one it falls back to (`videoQualityFor`), and splitting by chapters turns off for
  a video without them. The audio track, subtitles and song need the read itself, so they still wait for it.
- [x] **3.2 Subtitle and transcription choices are remembered** (lines 6, 17). **Bug.** **Fixed:** whether the speech is
  transcribed is now one of the user's choices (`DownloadChoices.transcribes`), saved whenever the subtitles are picked,
  for videos and subtitles alike. Every later download adds the transcription where the link can be transcribed. Audio
  downloads have no subtitles to pick.
- [x] **3.3 Transcribed downloads can be translated** (line 17). **Bug.** **Fixed:** a video without captions of its own
  offers translations of its transcribed speech. The transcription is made once, then translated from its file, even
  when only the translation is picked.
- [x] **3.4 A watched channel's automatic download uses its own format** (line 4). **Bug.** **Fixed:** each watched
  channel has its own kind, Video or Audio, picked when it is added and shown on its row. Its downloads use that kind
  with the user's other choices, never the kind the sheet was last left at. Database 40 to 41 adds the column, and
  channels watched before become Video.
- [x] **3.5 The name typed before downloading is used everywhere** (lines 20-21). **Bug.** **Fixed:** the name is the
  download's title from the moment it is queued. It is used for the toast, the queue row, the notification and what
  yt-dlp writes as its title tag (`--replace-in-metadata`), and over the found song's title when a sound is saved as a
  song. Keeping the video's own title leaves the name to the template.

## Phase 4 - Recognising what was already downloaded

- [x] **4.1 "Already downloaded" for a deleted file** (line 9). **Bug.** **Fixed:** when yt-dlp's archive skips a video
  that the library check just found no copy of, its file is gone, so it is downloaded again. The archive stays as
  history.
- [x] **4.2 A duplicate is the same content in the same form** (line 10). **Feature.** **Fixed:** what Sona saved before
  is compared in the form it was saved in (`DownloadForm`: quality or audio format, part, captions), read from the
  download history it already keeps. A request in another form is a new download. A file Sona did not save counts only
  as a copy of a whole download, never of a part.
- [x] **4.3 Match by similarity, not exact title** (lines 9, 11). **Feature.** **Fixed:** each candidate gets a
  confidence from 0 to 100. Sona's own saved file, the video id in a file's name or its tags are certain. Otherwise
  `likeness` scores how many words the titles, artist and file name share (noise like "(Official Video)" ignored), with
  the video's title or the song found for it, weighted with how close the lengths are. 90 or more is certain, 60 to 89
  is likely and is asked about with its percentage, and below 60 downloads. Playlists and watched channels stop only on
  certain copies. Tests cover real near-duplicate titles, including Arabic.

## Phase 5 - Video player fixes

- [x] **5.1 A swipe from the system bars triggers the player's gestures** (line 38). **Bug.** **Fixed:** a touch that
  lands on the status or navigation bar's edge (`systemGestures` and the bars, shown or not) neither drags nor holds the
  video. A tap there still shows the controls.
- [x] **5.2 The "repeat once, then stop" icon is stale** (line 47). **Bug.** **Cause:** both modes are the player's
  `REPEAT_MODE_ONE`, so switching between them fired no player event and the state was never published. **Fixed:** the
  repeat mode setting is pushed into the video state the moment it changes.
- [x] **5.3 The popup setting is ignored** (line 48). **Bug.** **Cause:** the "Auto pop-up play" switch was a
  placeholder that stored nothing. **Fixed:** it is now `VideoSettings.autoPopup` (on by default, as the player
  behaved). Off, the player never floats by itself when left; the floating window button still works.
- [x] **5.4 Playback carries on with the screen off** (line 48). **Behavior.** **Fixed:** the player pauses only when it
  is left while the screen is on. Turning the screen off keeps the video playing, as the equalizer path did.
- [x] **5.5 Progress is exact at the start and end** (line 42). **Bug.** **Cause:** a position under 5 s, or within
  10 s of the end, was thrown away. **Fixed:** the exact position is kept. It is forgotten only at the very start, at
  the end, or when the video plays to its end.
- [x] **5.6 Seeking pauses the video, and the snap to where it is lasts three seconds** (line 50). **Behavior.**
  **Fixed:** a scrub, by the thumb or by a swipe, pauses the video at its frame and plays on from where it lets go if
  it was playing. The rest-and-tremble release is gone: the thumb snaps to where the video is, or to a bookmark,
  whenever it comes near. Pulled past the release radius it leaves, to snap again on its way back. Held there three
  seconds, it moves freely past that point until it has left the release radius, and snaps again as it comes back.
  The pause replaces the old hold at the end.

## Phase 6 - Gestures and playback controls

- [x] **6.1 One swipe-action system** (line 2). **Behavior.** **Fixed:** `OptionsSwipe` already was the one definition
  every library row swipes through. Its swipe right is now one rule for all rows, collections and playlists included:
  play next while anything is in the player, play when nothing is. The icon follows. The player's queue and the
  lyrics editor swipe actions of their own (remove, edit) on the same `SwipeActions` component, so they are left as
  they are.
- [x] **6.2 Long-press repeat to repeat N times** (line 1). **Feature.** **Fixed:** holding repeat, in the full player
  or the queue, opens a dialog with the app's number stepper (`SonaNumberStepper`: tap to step, hold to step faster) for
  1 to 999 more times, and what happens after the last time: pause at the end of the song, or keep playing as the
  repeat mode says. Both are remembered for the next count. The count lives in `RepeatCounter`, which the playback
  service counts down and enforces (pausing with media3's pause at the end). The controller only starts it, ends it
  and shows it. The count is drawn in the repeat glyph's place (`CountGlyph`), and the last time before a pause shows
  the stop-after-this glyph. Changing the repeat mode from anywhere, the notification included, ends a count. Stop in
  the dialog ends it and keeps the mode. Holding the button no longer also taps it: `Modifier.longPress` is a modifier
  node now, so a recomposition during the press no longer restarts it.
- [x] **6.3 Mini player skip hints sit beside it** (line 14). **Behavior.** **Fixed:** the skip indicator is drawn
  under the mini player, so it shows only in the room the swipe opens between the player and the screen's edge.

## Phase 7 - Library, playlists and lists

- [x] **7.1 Playlists screen layouts** (line 40). **Feature.** **Done:** the playlists screen's bar switches between
  List and Grid (`ListLayout`, stored in `LibrarySettings.playlistsLayout`). No other screen had a grid to share, so the
  grid is tiles in rows of the same lazy list (`PlaylistTile`): the fast scroller, sections and the playing button work
  the same. Tiles select one by one with a long press; dragging across selects in the list only.
- [x] **7.2 Pin and reorder playlists** (line 40). **Feature.** **Done:** `playlists` gained `isPinned` and `position`
  (`MIGRATION_41_42`). Pinned playlists sit under Favorites whatever the sort, marked with a pin. Pin and Unpin are in
  the playlist's options and on the selection bar. The playlists' sort now offers Custom through the same `Arrangement`
  the track lists use, and `LibrarySortOrders.arrange` is the one drop path for both. While playlists are selected in
  the list, not searched, each row has a drag handle. Backups carry the pin and the order.
- [x] **7.3 Watched and unwatched videos** (line 41). **Feature.** **Done:** a `watched_videos` table (same migration).
  `ResumePositions.watched` marks a library video where it already knew it played to its end: an auto-advance, the
  queue's end, or a repeat. The saved position is cleared as before, and playback is untouched. Watched rows are drawn
  at half opacity (not the one playing) with a "Watched" state for screen readers. Mark as watched or unwatched is in a
  video's options and in a selection's options. Play in any list part watched offers to continue from the first
  unwatched video in its current order (`continueFrom`). The dialog's "Don't ask again" keeps the answer; Settings,
  Video, "Playing a list part watched" changes it (Ask, Continue, Play from the start). A row's swipe or options play
  continues without asking (`ContinueWatching`, the one rule). Watched state and video bookmarks follow a moved file
  and are backed up.
- [x] **7.4 Choose what counts in Most played on its own screen** (lines 43-44). **Behavior.** **Done:** the options
  sheets no longer offer it. `CountedCollectionsScreen` replaces the "Not counted" list. It shows every artist, album,
  genre, folder and playlist on tabs (the `CollectionTab`s the collection picker uses), each with a switch. Search
  narrows every tab, and a selection across tabs has Select all, Count and Don't count. Most played's bar opens it, and
  so does the Settings row.
- [x] **7.5 Renaming moves into Edit metadata** (line 39). **Behavior.** **Done:** the options sheet's name no longer
  renames a song or video. Edit metadata's File section has the whole name, extension included, as a field applied
  with Done or its tick. `fileNameProblem` checks it as it is typed (empty, taken, or an extension Sona cannot make).
  A new extension of another format of the same kind converts the file under the new name
  (`TrackFileChanges.changeName`), once the downloader is installed. A change of letter case only is no longer taken
  for a clash.

## Phase 8 - Smoothness and speed

- [ ] **8.1 Animations drop frames on slow devices** (line 12). **Behavior.** Swiping the mini player to skip, the dynamic
  colour change and other animations stutter when they run together or when work is running in the background.
  Profile on a low-end device: move palette extraction off the main thread, stop running several animations at once,
  and use shorter animations.
- [ ] **8.2 Covers load late on detail screens** (line 16). **Behavior.** A detail screen's cover, single or stacked,
  appears late the first time it opens or after a favourite is added. Prefetch it from the list's already-loaded
  thumbnail and keep the stacked cover in the cache (`MediaThumbnailFetcher`, `PlaylistCoverImages`).

## Phase 9 - Translation

- [x] **9.1 Translate a video's subtitles** (line 18). **Feature.** **Done:** the captions panel's Add a language gets
  a video's subtitles in a language as its download would (`VideoCaptions`): its page's own in that language first,
  else its own subtitle (the one showing) translated, else the page's in another language translated, else, for a
  video with none anywhere, its speech transcribed with the user's Supadata or Groq key. Kept by Sona as a subtitle
  of its own, named by its language, timed as its source, shown at once, and backed up. Not offered in the Private
  Folder.
- [x] **9.2 Translate a song's lyrics** (line 18). **Feature.** **Done:** the lyrics sheet's options offer Translate,
  which rewrites the lyrics in the file in the chosen language, every line at its time (`LyricsTranslator`). Both
  use one translator (`TextTranslator`, which the download captions use too) and one language picker
  (`TranslateDialog`).
