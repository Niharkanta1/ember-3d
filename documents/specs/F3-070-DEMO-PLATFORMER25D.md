# F3-070 — demo-platformer25d

- Status: Ready (2026-12-17), approved by the developer with its proposals; not started. Waits for F3-072 to F3-074
  (not approved yet)
- Phase: 5
- Module / package: `demos/demo-platformer25d` (`core`, `desktop`, `android`), package `dev.ember3d.demo.platformer25d`;
  `demos/platformer-common/core` (below)
- Depends on: F3-062 to F3-069, F3-072 to F3-074; F3-058 (map editor), F3-046 (pickups)
- Tasks: I3-800

## Goal
The first half of the Phase 5 exit gate: one complete side-view level in 3D, from start to flag, made in the map editor,
played with keyboard, gamepad and touch on desktop and phone. It shows that the phase's parts make a game together.

## Scope
- **One level,** 3 to 5 minutes long, in four parts with a checkpoint each:
  1. **Meadow** (day, leaves): running, jumping, coins, the first one-way boards and pushing a crate to reach a ledge.
  2. **Works** (inside, dust): lifts, a ferry on a path, a turning wheel, a lift on call, doors that swing.
  3. **Shaft** (dusk, mist below): wall slides, wall jumps, ledges, a hanging bridge, a spring plate.
  4. **Ridge** (storm, rain and wind): everything together over a drop, to the flag.
- **The hero:** the KayKit dummy with the abilities of F3-065, the state machine of F3-069, dust from its steps, a round
  shadow.
- **Coins** (one in each part is hidden), **checkpoints,** three hearts, spikes and pits.
- **Screens:** title, pause with settings (F3-051's pieces), the end with time, coins and falls. The best time is saved.
- **Dev build:** F2 opens the level in the editor, F5 plays it from the camera's place.

## Non-goals
- Enemies and fighting, several levels, a story, lives that end the game, music.
- New engine features. What turns out to be missing goes back to its own spec, or on the list for a later phase.

## User-facing behaviour
| | Keyboard | Gamepad | Touch |
|---|---|---|---|
| Run | A, D or arrows | left stick | stick, left |
| Jump | Space | A | button, right |
| Let go, drop through | S | stick down, B | stick down |
| Call a lift | E | X | button, shown when near |
| Pause | Escape | Start | button, top |

- **A fall or spikes** cost a heart and bring the hero back to the last checkpoint within a second. With no heart left
  the part starts again with three; coins stay.
- **The camera** looks ahead, shows more at the ferry and the ridge (zones), and never shows beyond the level.
- **Movement is along X.** The hero stays on the line z = 0; scenery stands before and behind it.

## API sketch
No engine API. The demo's own code is small on purpose:
```java
final class PlatformerScene extends Scene      // loads the map, adds the systems, spawns the hero
final class Checkpoints                        // zones with "Checkpoint.order"; where to come back to
final class Hazards                            // zones with "Hazard.damage"; pits
final class Coins                              // picks up, counts, remembers by name for the run
```
`demos/platformer-common/core` holds what both demos share: these classes, the screens, and **all assets of both
demos**: hero prefab, its state machine and clip files, sounds, models and both maps. The module rules allow
a demo's core to use it by an addition to the root build's check.

## API review (`CODING_GUIDELINES.md`, "API design")
Not an API. The review is the other way round: every place where the demo needs more code than the specs promised is
written down in the implementation notes and goes into the guide or back to the engine.

## Data model
- `maps/level.map.json` over `level.terrain` (glTF from a script in `assets-src/blender`), four environment files,
  prefabs for platforms, doors, coins, spikes, checkpoints and the flag.
- Components `Checkpoint` (order), `Hazard` (damage), `Coin`. One save slot: best time, settings.

## Dependencies
`ember-core`, `ember-physics`, `kit-gameplay`, `kit-physics`. Models: KayKit's prototype pieces in `assests/` (CC0, in
the repository) and shapes made by script. Sounds: made by a script as Ember Shooter's. **No downloads.**

## Lifecycle/resource ownership
As other demos: the scene frees its world, the physics go with their system. Coming back to a checkpoint does not load
the level anew; crates, doors and movers of the part are put back.

## Error handling
Dev builds load the map strictly, releases skip what is wrong. A map without a spawn point or a flag says so on the
screen.

## Performance considerations
60 FPS on the phone at 1600 × 900 in all four parts, with at most 1% of frames above 20 ms after the first second,
weather and soft shadows at the phone's settings. Processor at most 8 ms a frame. Loading at most 4 s from the title.
The APK at most 45 MB with three ABIs.

## Worked example
The demo is the worked example of the phase and the source for the first half of the guide chapter.

## Acceptance criteria
1. The level can be finished on desktop with keyboard and with gamepad and on the phone with touch, also after the app
   was in the background.
2. Each feature in the scope's four parts is needed at least once to reach the flag or a hidden coin.
3. The level is built from a map file only: no platform, door, coin or zone is placed in code. Moving a platform in the
   editor and playing it takes less than a minute.
4. `JumpReach` checks all jumps of the main way in a test; a change that makes the level impossible fails the build.
5. Falling, spikes, checkpoints, hearts, coins, time and saving work as described.
6. The hero's clips fit what it does at every moment; feet do not slide visibly.
7. No part lets the hero get stuck: a crate pushed into a corner comes back with the checkpoint.
8. The budgets hold on the phone, measured over a whole run and written down.
9. `gradlew build` passes, the Android release build included; the API 29 emulator starts and plays the level.
10. The developer has played it and judged the feel.

## Tests
`LevelTest` (3, 4: the map loads strictly, jumps are possible, checkpoints are in order), `RunTest` headless with a
scripted input through the first part (5), `ResetTest` (7). By hand: 1, 2, 6, 8, 9, 10.

## Risks/open questions
1. **A shared demo module** instead of copying the hero into both demos. **Proposed: yes.** Today nothing may depend on
   a demo; this module is named in the rules as the one exception.
2. **The look:** prototype pieces, with colour, sky, light and weather doing the work. **Proposed: yes.** Other model
   packs would be downloads, to be asked for then.
3. **Two clips for ledges** (hang, climb) are made by a Blender script from the dummy's poses. If they look poor, the
   jump clip's poses stand in.
4. **Size of the task:** the largest of the phase. It is done in three steps that each leave something playable: meadow
   and hero; the other parts; screens, weather and phone.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Do not start before** I3-750 to I3-790 **and** I3-792 to I3-796 are done. F3-072 to F3-074 (sky, fog, weather) were
not part of the approval of 2026-12-17. If they are still drafts, stop and ask the developer.

**Settled here**
- **The shared module** is `:demos:platformer-common:core`, so the module check's pattern for demo cores covers it and
  `assetManifest -Pgame=platformer-common` finds its assets. In the root `build.gradle` the cores of demos get
  `:demos:platformer-common:core` as allowed. `ARCHITECTURE.md` rule 9 and `PROJECT_STRUCTURE.md` name the exception.
- **One assets folder for both demos:** a launcher takes one folder only (`app.assets` on Android, `resources.srcDir`
  and `ember.assetsDir` on desktop), and there is one `manifest.json` in it. Both demos point to
  `demos/platformer-common/core/assets`. Each package then holds both levels; that fits the 45 MB.
- **The launchers** are made after those of `demos/demo-physics`, which has the physics library's natives, minSdk 29
  and the arguments for the editor. `ModuleUse` finds physics through the shared module by itself.
- **Let go and drop:** the action `drop` of F3-065. On the stick, down lets go, and down with jump drops through.

**Where things are:** `WorksScene` and `works.map.json` in `demo-physics` (character, ferry, lift, doors, editor and
F5); `WorksWalkTest` for a run without a window; Ember Shooter's `SettingsMenu`, `TitleScene` and `RunSave` for screens
and saving (copy the idea, a demo may not depend on a game); `make_sounds.py` in `demo-arena`; `assets-src/blender` and
`demos/*/make_*.py` for models by script. KayKit's pieces are in `assests/` (the folder is spelled so). Nothing is
downloaded.

**Loose bodies:** crates do not push the hero and hit instead (F3-064). A crate that is to be pushed needs a mass up to
`CapsuleBody.pushMass` (80 kg).

**The steps of risk 4 are three commits,** each reported, so that the developer can play in between.
