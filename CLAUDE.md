# Sona - working on this project

Read before writing anything. Most of this is what the code already does; it is here so it is known before the first
line, rather than found out afterwards.

## UI: the design system comes first

The app uses Material 3 Expressive. Before writing a control, look in `core/designsystem/.../component` and
`core/designsystem/.../theme/SonaComponentStyle.kt` for the app's own.

| Need | Use | Not |
| --- | --- | --- |
| Labelled button | Material's, with `shapes = buttonPressShapes()` | a button without `shapes` |
| Icon button | `SonaIconButton`, or Material's with `shapes = iconButtonPressShapes()` | `IconButton` without `shapes` |
| An icon-only button's name, seen as it is held | `Modifier.tooltip(label)`, which `SonaIconButton` and the players' controls have already; none where holding it does something of its own | Material's `TooltipBox` at the button |
| Several icon buttons | `SonaIconButtonGroup` | a `Row` of them |
| Buttons at the foot of a dialog or sheet | `actionButton` in `SonaActionButtonGroup` | `TextButton` in a `Row` |
| Dialog | `SonaDialog`; `SonaConfirmationDialog` to confirm an operation | `AlertDialog` |
| Selecting rows | `SelectionState` with `selectAllAction` and `toTopBarSelection`, `SonaListRow` or `Modifier.selectableRow`, `rememberDragSelection` | a checkbox or a delete button per row |
| Something tapped and also held for more | `Modifier.pressable` - a press moved away does neither | `combinedClickable` |
| Where a browser is | `SonaPathBar` | a title showing the path |
| Showing only a list's watched or unwatched videos | `WatchFilter` and its `WatchFilterDialog`, beside the list's sort | a filter of the screen's own |
| A list of rows | `SonaListRow`, in `section` where they are grouped | a hand-made `Row` |
| A settings-style row | `core/designsystem/.../component/settings/SettingsItems.kt`, in a `SettingsList` | a hand-made `ListItem` |
| Rows that only apply while the setting above them is on, or anything that opens and folds | `FoldingColumn`, right under what it depends on | `enabled = false` rows, or a hand-made `AnimatedVisibility` |
| A list's end clear of the mini player | `LocalBottomContentPadding` | a fixed padding |
| A tip on something people might miss | a `Tip` entry, `Modifier.tipAnchor` on its control and `rememberTipDone` where its gesture is done - the system decides when and how; anything open over the screen in the window calls `HoldTips()` | a hand-made hint, banner or first-run dialog |
| A screen's scrolling list or column | `FastScroller` around it, with `sectionAt` where it is sorted | a bare `LazyColumn` or `verticalScroll` |
| An icon | `SonaIcons` by meaning, a new one added there - the players' too | `Icons.Filled.X` in a screen, or a drawable drawn by hand |
| An action a sheet also offers | `OptionsAction`'s own label and icon; on a selection's bar, `SelectionOptionsHost`'s `barActions` | a hand-made `TopBarAction` copy |
| A slider | `SonaSlider` | Material's `Slider` with a `value` |
| The cover of a track that may be a video | `SonaTrackCover`, or `SonaHeaderCover` for the one a screen is about | `SonaCoverArt`, which cuts a video's to a square |
| Text the user reads | a string resource in the module's `strings.xml`, `<plurals>` for counts - see `docs/TRANSLATING.md` | a string literal |
| One of the app's own lists - Favorites, Recently played, Top | `BuiltInList`, named, drawn and seeded by its `title`, `icon` and `coverSeed`; a playlist named by `Playlist.title` | its name in a string, or a playlist's stored `name` shown |

`./gradlew checkExpressiveComponents` enforces the button and dialog rows, and every build runs it. Fix what it
reports by using the component above.

## How actions behave

- A dialog that offers an action also offers the way out, first: `Cancel`, then the action. An error or a notice has `OK` alone.
- Deleting is done on a selection, from the top bar, and confirmed with `SonaConfirmationDialog` - never a delete button in a dialog that does something else.
- Every dialog opens the same way: its icon centred over its title - or, in a short window, a phone on its side,
  both on one line with its buttons, so what it holds has the room. `SonaDialog` and `SonaConfirmationDialog` require
  both. The title names the action as the control that opened it does (`Delete playlist`, `Clear image cache`), with no
  question mark. The message says, in everyday words, what happens to exactly what was picked - one thing by its
  name, several counted by kind (`namedMedia`, `namedOrCounted`): `"Blinding Lights" will be permanently deleted from
  your device.`, `3 songs and 2 videos will be added to the end of "Road trip".` - and what stays. Never a question
  repeating the title.
- A row's tap opens it; a long press selects it, and a drag selects across its neighbours. Tapping while selecting toggles.
- A browser moves within one screen, with back going up a level, rather than opening a screen per folder.

## What the user sees

Sona is for everyday listeners. A screen shows what they came for; everything else is one step away, never in the way.

- One main action per screen or sheet, shown plainly. The rest goes in the options sheet (`OptionsAction`) or the
  overflow menu, not beside it.
- A setting exists only where people really want different things, and its default is what most want, so the app
  works untouched. A rarely changed setting sits one level down, behind a navigation row.
- Labels are short and plain: a verb for an action (`Save`, `Delete`), a noun for a place (`Downloads`). A summary is
  one line saying what changes for the user, never "Allows you to" or "Enable this to". Formats, codecs and API
  names stay off the first level a user sees.
- Every screen lines up the same way: content starts `SonaComponentStyle.ContentHorizontalPadding` from the edge,
  items sit `SonaComponentStyle.ItemSpacing` apart, and every other padding and gap is on the 4 dp grid (2 dp only for
  a hairline). Component sizes follow Material's own. A size used in more than one place gets a name in
  `SonaComponentStyle` rather than a repeated number.
- A phone on its side is as good a screen as one upright: what is centred upright stays centred in its half, nothing runs
  off the short height or lies over something else, and everything stands clear of a cutout together - the screen's frame
  sees to the screens, `WindowInsets.safeDrawing` to what lies over them.
- A line stands where the app's lines start, whatever language it is written in: an Arabic title over an English name.
- An icon-only control has a `contentDescription`, and every touch target is at least 48 dp.
- Every screen mirrors in a right-to-left language: place with `Start`/`End` and `placeRelative`, never `Left`/`Right`,
  and turn horizontal motion with the layout direction. What runs in time or by number stays left to right in every
  language - media playback (its controls, seek bars, times, a queue's covers and their swipes) and number pads: wrap it
  in `LeftToRight`.
- Songs and videos are set side by side, never in a screen of their own: Appearance holds how each player looks
  (the music player's, then the video player's), Playback how both behave - their sound, gestures and what they do
  as they start and stop. The two players share their measures through `PlayerControls`.

## Words

One thing has one name, the same on every screen. Before writing a label, find what the app already calls it.

A row, button or menu entry that opens something is named exactly as what it opens - a screen by its title, a dialog
by its title - read from that screen's own string, never a copy of it: a settings category takes its name from its
screen's `titleRes`.

| Say | For | Not |
| --- | --- | --- |
| song | an audio file in the library (`Track` in code) | track |
| video | a video file | clip |
| item | a song or a video, where either can be meant: a selection, a playlist, a picker. Better still, no noun: `Deleted`, `Plays next` | track |
| Private Folder | the locked collection (`vault` in code) | vault, hidden folder |
| Delete | erasing something for good: a file, a playlist, a backup | Remove |
| Remove | taking something out of a list, a queue or a setting, the thing itself kept | Delete |
| Clear | emptying a whole store at once: a history, a cache, every cookie | Delete all |

- A string's name is `<prefix>_<what>`, with one prefix per module or screen: `download_`, never `downloads_` beside it.
- Before adding a string, search every `strings.xml` for the same text. A word more than one module uses - `Save`,
  `Cancel`, `OK`, `Close`, `Try again` - is defined once in `:core:designsystem` and reused from there.
- An existing string is never renamed: its translations are kept under its name.

## Code

- Name things for what they mean to the user or the domain, never for how they are built, and keep that name from the
  database to the screen.
- A file's suffix says what it is: `Screen`, `ViewModel`, `Sheet`, `Dialog`, `Row`, `Settings` (a store in
  `:core:datastore`), `Dao`, `Entity`, `Repository`, `Worker`.
- `Sona` prefixes the app's own version of a general control (`SonaDialog`, `SonaIconButton`, `SonaListRow`). A
  composite piece is named for its role (`SettingsSwitchItem`, `DetailHeader`).
- One source of truth: a rule, value or behaviour lives in one place, and everything reads it from there, so changing
  it is one edit. A shared definition is added only where it removes duplication that exists, or that the change
  needs.
- A comment says why, in a line or two. No KDoc that repeats its declaration's name (`/** The short hash. */` on
  `sha`). Existing comments stay as they are unless the code they describe changes.
- A constant is named in SCREAMING_CASE: `const val MAX_ATTEMPTS = 3`.
- No warning is left behind. Every compiler warning fails the build, and `scripts/inspect.py` - run by the pre-commit
  hook (`git config core.hooksPath scripts/hooks`) - fails on any the editor's inspections show. One is silenced only
  where it truly does not matter: with `@Suppress` and a comment saying why, on the code itself, or for the whole
  project in `.idea/inspectionProfiles/Project_Default.xml`, with its reason.
- Code that suspends catches with `runSuspendCatching`, never `runCatching`, which would swallow the coroutine's
  cancellation.

## Data

The app is live, so a schema change needs an explicit additive migration: the destructive fallback would erase users' data.

## Screens and modules

- A screen is a `Screen` (a `data object` or `data class`) opened with `LocalNavigator.current.go(...)`. The app is one
  activity: its screens lie in one `ScreenStack`, drawn by `ScreenStackHost` in `core/navigation/.../stack`, each with its
  own view models, lifecycle and saved state. Another activity is only for what Android asks one for: what opens over
  another app, and Android's pop-up.
- Over the screens lie the layers there is one of: the music player - a screen with none of it says `hasPlayer = false` -
  and over it the video player, `VideoPlayerLayer`. A screen opened from either has it step aside; as that screen closes, a
  video that filled the window fills it again, while the player stays the mini player until it is opened.
- A video floats in the pop-up `VideoPopupStyle` says, the same one in the app and over other apps. Android's, the default,
  is always a window whole, so the video plays in one of its own, `VideoActivity`: seen through, never animated by Android,
  the app's window beneath drawn by its moves - `VideoPlayerWindow.shown`. Sona's own floats over the screens in their
  window, and over other apps in a `SonaOverlayWindow`. The two are never mixed for one video.
- One back gesture, `BackGesture`, moves all that is gone back from: a screen in its `Stage`, the full video in its
  `LayerBack`, with what lies below drawn as it is uncovered. Its `BackMotion` is the way the thing came in: `SLIDE` from the
  side, `DROP` from the foot. Whatever comes up over the screens sets them back a little, and forward again as it leaves:
  `setBack`. Nothing answers the system's gesture with a motion of its own.
- A screen under another stays composed, its lifecycle stopped. What it asks of the window they share - the display kept
  on, a dialog of its own making - it lets go of while `LocalScreenCovered`; `SonaDialog` and the sheets already do.
- `:feature:debug` exists only in debug builds. Nothing outside it may depend on it; it is reached through
  `core/navigation/.../DebugTools.kt`.

## Files and folders

A module reads like a table of contents: open its folder and see its parts, each named for what it is to the user.

- A module's root holds only what ties it together - its entry point, its screen or shell, its view model and the
  measures every part shares. Every part with more than one file gets a folder of its own, named for that part:
  `player/lyrics`, `player/queue`, `player/miniplayer`. A part of a part nests inside it: `player/lyrics/share`.
- A new file goes in the folder of the part it belongs to; a new part with a second file starts its own folder. Never
  leave related files loose beside unrelated ones at a root.
- Folders are named for the part, never for how it is built: `cover`, not `swiper`; `controls`, not `widgets` or
  `utils`. No `common`, `misc` or `helpers` folder - a piece shared by two parts lives with the one that owns it, or
  in the module's root when it is truly the module's.
- One way of doing a thing: when a part is replaced, the old one is removed with every setting, string and file only
  it used - not kept beside the new one as a second version.

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

Rules:

- When graphify-out/graph.json exists, run `graphify query "<question>"` before your first grep, search or source-file read for a codebase question, and put this rule in every subagent prompt that explores code. Read raw files only for lines the graph or an earlier read already located. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. When the answer is under a Markdown heading, `graphify section "<heading>"` prints that section's text, so the .md need not be opened. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
- A committed graphify-out/graph.json is rewritten whole on every build, so a large diff to it in a pull request is expected. Do not flag it as churn or suggest skipping the graph rebuild or its hooks.

## Work strictly within the scope of my current request:

- Inspect only files directly relevant to this feature.
- Do not revisit unrelated previous tasks or modify unrelated components.
- Avoid repeatedly reading the same files or polling build logs.
- Do not run broad test suites unnecessarily. Run the smallest relevant tests once.
- Do not launch subagents or additional reviews unless genuinely necessary.
- Before expanding the scope, explain why and ask for approval.
- Keep tool usage and context consumption efficient.
- Stop once the requested changes are implemented and verified.
