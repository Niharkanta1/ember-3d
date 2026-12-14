# F3-053 — The vertical slice

- Status: Outline (2026-12-15); expanded to template depth when I3-600 starts
- Phase: 4
- Module / package: `games/ember-shooter`
- Depends on: F3-044 to F3-052, GD3-001 (the slice's scope)
- Task: I3-600

## Goal
Prove the first game: Ember Shooter's slice plays from a new world to the Warden's defeat on desktop, the API 23
emulator and the phone, within budget, and feels like the game GD3-001 describes. This is Phase 4's exit gate (with
guide chapter 04).

## Proposed scope
- **Content pass:** the 12–14 room sector's fights by depth (archetypes, then variants, GD3-001 "Enemies"), loot
  tables, prices and the Warden's numbers tuned in play, so a first run takes about 15–25 minutes to the boss.
- **Enemy variants** if not done by an earlier task: Brute, Gunner, Spinner as prefabs from the archetypes.
- **Feel pass** (GD3-001 pillars): readable enemy shots, hit flash, knockback, decals, camera shake on big hits,
  sounds.
- **Playthroughs:** a full run on desktop (keyboard and mouse, and gamepad), the emulator and the phone (touch), each
  from New world to the victory screen, then Continue after the victory; deaths along the way.
- **Scripted check:** a walk through the slice to the boss room and a scripted boss fight (the walk kills the boss in
  steps), in the headless tests and on devices, for the measurements.
- **Recorded:** screenshots (title, a fight, the workbench choice, the boss, victory, the map), timings and budgets on
  the three devices, the bugs found and fixed.

## Owns / uses
- **Owns:** tuning values, the content of the slice's rooms, the playthrough record.
- **Uses:** everything in Phase 4.
- **Used by:** G3-4 (guide chapter `04-making-a-game.md`, written from the slice).

## Non-goals
- Content beyond GD3-001's slice; new systems (a gap found here becomes a change proposal or a Phase 5+ task).

## Open questions
1. Who plays the full runs: the developer (by hand, the feel), with the scripted walk for numbers? Proposed: the
   scripted check by the agent, full runs by the developer.
2. A run's target length (15–25 minutes proposed).
