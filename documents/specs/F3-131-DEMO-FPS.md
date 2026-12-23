# F3-131 — `demo-fps`: a low-poly first-person level

- Status: Ready 2026-12-23: written for Phase 7b under the developer's standing approval ("proceed with implementation
  dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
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
