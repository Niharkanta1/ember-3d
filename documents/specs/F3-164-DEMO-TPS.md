# F3-164 — `demo-tps`: a third-person shooter on the desktop

- Status: Implemented 2026-12-25 (approved 2026-12-23); not played or reviewed by the developer yet
- Phase: 10
- Module / package: `demos/demo-tps`
- Depends on: F3-153 to F3-162, F3-117 (level scenes), F3-083 (levels of graphics)
- Tasks: I3-1710

## Goal
The first half of the exit gate: one level that shows the semirealistic look and is played with cover and aiming.

## Scope
- **The level "Dry Dock":** a shipyard in the evening. A yard with containers, a hall with 60 lamps, an office with a
  view over both. Made by script, then open to changes in the editor.
- **Look:** sky light and probes, four cascades, lamps with shadows, occlusion, bloom, wet ground, bullet holes.
- **Play:** 10 to 15 minutes. Reach the hall, open the gate, hold the yard, get out. Three weapons, grenades.
- **Enemies:** three squads with the roles of F3-130, and a heavy one with a shield who has to be gone round.
- **Screen:** cross, ammunition, health by colour at the edge, hints. Menu with graphics settings that can be changed
  while playing: level, `samples`, shadows, occlusion, exposure, motion blur, field of view.
- **Saving** at three points. English and German. Mouse and keys, pad.
- **Scripted runs** `tour` (a camera flight), `fight`, `play`; `tools/dev-scripts/desktop-budgets.sh` reads GPU and CPU
  times.

## Non-goals
A phone version, a story, several levels, playing together.

## Budgets
Reference PC, 2560 x 1440, `HIGH`, runs `tour` and `fight`: 99% of the frames within 16.7 ms, none over 33 ms after
loading; GPU at most 8 ms and CPU at most 6 ms (median). Loading at most 8 s. At most 3 GB on the graphics card. The
processor's own Radeon at `LOW` and 1280 x 720 is measured and written down, without a limit.

## Acceptance criteria
1. A script plays the level from start to end without a window, and once with one.
2. A scripted player who uses cover wins; one who stands in the open loses.
3. The map opens in the editor without problems, and F5 plays it.
4. Each graphics setting can be changed while playing and changes the picture; `LOW` halves the GPU time at least.
5. The budgets, or the misses written down.
6. The developer has played it once, and what they say is in the notes.

## Tests
`DockTest` (1, 2), the editor check part `tps` (3), `GraphicsMenuTest` (4), the runs (5).

## Risks and questions
- The look depends on the answer about people in F3-160.
- **Proposed default:** the evening, as low sun and lamps show all of the phase at once.

## Implementation notes (I3-1710, 2026-12-25)
**Made.** `demos/demo-tps` and its level, the Dry Dock: 640 objects, made by `make_dock.py` from the pieces, surfaces and
people in `demos/fps-common`. The script-driven player, the frame times and the weapons in hand are in `fps-common`, as
`demo-fps-hd` uses them too. Editor check parts `make-tps` (bakes the navmesh) and `tps`.

**Deviations**
1. `DockTest` plays up to three games and needs one won. The fight depends on the timing of two sides; of ten scripted
   games eight were won (160 to 269 s) and two lost, and none got stuck.
2. The scripted game takes about 4 minutes. That a person needs 10 to 15 has not been tried.
3. People, weapons and level pieces are made by script (default of F3-160).
4. The window run of criterion 1 and the settings of criterion 4 are also checked by
   `gradlew :demos:demo-tps:desktop:runTpsChecks`.

**Checked**
| Criterion | Result |
|---|---|
| 1 | `DockTest`; `runTpsChecks` in a window |
| 2 | `DockTest` |
| 3 | Editor check part `tps`: passed |
| 4 | `GraphicsMenuTest`, `runTpsChecks`; `tour` on the GPU 5.2 ms at `HIGH`, 2.1 ms at `LOW`, both at 2560 x 1440 |
| 5 | Below |
| 6 | Open: the developer |

RTX 4070, 2560 x 1440, `HIGH`, in ms:
| Run | Median | 99% | Longest | GPU median |
|---|---|---|---|---|
| `tour` | 5.2 | 7.0 | 8.0 | 5.2 |
| `fight` | 5.0 | 7.5 | 9.7 | 4.8 |
| `play`, a whole game | 6.2 | 8.1 | 22.7 | 6.2 |

Two earlier runs had one long frame each, spent on the graphics card: a `fight` 482 ms, a `play` 41 ms. Neither came
again in three later runs, and the cause is not known. Loading takes 4.6 to 4.7 s (budget 8). The graphics card holds about 0.8 GB more while it
runs (budget 3), read from `nvidia-smi` every 1.5 s during `fight`.

**Not measured:** the processor's own Radeon, whose driver reports an error on this PC.
