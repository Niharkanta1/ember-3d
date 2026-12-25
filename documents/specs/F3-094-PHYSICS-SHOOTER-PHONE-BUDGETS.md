# F3-094 — Phone budgets for the physics shooter

- Status: Done 2026-12-25 (I3-980): measured in full on the phone; two limits changed with the developer's word. Approved by the developer 2026-12-18 with the
  rest of Phase 5b's specs (F3-076 to F3-094), every proposal as written
- Phase: 5b
- Module / package: the game (`games/<name>`), and fixes in whichever module a measurement points at
- Depends on: F3-052 (Phase 4's phone budgets, the profile build and overlay), F3-083 (graphics levels), F3-091 to
  F3-093; every budget written in F3-076 to F3-090
- Tasks: I3-980

## Goal
Measure the **whole game on the phone in release builds**, three times each, against the budgets the specs set; fix
what misses or, where a fix is not worth it, lower the graphics level's values with the developer's agreement; and
**write the limits by graphics level into the specs**, so later sectors and games know them.

## Scope
- **Builds:** release and profile (F3-052: as release, signed with the debug key, with the overlay). Every number below
  from release or profile, three rounds each on the developer's phone (the one used since Phase 4), at `MEDIUM`, and a
  shorter check at `LOW` and `HIGH`.
- **Scripted runs** (no hands, input from a script as in earlier phone runs):
  1. **Walk** through the sector from the start to the boss's arena along the paths, jumping the passages (streaming,
     ground, cover, water, props, no enemies);
  2. **Fights:** three area fights at the enemy limit (24), with explosions, breaking and ragdolls;
  3. **The boss** fight with its barrels and platforms;
  4. **Standing still** in the densest jungle area, behind trees (the see-through window).
- **What is measured** (the overlay's numbers and the engine's counters, logged):
  - frames: median, 95th percentile, share over 20 ms, worst;
  - the physics step: median and worst; moving bodies at once; ragdolls at once;
  - making areas: worst step of each kind (heights, mesh, collision, scatter, cover, places, grid);
  - draw calls, culled objects; memory (resident, Java heap) at the start and after the run;
  - saving and loading times.
- **The budgets** (from GD3-002 and the specs):

  | At `MEDIUM` on the phone | Budget |
  |---|---|
  | Frame, by display times (2026-12-25) | 60 fps median (≤ 16.7 ms), at most 1% over 20 ms, worst ≤ 50 ms outside loading |
  | Physics step | ≤ 3.5 ms median with 150 moving bodies and 3 ragdolls (S3-09) |
  | Making an area | every step ≤ 2.5 ms (2 ms, S3-10, until 2026-12-25) |
  | Moving bodies / ragdolls / enemies | 150 / 3 / 24 at once |
  | Draw calls | ≤ 250 (S3-07) |
  | Memory | no growth over a 10-minute run beyond 5 MB |
  | Saving / loading a save | ≤ 5 ms / ≤ 50 ms |

- **Fixes:** a miss is first traced (overlay, counters, a profile capture) and fixed in the module at fault with its
  own test, inside this task if small, or as a proposal for a task if not. Where the fix is a lower setting, the
  developer agrees before it is set.
- **Writing it down:** a table of limits by graphics level in this spec and in F3-083, and each spec whose budget was
  measured gets its number in its notes.

## Non-goals
- Other phones than the developer's (the API 29 emulator is started once to see the game starts, not measured).
- Battery and heat over long sessions (noted if seen).

## User-facing behaviour
The game runs smoothly on the phone at its default level, also in fights with blasts and ragdolls.

## API sketch
No new API. If a counter the scripts need is missing (for example ragdolls at once), it is added to the overlay's
debug line (`ember-devtools`), not to public API.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** n/a.
- **Names:** n/a.
- **Units and conventions:** milliseconds, megabytes.
- **Per-frame calls:** the counters cost no allocation (as F3-052's overlay).
- **Cost:** n/a.
- **Internal state:** n/a.
- **Misuse:** n/a.

## Data model
Logs of each round kept beside the spec as text (no personal data; captures viewed before they are kept, only the
game's own screen).

## Dependencies
`tools/dev-scripts/` for phone runs (its README).

## Lifecycle/resource ownership
n/a.

## Error handling
n/a.

## Performance considerations
This task is the measurement; its budgets are the table above.

## Worked example
A round's summary line as written into the notes:
`walk, MEDIUM, round 2: frames 15.9 / 18.2 / 0.4% / 31 ms; physics 1.9 / 3.1 ms; area steps ≤ 1.8 ms; calls ≤ 141; memory +0.6 MB`

## Acceptance criteria
1. All four runs measured three times at `MEDIUM` on the phone, and once at `LOW` and `HIGH`; the table is in the
   notes with every number.
2. Every budget above met at `MEDIUM`, or the developer has agreed to the changed value and it is written down.
3. The limits by graphics level are in F3-083 and here.
4. No regression in Ember Shooter's budgets (F3-052's run, once).

## Tests
The scripted runs (their scripts kept in the game's dev folder); any fix's own unit test.

## Risks/open questions
1. **The ground's pixels** (S3-11) are the largest unknown; F3-083 measures them first, so this task should find the
   frame already near the budget.
2. **Ragdolls and explosions together** may push the physics step over 3.5 ms in the worst frames; ragdoll limits by
   level are the lever.

## Implementation notes (I3-980, 2026-12-20; part 1: the runs)
**The runs** (`games/tumble-valley`, package `scene`, dev and profile builds only). `DevRun` names the run, its
graphics level (for that run only, not written to the settings), whether the game quits after it and the minutes of a
long run. A pilot drives the salvager, who takes no damage outside the walk; the area fights of the game are off and
the arena is open, as in F3-091's walk. Seed 7 throughout.
- `walk` — F3-091's `WalkPilot`: the safe place to the arena along the paths, jumping the passages.
- `fights` (`FightPilot`) — the three deepest areas of different themes, neither the safe one nor the boss's: the
  salvager is held at the area's middle for 3 s while it is made, then the enemy limit (24) of the theme's mix comes at
  once from 8 to 13 m around; the salvager shoots the nearest with each weapon in turn, three seconds each and filled
  up, so there are pellets, grenades, rail shots, broken props, exploding barrels and ragdolls; a fight ends when all
  are down or after 40 s. With `minutes`, round the three areas until that time (the 10-minute memory run).
- `boss` (`BossPilot`) — `ForemanPhasesTest`'s scripted fight: into the arena, the rack barrels shot as they pass the
  Foreman until its armour opens, then the east lift and the Foreman's shoulders; ends when it falls or after 240 s.
- `still` (`StillPilot`) — each forest area is visited to count its trees within 24 m of its middle; in the one with
  most, the salvager stands 1.6 m behind the tree nearest its middle, seen from the camera, so the see-through window
  is open over the densest cover, for 30 s. Tumble Valley's forest is the spec's "jungle".
Only the part after reaching and making an area counts (`RunPilot.measuring`). In headless tests (`RunPilotsTest`):
the fights bring 24 at once in each of areas 10, 6 and 2 (72 in all, all down, 37 grenades); the boss run beats the
Foreman in 79 s with 4 rack barrels; the still run stands behind a tree in area 1 (16 trees).

**The meter** (`BudgetMeter`, nothing allocated while measuring): each counted frame's time from the backend; each
physics step, timed by two marker systems around `PhysicsSystem` (no new engine API); the most moving bodies
(`Physics.awakeCount`), ragdolls, enemies (the Foreman counted), render calls and culled objects in a frame; the worst
step of each kind of area making (`ValleyWorld.worstSteps`, new); the Java heap and native heap, and the resident
memory from `/proc/self/statm` where it can be read (Android, Linux), at the start and the end; at the end a save,
timed from making the game's state (with `WorldState.capture`) through `ValleySave.encode` to its JSON text, and its
loading from parsing the text through `ValleySave.decode` (new, public) to loading the flags. The store's file is not
written, so the player's save is untouched; writing a file of under 1 KB is left out of the time. A run logs three
lines under `budget` and hands them to the launcher, which appends them to `budget-runs.txt` (the app's external
files folder on Android, the working folder on desktop; the game module itself writes no files, ARCHITECTURE rule 9): the summary in the worked example's form, the details, and the budgets missed against the
`MEDIUM` table (memory growth only for runs of 10 minutes or more).

**Starting them.** Desktop: `gradlew :games:tumble-valley:desktop:run --args="--seed 7 --run fights --level medium
--exit"` (`--walk` is still `--run walk`; `--minutes <m>`). Android (debug and profile): `adb shell am start --el
seed 7 --es run fights --es level MEDIUM --ef minutes 0 --ez exit true -n
dev.ember3d.games.tumble/.android.AndroidLauncher`. The phone rounds: `games/tumble-valley/dev/phone-budgets.sh
[rounds] [serial]` installs the profile build and makes 3 rounds of the four runs at `MEDIUM`, one of each at `LOW`
and `HIGH` and the 10-minute fights, keeping each round's lines in `specs/F3-094-runs/` (`ONLY="walk boss"` for some
runs only). Ember Shooter's F3-052 run (criterion 4) is made as before.

**Desktop** (RTX 4070, seed 7, MEDIUM; not the budget, which is the phone's): frame median 5.6 ms in each run (the display's
refresh), none over 20 ms except the worst below.
- walk: 3084 frames; physics 0.05 / 0.73 ms; area steps <= 1.11 ms; calls <= 36; moving bodies <= 51; all met.
- fights: 3 fights in areas 10, 6 and 2, 72 enemies, all down; physics 0.11 / 0.54 ms; moving bodies <= 82, ragdolls
  <= 3, enemies <= 24; calls <= 61; worst frame 69 ms; area step `upload` 4.77 ms.
- boss: the Foreman beaten after 69 s (two runs alike); physics 0.06 / 1.18 ms; moving bodies <= 85; calls <= 62;
  worst frame 650 and 655 ms.
- still: 30 s behind a tree in area 1 (16 trees); physics 0.04 / 0.11 ms; calls <= 34; area step `upload` 5.78 ms.
- a save of 820 to 1071 bytes in about 0.5 ms, loaded in under 0.1 ms.

**Found on desktop, for part 2:** (1) the ground's `upload` step reaches 4.8 to 5.8 ms against the 2 ms area step, so
it may need splitting across frames; (2) one frame of the boss run takes about 650 ms, in the same place in both runs,
to be found with the phone's numbers; (3) in the boss run, entity 1048677 gets no physics body because its Transform
has a number that is not finite, logged at the run's start, when the salvager is put straight into the arena; it
does not happen in the walk or in headless tests, and is to be traced as a fix of its own. The memory growth on desktop
counts the Java heap only (the native heap there is the Java heap again).

**The desktop findings traced and fixed (2026-12-20):**
1. *The `upload` step* was not the upload: timed by parts, interleaving and copying a ground mesh of 4,485 or 8,773
   vertices took 0.05 to 1.2 ms, but creating the GL mesh for a pool slot made while playing took 4.2 to 5.5 ms, the
   same in two runs, for the valley's two-cell areas and those of the sectors around it, which the streamer also loads.
   `GroundBuilder.prepare(areas, samplesX, samplesZ)` now makes slots of any size behind the loading screen (the old
   `prepare(areas)` is the one-cell case), and `ValleyWorld` prepares as many of each size as its sector and the eight
   around it have, at most 16. The still run's `upload` fell from 5.78 to 0.12 ms and every area step is within 2 ms
   (the slowest 1.95 ms, `spawn`). Test: `GroundBuilderTest.largerAreasArePreparedBySizeOnce`.
2. *The 650 ms frame* was the boss run's first measured frame, whose time is the valley's loading before it; the walk
   run does not measure its first frame, the boss run did. `BudgetMeter` now leaves the first frame after `start()`
   out of the frame times (its counts still count). Test: `BudgetMeterTest` feeds a 675 ms first frame. With that
   out, two boss runs still had a frame of 85 and 89 ms; the pieces' `ember.dissolve` variant was compiled at the
   first break (66 ms), so `ValleyScene` now warms it up with hidden pieces (7 variants instead of 6). The boss run
   after it: frames 5.6 / 5.6 / 0.0% / 34 ms (the 34 ms frames are the two after the loading), physics 0.06 / 1.07 ms,
   area steps within 1.08 ms, all budgets met. Whether a frame of 85 ms comes back is for the phone rounds to show.
3. *Entity 1048677* was a gate barrier of the Foreman's arena: put straight into the arena, the salvager starts the
   fight before the ground outside its gates is made, and `Math.min(NaN, gate)` stood the barrier at a height that is
   not a number, so it got no body. It could happen in play too whenever a fight starts before the ground outside a
   gate is made. `GateBarriers` now stands a barrier at the gate's height where the ground outside is not made (as
   `ArenaGate` already did). Test: `AreaFightsTest.whereTheGroundOutsideIsNotMadeTheBarriersStandAtTheGatesHeight`.

**The phone rounds (the developer, 2026-12-21; profile build, seed 7; the lines in `F3-094-runs/before-fixes/`).** Frames are
median / 95th percentile / share over 20 ms / worst. "Steps over frames" is the physics steps run beyond one a frame:
with the 60 Hz step it is about the number of 60 Hz frames missed.

| Run | Frames | Steps over frames | Physics median / worst | Area step: place; slowest other, ms | Bodies / ragdolls / enemies | Calls | Save / load, ms |
|---|---|---|---|---|---|---|---|
| walk MEDIUM r1 | 16.7 / 19.6 / 2.9% / 39 ms | 1 of 990 | 0.59 / 4.37 ms | 1.44; ground check 1.32 | 28 / 0 / 1 | 39 | 1.06 / 0.20 |
| walk MEDIUM r2 | 16.6 / 19.2 / 2.4% / 36 ms | 1 of 990 | 0.65 / 2.37 ms | 1.75; collision 1.55 | 28 / 0 / 1 | 39 | 1.45 / 0.25 |
| walk MEDIUM r3 | 16.7 / 19.3 / 3.1% / 27 ms | 1 of 991 | 0.66 / 2.95 ms | 1.62; heights 1.72 | 28 / 0 / 1 | 39 | 1.14 / 0.61 |
| fights MEDIUM r1 | 16.8 / 20.8 / 7.8% / 70 ms | 5 of 4883 | 0.93 / 4.59 ms | 6.77; collision 2.23 | 66 / 3 / 24 | 62 | 2.13 / 0.36 |
| fights MEDIUM r2 | 16.8 / 20.8 / 7.4% / 55 ms | 3 of 5553 | 0.82 / 4.08 ms | 9.83; collision 2.00 | 66 / 3 / 24 | 61 | 1.68 / 0.29 |
| fights MEDIUM r3 | 16.8 / 21.4 / 9.8% / 60 ms | 5 of 5342 | 0.87 / 8.66 ms | 7.38; collision 2.28 | 89 / 3 / 24 | 61 | 1.68 / 0.31 |
| boss MEDIUM r1 | 16.9 / 20.9 / 8.2% / 72 ms | 6 of 3662 | 0.55 / 2.92 ms | 1.66; plan 1.01 | 85 / 2 / 11 | 62 | 0.56 / 0.13 |
| boss MEDIUM r2 | 16.9 / 20.9 / 9.6% / 71 ms | 4 of 4100 | 0.63 / 3.06 ms | 2.63; collision 1.47 | 72 / 2 / 11 | 64 | 0.56 / 0.14 |
| boss MEDIUM r3 | 16.9 / 20.9 / 8.0% / 71 ms | 3 of 3665 | 0.62 / 3.49 ms | 2.55; collision 1.55 | 85 / 2 / 11 | 62 | 0.68 / 0.15 |
| still MEDIUM r1 | 16.6 / 18.4 / 0.4% / 23 ms | 0 of 1800 | 0.61 / 1.94 ms | 2.35; heights 1.10 | 3 / 0 / 0 | 34 | 1.42 / 0.29 |
| still MEDIUM r2 | 16.6 / 18.2 / 0.4% / 22 ms | 0 of 1800 | 0.61 / 3.12 ms | 2.43; collision 1.80 | 3 / 0 / 0 | 34 | 1.36 / 0.26 |
| still MEDIUM r3 | 16.6 / 18.3 / 0.6% / 22 ms | 1 of 1800 | 0.61 / 1.59 ms | 2.42; collision 1.76 | 3 / 0 / 0 | 34 | 1.04 / 0.35 |
| walk LOW r1 | 16.7 / 19.3 / 3.3% / 30 ms | 0 of 989 | 0.55 / 3.12 ms | 4.50; collision 1.82 | 28 / 0 / 1 | 38 | 1.83 / 0.12 |
| fights LOW r1 | 16.9 / 22.7 / 13.8% / 69 ms | 7 of 4819 | 0.84 / 6.97 ms | 8.93; collision 1.68 | 71 / 3 / 24 | 57 | 0.93 / 0.17 |
| boss LOW r1 | 16.9 / 21.3 / 9.8% / 68 ms | 4 of 4070 | 0.56 / 2.89 ms | none; plan 1.00 | 62 / 1 / 13 | 57 | 0.69 / 0.14 |
| still LOW r1 | 16.6 / 18.0 / 0.1% / 24 ms | 0 of 1800 | 0.60 / 1.39 ms | 2.97; spawn 1.48 | 4 / 0 / 0 | 33 | 0.93 / 0.30 |
| walk HIGH r1 | 16.7 / 19.8 / 3.8% / 32 ms | 2 of 988 | 0.73 / 3.51 ms | 2.47; collision 2.09 | 24 / 0 / 1 | 43 | 0.84 / 0.16 |
| fights HIGH r1 | 16.7 / 21.8 / 10.4% / 68 ms | 5 of 4760 | 1.12 / 6.21 ms | 3.69; collision 2.14 | 97 / 6 / 24 | 67 | 2.76 / 0.41 |
| boss HIGH r1 | 16.9 / 21.5 / 11.9% / 107 ms | 4 of 4058 | 0.67 / 3.03 ms | 1.00; cover 1.05 | 165 / 1 / 13 | 64 | 0.95 / 0.20 |
| still HIGH r1 | 16.8 / 20.0 / 4.9% / 34 ms | 1 of 1799 | 0.93 / 3.02 ms | 3.89; collision 1.97 | 7 / 0 / 0 | 38 | 1.75 / 0.35 |
| fights MEDIUM 10min | 16.8 / 21.1 / 8.5% / 67 ms | 27 of 37942 | 0.87 / 8.93 ms | 10.51; collision 2.50 | 72 / 3 / 24 | 81 | 2.16 / 0.62 |

Met in every run: the physics median, draw calls, enemies, saving and loading, and the memory of the 10-minute run
(resident 237.0 -> 192.0 MB, Java heap 117.9 -> 51.1 MB, native 47.4 -> 50.5 MB). Moving bodies and ragdolls are met
at `MEDIUM` and `LOW`, though no `MEDIUM` run had more than 89 bodies moving, so 150 is not tested there. Missed:
1. *Frame median and share over 20 ms.* The game kept close to 60 frames a second on average: the steps exceed the
   frames by 3 to 6 in the `MEDIUM` fights and boss runs of 3662 to 5553 frames, and by 27 of 37942 (0.07%) in the
   10-minute run. The time between two frames varies around 16.7 ms, so a median of 16.8 and many frames just over
   20 ms do not by themselves mean missed frames. The meter does not record a frame's own work, so how much room is
   left is not known.
2. *Worst frame*, 55 to 72 ms in the `MEDIUM` fights and boss runs (107 ms in the boss run at `HIGH`), against 22 to
   39 ms in the `MEDIUM` walk and still runs. The cause is not traced: the lines do not say when it happens. The
   slowest physics step (8.93 ms) and area step (10.51 ms) of any run are too short to explain it alone.
3. *The area step `place`*, up to 10.51 ms: a hand-made place's objects are all made in one step
   (`GroundBuilder.Job.place` through `LevelLoader.load`). No other step is over 2.50 ms.
4. *At `HIGH` only* (not a budget there): 6 ragdolls in the fights, 165 moving bodies in the boss run.

**The fixes (2026-12-21, asked for by the developer; measured on desktop, not yet on the phone).**
1. *Frame times: measured better, budget unchanged.* `EngineContext.lastFrameWorkMillis()` (new, public) is the time of
   the frame before from its first phase to the end of its drawing. A run now logs a fourth line, `frames`: the 60 Hz
   frames missed (each frame's time rounded to whole 60ths, less one), the work's median, 99th percentile and worst,
   and the five slowest frames (`SlowFrames`): when, logic, physics, area step and drawing, what was alive, and
   whether the heap shrank. A budget on these is to be agreed once the phone's numbers are in; until then the budgets
   line judges as before. This spec's API sketch wanted
   counters in the overlay's line, not in public API; this one is public because a game cannot time the drawing itself.
2. *Worst frame: first uses while playing.* The new line showed the boss run's two slowest frames on desktop, 33 and
   30 ms, to be the Foreman being made (25.3 ms of logic) and the first drawing after it (25.0 ms). The log also showed
   water, grass, instanced trees (one variant 52 ms) and particles compiled while playing. `WarmUpFrames` replaces the
   warm-up of the pieces: with the game's time stopped and the screen covered it sets out one of every prefab but the
   player's, the pieces, a barrier, water, grass, each tree and a blast's particles in the camera's view, draws two
   frames and removes them. That this is also the phone's 55 to 72 ms is likely but not shown.
3. *The step `place`.* `LevelLoader.begin` (new) loads a level in steps, as `LevelLoading` (new): plain objects, then
   prefabs in the file's order, then in one last step those with component values of their own, so that movers and
   joints find a finished level. `PlaceSpawner.begin` (new, by default one step) hands it to `GroundBuilder`, whose
   `place` step now stops at its budget, as F3-090 had it. Reading the map was about half of the time, so
   `LevelLoader.prepare` (new) reads the places' maps behind the loading screen.
4. *The step `collision`* sorted the physics' broad phase after every height field, about a third of the step on
   desktop: `Physics.makeBodiesUnsorted` (new) adds a field and the last step sorts once. `spawn` and `plan`, at most
   2.26 ms in a run of 20 fights, already stop at the 1 ms budget and are left as they are.
`run-phone.bat` takes a spike's name (it put `demo-` before it).

Desktop after the fixes (seed 7, `MEDIUM`; every budget met in both):
| Run | Worst frame | 60 Hz frames missed | Work: median / 99th / worst | Area steps |
|---|---|---|---|---|
| boss | 33 -> 14 ms | 2 -> 0 | 0.4 / 1.2 / 14.0 ms | <= 1.09 ms |
| fights | 69 (2026-12-20) -> 18 ms | 0 | 0.5 / 1.5 / 17.6 ms | <= 1.08 ms |

What is left of the fights' slowest frame is the first brain update, shot and explosion, 4 to 7 ms each, once; whether
the phone shows them is for its rounds to tell. No shader is compiled after the loading in either run. Tests:
`MapLevelTest` (3 new: a level begun in steps is the same level, what has values comes with the finished level, a bad
map leaves nothing), `PlaceBuildTest` (a place made in steps), `BudgetMeterTest` and `SlowFramesTest`.

**The phone after the fixes** (2026-12-25, RMX3461, profile build, seed 7, `MEDIUM`; lines in `F3-094-runs/while-fixing/`). "Late" is
the share of pictures over 20 ms by the display's own times, as F3-070 and all later demos are judged; the run's own line
counts the time between two frames of the game.

| Run | Late on the display | 60 Hz frames missed | Median / over 20 ms by the game's clock | Work: median / 99th / worst | Worst frame | Slowest area step |
|---|---|---|---|---|---|---|
| fights | 3 of 5,429 (0.06%), longest 50 ms | 38 of 5,222 (0.73%) | 16.8 ms / 7.1% | 14.6 / 21.5 / 58.2 ms | 55-70 -> 60 ms | 9.83 -> 2.16 ms (collision) |
| boss r1 | not taken | 25 of 3,683 (0.68%) | 16.9 ms / 8.5% | 14.6 / 21.3 / 38.3 ms | 71-72 -> 41 ms | 2.63 -> 1.29 ms |
| boss r2 | 1 of 3,106 (0.03%), longest 33 ms | 19 of 3,624 (0.52%) | 16.9 ms / 8.0% | 14.6 / 21.0 / 39.8 ms | 42 ms | 1.43 ms |

- **Held by display times:** median 16.7 ms and far under 1% late. By the game's own clock both frame limits are missed
  as before; proposal: judge this game by the display too.
- **Still missed in the fights:** the worst frame, 60 and 59 ms against 50, both times when the run sets out 24 enemies at
  once (logic 21 ms, drawing 36 to 37 ms); and the step `collision`, 2.16 ms against 2.
- The boss run now keeps the worst frame and every area step within the budget.
- A first `fights` run gave no lines in 7 minutes; the next one ended after 90 s. Probably the phone's security check
  after an installation stood in front, as it did for `demo-rpg3d` and `demo-fps` that day. The script now stops and says so when the game is not in front.
- **Ember Shooter** (criterion 4; profile build, seed 7, 60 s each by display times): walk 1 of 3,965 late (0.03%),
  the Warden's room 0 of 3,944, median 16.7 ms; the script does not fight the Warden.

**Both misses fixed** (2026-12-25, on the developer's word):
1. *24 enemies at once:* `AreaFights.bring` puts enemies in a queue, and one comes a frame; a fight's enemies, the
   Foreman's calls and the run use it. They count as alive from the start, so no fight ends early. 24 take 0.4 s.
2. *The step `collision`:* measured on the phone, a field of 16 m took 0.5 ms in the middle and up to 2 ms, spread over
   everything it needs (handing over the heights 0.1 to 0.5 ms, the shape 0.1 to 0.7, the body and the rest). The fields
   are now 8 m a side (17 x 17 samples), as many a step as fit in half the budget, the sorting in a step of its own.

| Run | Late on the display | 60 Hz frames missed | Work: median / 99th / worst | Worst frame | Slowest area step | Physics median |
|---|---|---|---|---|---|---|
| fights | 0 of 4,821 | 33 of 4,833 (0.68%) | 14.5 / 21.6 / 30.5 ms | 60 -> 32 ms | 1.77 ms; collision 2.16 -> 1.57 | 0.79 -> 1.05 ms |
| boss | 0 of 3,508 | 26 of 4,093 (0.64%) | 14.6 / 21.6 / 30.2 ms | 42 -> 33 ms | 1.42 ms; collision 0.82 | 0.58 ms |

In `F3-094-runs/while-fixing/`, `fights-MEDIUM-r1` and `boss-MEDIUM-r1`, `-r2` are from before these two fixes, `fights-MEDIUM-r2` and
`boss-MEDIUM-r3` from after. Tests: `AreaFightsTest` and `GroundBuilderTest` (1 new each), `PhysicsGroundTest`. Full
build: 3,497 tests, 1 failed under load, the time limit in `HouseTest`; its module passed alone afterwards.

**The full rounds** (criteria 1 to 3; 2026-12-25, RMX3461, profile build, seed 7; lines in `F3-094-runs/`). Frame times are
judged by the display, agreed by the developer that day; the script records them now. The run's own line still judges by
the game's clock and names the frame limits as missed. Each number is the worst of its rounds; "late" counts all.

| Run | Late on the display | Worst frame | Physics median / worst | Slowest area step | Bodies / ragdolls / enemies | Calls | Save / load, ms |
|---|---|---|---|---|---|---|---|
| walk `MEDIUM`, 3 rounds | 3 of 3,187 (0.09%) | 29 ms | 0.65 / 3.32 ms | 1.69 ms | 28 / 0 / 1 | 39 | 1.24 / 0.24 |
| fights `MEDIUM`, 3 rounds | 7 of 16,061 (0.04%) | 44 ms | 0.96 / 6.27 ms | 2.09 ms | 69 / 3 / 24 | 64 | 2.05 / 0.31 |
| boss `MEDIUM`, 3 rounds | 7 of 10,824 (0.06%) | 31 ms | 0.57 / 9.35 ms | 1.15 ms | 85 / 1 / 13 | 62 | 0.67 / 0.13 |
| still `MEDIUM`, 3 rounds | 4 of 8,116 (0.05%) | 25 ms | 0.63 / 3.08 ms | 1.28 ms | 3 / 0 / 0 | 34 | 1.93 / 0.37 |
| walk `LOW` | 0 of 1,063 (0.00%) | 31 ms | 0.54 / 4.00 ms | 2.01 ms | 28 / 0 / 1 | 38 | 1.72 / 0.29 |
| fights `LOW` | 5 of 5,248 (0.10%) | 36 ms | 0.80 / 5.21 ms | 1.64 ms | 96 / 3 / 24 | 57 | 0.62 / 0.09 |
| boss `LOW` | 4 of 3,616 (0.11%) | 39 ms | 0.46 / 3.49 ms | 1.04 ms | 62 / 0 / 13 | 56 | 0.44 / 0.09 |
| still `LOW` | 2 of 2,707 (0.07%) | 24 ms | 0.64 / 1.72 ms | 2.09 ms | 3 / 0 / 0 | 33 | 1.73 / 0.31 |
| walk `HIGH` | 1 of 1,062 (0.09%) | 28 ms | 0.80 / 3.93 ms | 1.47 ms | 23 / 0 / 1 | 43 | 0.68 / 0.16 |
| fights `HIGH` | 5 of 5,324 (0.09%) | 34 ms | 1.27 / 8.33 ms | 1.71 ms | 105 / 6 / 24 | 71 | 1.17 / 0.23 |
| boss `HIGH` | 6 of 4,078 (0.15%) | 30 ms | 0.63 / 3.42 ms | 1.02 ms | 165 / 1 / 13 | 65 | 1.54 / 0.29 |
| still `HIGH` | 4 of 2,707 (0.15%) | 27 ms | 0.82 / 2.72 ms | 1.87 ms | 7 / 0 / 0 | 38 | 2.07 / 0.33 |
| fights `MEDIUM`, 10 minutes | 8 of 41,996 (0.02%) | 41 ms | 0.90 / 6.29 ms | 2.21 ms | 80 / 3 / 24 | 82 | 2.62 / 0.42 |

- **Met at `MEDIUM`:** frames (median 16.7 ms in every run, at most 0.09% late, worst 44 ms), physics, bodies, ragdolls,
  enemies, draw calls, saving and loading, and memory over the 10 minutes (Java heap 118.5 -> 58.9 MB, native 47.3 ->
  51.0 MB, resident 238.2 -> 201.8 MB). The battery was at 31 degrees at the end.
- **Not met every time:** an area step of 2 ms. The longest `fights` had 2.21 ms, one round 2.09 ms, the other 11 runs
  at most 1.86 ms. It is a single step now and then, of any kind (cover, heights, spawn, collision), and made no picture
  late. **The developer accepted 2.5 ms as the limit for a single step
  (2026-12-25);** `BudgetMeter` judges by it. With that every budget is met and the task is done.
- No `MEDIUM` run had more than 85 bodies moving, so 150 is not tested there; `boss` at `HIGH` had 165, with 6 of 4,078
  pictures late.

**Limits by graphics level, as measured:** each level held 60 pictures a second with

| Level | Moving bodies | Ragdolls | Enemies | Draw calls |
|---|---|---|---|---|
| `LOW` | 96 | 3 | 24 | 57 |
| `MEDIUM` | 85 | 3 | 24 | 82 |
| `HIGH` | 165 | 6 | 24 | 71 |

These are what the runs reached, not where the phone gives up.
