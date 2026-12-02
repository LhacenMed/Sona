# Design prompt: Sona's Listening stats screen

Paste everything below into the design AI.

---

Design the Listening stats screen of **Sona**, an Android player for the music and videos stored on a person's phone. It answers:
*what have I been listening to, and what do I like most?* Everyday listeners use it, not analysts. It should feel personal
and be a pleasure to open, even on day one.

You choose the layout, sections, charts and order. Nothing below is a list of blocks to draw. Think through several
different directions first, tell me in a few lines which you picked and why, then design that one fully. Do not copy
another app's stats page or make a generic dashboard of cards. Cut any number that does not earn its place.

## How the system works

- **Listen:** one time something was played. It has the item, start time, real time listened, whether it counted as a
  play, and where it was played from (an album, a playlist and so on).
- **Play:** a listen that reached half the item's length or four minutes.
- **Listening time:** real time spent, added up. Skipped parts are not included.
- **Your top:** items ranked by plays.
- **History:** every listen, newest first, the same song as often as it was played.

## What people can do

- Choose a period: week, month, year or all time. Go back to earlier ones. Today's period is still in progress.
- See songs, videos or both.
- See how much they listened, and how it compares with the period before, when there is one to compare.
- See their top songs, videos, artists, albums and genres. Open any one, play it, or play a whole ranking.
- See when they listen: by day and by time of day.
- See what is new to them, and what they came back to, if you find it worthwhile.
- Read their History by day. Open, play or delete a listen. Select several to delete.
- Pause history, clear it, and choose which collections do not count (sleep sounds, for example).

## Facts to design around

- Everything is stored on the phone. No account, no friends, no online comparison.
- Plays from before this system have no date or time. They count in all-time plays only. Say so once.
- A deleted file stays in History under its old name, but cannot be played and is not ranked.
- Deleting a listen changes every number at once.
- Many songs have no artist, album, genre or cover. Names can be very long.
- A locked Private Folder exists in the app. Nothing from it ever appears here.

## States to design

First day with no listens; a single song played; a typical week; a heavy year; a past period; a period with nothing in it;
history paused; only old undated plays; loading without anything jumping when data arrives; selecting in History.

## Look and motion

- **Material 3 Expressive**, using its own shapes, type and components. Light, dark and pure black. Colors come from
  the theme, which can follow the wallpaper or the playing cover, so use color roles and never fixed colors.
- Font: **Bricolage Grotesque**, with even-width digits where numbers change. Arabic falls back to the system font.
- Content starts 16 dp from each side, on a 4 dp grid. Touch targets are at least 48 dp.
- A mini player floats at the bottom of the screen. Keep the end of the content clear of it.
- Clean, calm and clear. One thing leads each view; the rest is a step away. No walls of numbers.
- Motion is smooth, quick and interruptible: changing period moves what is there rather than reloading. Nothing bounces
  for show, loops, or makes people wait. Respect the reduced motion setting. It must stay smooth on a cheap phone.
- Charts are readable at a glance, say what they show in words, can be touched for detail, and never rely on color alone.
- Mirrors fully for Arabic. Time charts and playback controls stay left to right. Works at 200% text size, in landscape
  and on tablets.
- Plain, short words. A song is a "song", never a "track". Delete erases. Remove takes out of a list.

## Deliver

1. The direction you chose, and the ones you rejected, in a few lines.
2. Every screen and state above, phone first, then tablet, in light and dark, with one Arabic example.
3. How each thing opens, moves and responds, with timing.
4. Sizes, spacing, type and color roles, precise enough to build in Jetpack Compose.
5. Every word shown on screen.
