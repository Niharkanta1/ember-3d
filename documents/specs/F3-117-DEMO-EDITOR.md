# F3-117 — `demo-editor`, navmeshes in the editor, and the budgets

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `demos/demo-editor`, `ember-editor`
- Depends on: all other specs of the phase
- Tasks: I3-1250
- Requirements: ED-180 to 182, EQ-01 to 08; the phase's exit gate

## Goal
Prove the editor by what is made in it: one level of each kind, played on desktop and phone, with the numbers.

## Scope
**The demo** (`core`, `desktop`, `android`), one title and three levels, all made in the editor from the Synty pack:

| Level | Made with | To do in it |
|---|---|---|
| The House | tiles, prefabs with children, lights, doors | two storeys and a cellar; guards on patrol; find the switch |
| The Crypt | dungeon builder: one map kept from a seed, and *Another* that generates while playing | from the start past a key to the boss's room |
| The Valley | terrain 256 × 256 m, layers, lake, path, forest, grass | walk to the hut on the hill; day and evening environments |

- The player walks with physics (`kit-physics`), guards on navmeshes (`kit-nav`), with effects and trails of F3-120 and
  F3-121, one graph shader, a monitor that shows another room (F3-123), and fog and bloom of the environment files.
- **Without the pack** (a fresh clone): pieces of simple boxes, made by a script and in git, stand in, so builds and
  tests run everywhere. The maps are the same.

**Navmeshes in the editor**
- *Navigation* panel: settings, *Build* on a thread, overlay, *Bake* into the map's `.navmesh` and `nav/bake.json`.
- A map whose navmesh is out of date has a mark. Links are placed by both ends, with their kind (F3-099's words).
- *Test a way:* click two points and see it.

**Rooms and places:** the room and place panels of F3-059 and F3-090 work in the program, checked with Ember Shooter and
Tumble Valley.

**Budgets**
- A scripted editor run measures EQ-01 to EQ-04 and writes a table.
- A phone script (`dev/phone-budgets.sh`) plays the three levels, with section 6's limits.

## Non-goals
A whole game; art beyond the pack.

## Performance
The limits of `EDITOR_REQUIREMENTS.md` section 6. On the phone each level holds 60 frames a second: median at most
16.8 ms, at most 1% of frames over 20 ms.

## Acceptance criteria
1. The three levels are played through on desktop and the phone.
2. No level file was changed by hand (each opens and saves without a difference).
3. The Crypt's *Another* gives 20 dungeons that can each be finished, by a scripted walker.
4. EQ-01 to EQ-08 measured and written down; misses are named and decided by the developer.
5. A clone without the pack builds and passes all tests.
6. Every other game and demo builds, passes its tests and opens in the editor.

## Tests
`HouseWaysTest`, `CryptSeedsTest`, `ValleyWaysTest`, `DemoAllocationTest`, `NavigationPanelTest`, `NoPackTest`, and both
scripted runs.

## Risks and open questions
1. The Synty licence keeps sources in the team. Built games may usually contain the models, but the developer should
   read the licence before sharing an APK of this demo.
2. The developer builds one small level by hand with guide chapter 07 beside them: the true test of ease (success 2).

## Implementation notes (I3-1250, 2026-12-23)
**The levels** are made by `demos/demo-editor/make_levels.py` (boxes, prefabs, tiles, ground), and what only the editor
can make by a scripted editor (`runChecks -Ppart=make-levels`): the crypt's map from seed 3, the valley's plants, the
three navmeshes. Nobody built them by hand, so this does not show how easy the editor is; risk 2 stays open.
`DemoLevelFilesTest` opens and saves every level file and finds no difference (criterion 2).

**Played through** by `ScriptedWalker`, which walks by the navmesh with the player's own body, finds switch, key and
gate, and goes to the goal; guards walk but see nobody and stand in nobody's way. In tests the three levels and the
dungeons of seeds 1 to 20 are finished within 90 s of play (criterion 3); on desktop and phone the three levels
(criterion 1).

**Found on the way, and fixed**
- *Navmesh:* a doorway or floor lying exactly on a blocked wall below was cut out. The block now ends 0.5 m under the
  wall's top, whose triangles are not walkable anyway (`NavInput.addSolid`). Meshes baked before are out of date;
  `demo-navmesh`'s was baked again.
- *Stairs* of 0.25 m were climbed or not depending on how they turned. The step must be at least twice a stair's
  height: 0.5 m, with a cell height of 0.1 m. `demo-tiles` had the same fault, and has the same values now.
- A gate that has slid down is taken away, or it would stand in the doorway of the storey below.
- A level is ready only when all obstacles are cut out of the navmesh; before, the first seconds led through barrels.

**Phone** (RMX3461, Medium, `tools/dev-scripts/phone-budgets.sh`, one run of the final build):

| Level | Display: median | Pictures over 20 ms | Longest | Between the game's frames, over 20 ms | To the goal |
|---|---|---|---|---|---|
| House | 16.7 ms | 1 of 1 798 (0.06%) | 50.0 ms | 14.67% | 27 s |
| Crypt | 16.7 ms | 2 of 3 147 (0.06%) | 33.5 ms | 13.46% | 56 s |
| Valley | 16.7 ms | 0 of 1 800 | 17.3 ms | 10.38% | 27 s |

The limit is held against when pictures reached the display, as in F3-070 and F3-071. Measured between two frames of
the game, as this script first did, all three levels miss it (7 to 15%): that time varies without a picture being
late (F3-094). `lastFrameWorkMillis` says 14 ms, but says so with nothing drawn too, so it holds the wait for the
display, and the room left is not known. Desktop: median 5.5 ms, none over 20 ms.

**The editor's budgets** (`runChecks -Ppart=budgets`, the development PC; the table is written to
`ember-editor/build/editor-checks/budgets.md`):

| | What | Measured | At most |
|---|---|---|---|
| EQ-01 | a frame with 5 000 objects | 10.3 ms | 16.7 ms |
| EQ-01 | a frame with a terrain of 512 × 512 m | 12.1 ms | 16.7 ms |
| EQ-02 | a dab of 20 m is seen, worst of 20 | 0.9 ms; 3.8 ms in the terrain part | 33 ms |
| EQ-03 | a map of 5 000 objects opens / is saved | 0.24 s / 0.06 s | 3 s / 1 s |
| EQ-04 | playing begins / comes back, 5 000 objects | 0.42 s / 0.06 s | 3 s / 1 s |
| EQ-04 | a built project opens | 0.85 s | 10 s |

Not in a budget: when a stroke *ends* on a map of 5 000 objects, all are set on the ground again, about 27 ms, once 41.
- **EQ-05:** `verifyReleaseClasspath` of every desktop module, and the Android builds.
- **EQ-06:** the undo tests of each document (F3-103 and the later tasks).
- **EQ-07:** each task's tests and its part of `runChecks`; no list from requirement to test was made.
- **EQ-08:** all tests, and `runChecks` opens and plays every game and demo.

**Rooms and places:** `runChecks -Ppart=rooms` opens a room of Ember Shooter and Tumble Valley's start in the program,
with their sections, and runs the place's check on its ground.

**Deviations**
- Levels by script, not by hand (above). The Synty pack is not used: the boxes are the only pieces, so nothing of the
  pack can get into git.
- The phone script is `tools/dev-scripts/phone-budgets.sh`, beside the others, not `dev/`.
- Garbage: an ordinary frame makes none (median under 64 bytes, all three levels). Path searches in recast4j do, 2 to
  6 KB a frame on average with the crypt's guards; the test's limit of 8 KB was chosen after measuring.
- Corrected 2026-12-23: the committed state failed that test in the crypt every time (median about 3 KB). A walker near a
  corner asked in every step whether it can walk straight on, and each of those rays costs 5 KB in recast4j. All walkers
  now ask every sixth step, together (`WalkerSystem.LOOK_STEPS`); the test and its limits are unchanged and pass.
