# Writing release notes

Every stable release gets notes written for the people who use Sona, not gathered from commits alone. They reach the
app's update sheet and the GitHub release, so they are the one place most users hear what changed. This page is how
they sound. [RELEASING.md](RELEASING.md) is how they get there: `./scripts/release.sh --notes-file <file>`.

## Which shape

| The release holds | Its notes |
| --- | --- |
| Something new users will notice: a feature, a redesign, a setting | The full notes below: a title, a hello, sections, thanks. |
| Only fixes, or one small change | The commits' own notes are enough: `### Fixed` and its lines, nothing around them. |

The version decides nothing: a patch with new things in it gets the full notes.

## The full notes

```markdown
# Sona 1.12.3 is here! 🎉

Hello again! One or two sentences on what this update is about, in the order it matters to people.

## 🎵 A section per theme

- **A short name for the change.** What you will see, and where to find it, in a sentence or two.

## 🐛 Fixed

- What works now, said as it works now.

## 💙 Thank you

Thanks, and how to reach us.

Enjoy the update!
```

- **Title**: `# Sona <version> is here! 🎉`, always.
- **Hello**: one short paragraph. `Hello again!` and then what the update is about, the biggest change first. When
  something went wrong for people - crashes, lost settings - say sorry here, plainly, and say what was done.
- **Sections**: one per theme, its heading one emoji and a few words: `## ❤️ Sona learns what you love`,
  `## ✨ More to enjoy`, `## 📚 New for your library`, `## 🎬 New for your videos`. Group by what people do (listen,
  watch, browse, download), never by module. A small update can have a single `## ✨ What's new`.
- **Fixed** is always `## 🐛 Fixed`, last of the changes. **Removed** things go in the section they belong to, said
  kindly: what took their place.
- **Thank you** is always last: a line of thanks, then `Email us, open an issue, or start a discussion on GitHub. We
  read everything.` and `Enjoy the update!`

## Each line

- **Start with a bold name, ending in a full stop**: `**Instrumental breaks.**`, `**Your top, truly yours.**`. Two to
  five words, saying the change, not the feature's internal name.
- **Then what people see**, in one or two plain sentences: `Hold the repeat button, choose a number, then choose what
  happens after.` Say where to find it: `in Settings > Playback`, `from a song's options`.
- **Talk to them**: "you" and "your". Sona is "Sona" or "we", never "the app".
- **Say what it does, not how**: no codecs, APIs, libraries, file formats, class names or Android versions, unless
  people need one to know whether it reaches them ("on Android 13 and newer").
- **Use the app's own words**: song, video, item, Private Folder, Delete, Remove, Clear - as
  [CLAUDE.md](../CLAUDE.md#words) names them - and every setting and screen by its title in the app.
- **A fix says what works now**: "Removing a song while it plays no longer crashes Sona.", never "Fixed a crash".
- **Short and warm, never loud**: no "amazing", "huge", "game-changer", and no more than one emoji per heading.
- **Credit people**: a change someone asked for or reported links their issue: `(thanks for reporting it, #19)`.
- **Something people must know first** - a library read again, a setting moved - gets its own line where it
  belongs, said once and calmly.

## Before releasing

1. Read every commit since the last stable release: `git log v<last>..dev`. Each one users can notice gets a line;
   the rest stay out.
2. Write the notes to a file, in the shape above.
3. Release with them: `./scripts/release.sh --notes-file <file>`. `CHANGELOG.md` keeps the commits' own lines; these
   notes are what people read.
