# F3-094 — Phone budgets for the physics shooter

- Status: In progress (I3-980): the scripted runs, the meter and the phone script are built (2026-12-20); the phone
  rounds are the developer's, and the limits by level follow from them. Approved by the developer 2026-12-18 with the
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
  | Frame | 60 fps median (≤ 16.7 ms), at most 1% over 20 ms, worst ≤ 50 ms outside loading |
  | Physics step | ≤ 3.5 ms median with 150 moving bodies and 3 ragdolls (S3-09) |
  | Making an area | every step ≤ 2 ms (S3-10) |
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

**Still to do (the developer):** the phone rounds with the script; then the table of limits by level here and in
F3-083, fixes of what misses, and the numbers in the earlier specs' notes (part 2 of these notes).

