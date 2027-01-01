# F3-171 — A modern look for the editor, with colour themes

- Status: Ordered by the developer on 2026-12-26 ("beautiful and modern", "similar to modern game engine editors", "multiple color
  themes") to be built without waiting for approval; implemented 2026-12-26, not reviewed yet
- Phase: 7, later
- Module / package: `ember-editor`; `ember-devtools` (`Tones`, `Icons`)
- Depends on: F3-118 (workspace)
- Tasks: I3-1260
- Requirements: ED-300 to ED-303, in `EDITOR_REQUIREMENTS.md`, section 5.16

## Goal
The editor looks like the editors of today's game engines: quiet panels, one accent colour, icons, letters that are easy to read.

## Scope
1. **Six themes:** Ember (the first), Graphite, Midnight, Forest, Daylight (light) and High contrast. *Window > Theme*, and by name in
   the search (F3). Remembered for all projects. Changed at once, without a restart.
2. **Letters of the system:** Segoe UI on Windows, San Francisco on macOS, Noto, Ubuntu or DejaVu on Linux. They are read from the
   system and not copied, so nothing is downloaded and no licence is touched. ImGui's own letters where there are none, or when
   *Window > Letters of the system* is off.
3. **Icons** from Windows' icon font, for the toolbar and the hierarchy. Elsewhere the words stand alone.
4. **Toolbar** of icons in groups. What is on is tinted; only *Play map* has the full accent.
5. **Start page** with a card for each game and demo.
6. **Words with a meaning** (problem, warning, good, note) are readable on dark and light.

## Non-goals
Themes made by the user; icons for macOS and Linux; the look of the games' own user interface.

## API sketch
```java
record Theme(String id, String name, boolean light, int back, int panel, ...) { static final List<Theme> ALL; void apply(); }
enum Tones { PROBLEM, WARNING, GOOD, NOTE; void text(String); void push(); int color(); }
enum Icons { SAVE, UNDO, ...; String before(String text); String or(String text); }
```

## Acceptance criteria
| # | Criterion | How |
|---|---|---|
| 1 | Text has a contrast of 4.5 or more on every ground of every theme, quiet text 3.5 | `ThemeTest` |
| 2 | The theme and the letters are the same at the next start; an unknown theme gives the first | `ThemeTest` |
| 3 | Every theme, 150 % and ImGui's own letters are photographed without a problem | `runChecks -Ppart=look` |
| 4 | The editor works as before | the other editor checks |

## Implementation notes (2026-12-26)
- `Theme` makes ImGui's 60 colours out of ten. `Look` has the letters and sizes.
- The colours that were written into 25 classes are now `Tones`.
- The plan of a dungeon and the shader graph keep a dark ground in every theme: their colours are made for it.
- The title bar of the window is the system's; it was left alone.
- The letters were 13 pixels high and all equally wide; they are 16 now, but narrower, so about as much fits.

**After all editor checks (2026-12-26)**
- Rows are higher and the panel *Greybox* is a new tab, so the scripted clicks of `EditorChecks` (parts `guide`, `assets`, `code` and the
  default run) have new positions. The house of guide chapter 07 is built, won and guarded by them again; its three pictures are new.
- The strip with the steps and *Collide* was wider than the scene view beside a running game and lay over other panels. In a narrow view it
  now has two or three lines.
- *Show* in a low asset browser left the asset half cut off; it is in the middle now.
- Checks with `-Phidden=true` run at 20 to 30 fps: the main thread waits in `glfwSwapBuffers` (24 of 25 samples) while the graphics card is idle.
  The driver slows a window that nobody sees; the frames of the engine take about 1 ms.
