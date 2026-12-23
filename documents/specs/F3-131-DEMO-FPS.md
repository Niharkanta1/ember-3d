# F3-131 — `demo-fps`: a low-poly first-person level

- Status: Implemented 2026-12-23. Written for Phase 7b under the developer's standing approval ("proceed with
  implementation dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
- Phase: 7b
- Module / package: `demos/demo-fps`
- Depends on: F3-127 to F3-130, F3-109 (tiles), F3-108 (play), F3-117 (level scenes)
- Tasks: I3-1340

## Goal
The exit gate's demo: one level made with the editor, played from start to end in first person on desktop and phone.

## Scope
- **The level "Depot":** a tile map of two storeys with a yard, a hall with crates, stairs and an office; doors and a
  switch; baked navmesh; environment with day light and lamps. Made in the editor's formats, opened and played by it.
- **Three weapons:** pistol and rifle (hitscan), a launcher (projectile with an explosion of `kit.physics`). Models made
  by script in the repository, as `demo-editor`'s are; no Synty.
- **Enemies:** two squads of three with cover, one guard on patrol. Falling as ragdolls.
- **HUD:** cross, health, ammunition, hit mark, direction of damage. Touch: a stick at the left, looking at the right,
  buttons for fire, aim, jump, crouch, reload and weapon.
- **A range:** targets at 5 to 50 m that show the damage and the part hit, for trying weapons.
- **Scripted runs** `--run range|fight|walk` with frame times, and a phone script beside `phone-budgets.sh`.

## Non-goals
A story, saving, several levels, multiplayer, sounds beyond those the repository has.

## Budgets
60 frames a second on the phone at *Medium*: median 16.7 ms and at most 1% over 20 ms by display times; on desktop 4 ms.

## Acceptance criteria
1. A script plays the level from the start to the exit, on desktop and on the phone.
2. Both squads lose to a scripted player who uses cover, and win against one who stands in the open.
3. The level opens in the editor without problems, and F5 plays it.
4. The budgets, or the misses written down.

## Tests
`DepotTest` (1, headless), `DepotFightTest` (2), the editor check part `fps` (3), the runs (4).

## Risks
Touch controls for shooting are hard: a light aim help for touch only (`aimHelp`), off with mouse and stick.

## Implementation notes (I3-1340, 2026-12-23)
- **The level** is written by `demos/demo-fps/make_level.py` (models too), saved as the editor saves it
  (`DemoLevelFilesTest`), and its navmesh is baked by the editor (`runChecks -Ppart=make-fps`). Run them in this order
  after a change: `make_level.py`, `make-fps`, `make_level.py` (for the manifest), the test with `EMBER_WRITE_LEVELS=1`.
- `DepotPlay` plays it without a window; `DepotScene`, `Eyes` and `Hud` are what a person sees; `Pilot` and `RangeRun`
  are the scripts. The player recovers after 5 s without a hit.
- The four places where this demo changed other code: one who looks out of cover and sees nobody for 0.8 s hides again,
  so that others get their turn (`CoverStates`); the editor's checks have the parts `fps` and `make-fps`;
  `DemoLevelFilesTest` reads both demos; `phone_budgets.py` also judges a single run.

**Found on the way**
- A ragdoll starts from the drawn pose. Without a window the dead kept their capsule and stood in the way unseen: one
  scripted fight in about fifteen never ended. The demo now takes the capsule away at once.
- Targets and drums had `Health` and no `Hurtbox`, so shots passed through them. `RangeTest` has both now.
- The toon shader's rim light draws a bright ring on floors and walls seen from inside; the level's material has it off.

**Checked**
1. `DepotTest`: from the start over the switch to the way out, without soldiers; the run `walk` does it in a window.
   On the phone the runs `walk` and `fight` were played to the goal.
2. `DepotFightTest`. In a longer series the script won 15 of 16 fights from cover and none of 10 in the open. No two
   fights are the same (the navmesh is worked on in the background), so the test may try three times from cover.
3. `runChecks -Ppart=fps`: opens without problems, its navmesh is current, F5 plays it.
4. **Desktop,** development PC, 1280 x 720, 30 s or more each. The screen's rate held all runs at 5.6 ms a frame
   (180 Hz), so the 4 ms are shown for the program's own work only, not for the graphics card's:

| Run | Own work, median | 99% below | Longest frame | Over 20 ms |
|---|---|---|---|---|
| `range` (91 hits on the targets) | 0.3 ms | 0.6 ms | 10.2 ms | 0% |
| `walk`, played to its goal | 0.2 ms | 0.5 ms | 9.3 ms | 0% |
| `fight`, played to its goal | 0.3 ms | 0.8 ms | 13.2 ms | 0% |

- F3-127, criterion 5: in a picture looking down, the player's shadow is there and the body is not.

**On the phone** (RMX3461, debug build, *Medium*, as phones start), by `tools/dev-scripts/phone-fps.sh`:

| Run | Display, median | Pictures over 20 ms | Longest | Own work, median and 99% |
|---|---|---|---|---|
| `fight`, to its goal | 16.7 ms | 1 of 2,335 (0.04%) | 33.3 ms | 14.2 and 18.6 ms |
| `walk`, to its goal | 16.7 ms | 1 of 1,755 (0.06%) | 50.0 ms | 14.1 and 18.8 ms |
| `range`, 94 hits | 16.7 ms | 0 of 1,800 | 17.7 ms | 13.9 and 17.9 ms |
| `fight` again, after the changes below; the player fell | 16.7 ms | 0 of 1,800 | 17.4 ms | 14.3 and 19.0 ms |

- The budget is held, with little to spare: the program's own work, which includes waiting for the picture, is about
  14 of 16.7 ms.
- Touch: looking, ducking, aiming, firing and the pause menu by injected touches, seen in pictures. Walking and the
  launcher were used in one run by someone holding the phone, not by the script.
- **Loading** took 8.8 s after the engine's start. The search for cover had a fixed number of rays a frame; now it has
  30 ms of each frame: 6.9 s. The rest was not looked into.
- The rifle's sight is held further away: up close it hid half the screen.

**Not checked:** the time of the near layer (F3-128) and of cover (F3-130) by themselves, only within the whole frame;
`aimHelp`; how aiming, recoil and the soldiers feel in the hand. A player who stands still at the start is shot within
seconds, which may be too hard.

**`DepotFightTest` failed now and then (looked into 2026-12-23)**
- **Seen:** the player in the open of the yard ended with health 100 and three soldiers left, as if nobody had
  attacked.
- **Cause:** luck, no fault of the soldiers. They attack in every run. The player sometimes shoots the nearest squad
  first and is healed by the end, since the other squad stays at its post. A fight depends on the shots' spread,
  which is random, and on how many frames loading took, which shifts when each soldier looks. Of 40 seeds run twice,
  9 had as many loading frames both times, and all 9 gave the same fight to the frame.
- **How often:** in series of 80 fights the player outlived the yard 3 to 6 times and the hall once. The "none of 10"
  above was too short a series.
- **Now:** the test asks for four lost fights before four outlived ones. The soldiers were changed after
  that, see below.

**The open is deadlier (2026-12-23, asked for by the developer)**
- A soldier's shot takes 7 of 100 instead of 5 (`damage` in `soldier.json`). Series of the script's fights, several at
  a time on the development PC:

| Damage | Outlived the yard | Outlived the hall | Won from cover |
|---|---|---|---|
| 5, before | 15 of 90 | 0 of 30 | 86 of 130 |
| **7** | 3 of 90 | 0 of 30 | 81 of 130 |
| 8 | 2 of 150 | 0 of 50 | 64 of 160 |
| 9 | 0 of 120 | 6 of 40 | 53 of 140 |

- In the yard a fight in the open lasts about 8 s instead of 14. It is not deadly *every* time: from 8 on, cover is no
  longer worth it.
- Tried and left out: soldiers who aim better the longer they see the player. The open was as deadly, but the script
  won only 79 of 140 from cover.
- The "15 of 16 from cover" above was too short a series: it was about two of three before this change too. The test
  may now try eight times instead of three, which would have failed about one run in 25.
