# Listening stats: the system

One listening system, as built. The screen's design brief is
[LISTENING_STATS_DESIGN_PROMPT.md](LISTENING_STATS_DESIGN_PROMPT.md).

## What was wrong before

- `play_stats` keeps one row per song: a total and the last time played. It has no dates, so "this week" cannot exist.
- Playing a song twice shows it once in Recent.
- Listening time is measured in `PlayHistoryRecorder`, then thrown away.
- Recent and the play count follow different rules, so they can disagree.
- A video counts the moment it starts. A song counts after 80%.
- Settings, Listening stats shows fixed zeros and says a song counts after ten seconds, which is not the rule.

## The model

One record holds everything. Every number in the app, and the user's taste, is worked out from it.

| Record | Means | Holds |
| --- | --- | --- |
| Listen | One time something was played | item, when it started, the time zone, real time listened, whether it counted, whether it was a video, the share heard, whether the user asked for it, whether they skipped it |

| Word | Worked out as |
| --- | --- |
| Recently played | every item, by its last listen |
| Listening time | real time listened, added up |
| Plays | listens that counted |
| Your top | items by plays, replacing Most played |
| Taste | how much a song is liked, learned from its listens; only shuffle uses it and no number shows it |

## The rules

1. A listen starts when sound starts. A repeat is a new listen. A pause or a seek is not.
2. A song counts at half its length or four minutes of listening, whichever comes first. A video counts at once.
3. Time is real time: ten minutes at 2x speed is ten minutes. Time skipped by a seek is not listened.
4. A listen is saved when it starts and updated on pause, on ending and every 30 seconds, so a crash loses little.
5. A listen belongs to the day and hour it was where the user was.
6. With history paused, no listens are saved.
7. A collection the user does not count, such as sleep sounds, appears in Recently played but keeps no listens.
8. Removing an item from Recently played keeps its numbers. Removing it from Your top clears its counted plays, and
   keeps its listening time. Clearing history erases every listen, and so what taste learned from them, and keeps plays
   from before dates.
9. Deleting a file keeps its listening time and plays in the totals. It cannot be ranked.
10. The Private Folder's plays never enter any of this.

## Taste

Rule 2 is only for counting plays. Taste looks at every song listen, however short. Every number is in `Taste.kt`.

| What happened | What it says |
| --- | --- |
| Heard all of it, 70%, 60% | 1, 0.7, 0.6 |
| Heard less than half and skipped, though it came up by itself | from 0.5 down to -0.5 for a skip at once |
| Picked by hand, gone back to or repeated | 0.5 more, and never against it |
| Skipped within a day of being heard | nothing: tired of it, not disliking it |
| Three or more quick skips in a row | almost nothing: looking for a song |
| Paused, stopped or the app closed | only as much as was heard, never against it |

- A song's score is the average of its listens, not their total, so playing it more does not by itself raise it.
- Every song starts in the middle, with six listens' worth of that, so one skip barely moves it.
- A listen counts half as much after 180 days. Plays from before dates count as at most five full listens.
- A favorite starts higher, at 0.75 instead of 0.5. Its listens then move it, so favorites are told apart.

Shuffle stays random, and each song plays once a round. The most liked song is up to four times as likely as an unknown one
to come up, and the least liked a quarter as likely. A song heard in the last day comes later, and one artist is not heard
twice in a row while another is near. Videos and the Private Folder have no taste. Shuffle by taste, in Settings, turns
it off.

Giving love by hand was built and taken out: holding a heart for points asked the user for what listening already says.

## Moving over from today

- Additive only: one new table. `play_stats` stays, frozen, as each item's plays from before dates were kept.
- Old plays count in All time plays. They have no dates or time, so no other period includes them, and
  the screen says so once.
- Recent's order carries over from the last time each item was played.
- Nothing already counted is counted again or lost. Rule 2 applies to new listens only.
- Backups carry every listen. Restoring twice adds nothing twice. A moved file keeps its listens.

## What changes in the app

| Place | Change |
| --- | --- |
| `PlayHistoryRecorder`, `ListenHistory` | write one listen instead of two separate marks |
| `PlayStatsDao`, `LibraryRepository` | Recent, Your top and sorting read the new records |
| Most played | named Your top |
| Settings, Listening stats | opens the real screen instead of fixed zeros |
| Settings, Behavior | Pause and Clear history stay, and say what they cover |
| `TasteShuffle`, `QueueShuffleOrder` | every shuffle, and the song it starts with, is dealt by taste |
| Settings, Playback | Shuffle by taste |
| Backup, `TrackMoveDao` | carry the listens |

## Choices made while building

- Weeks start on Monday. A period is compared with the whole period before it.
- Coming back means a song left for 60 days or more.
- Backups leave out listens of files that are gone.
