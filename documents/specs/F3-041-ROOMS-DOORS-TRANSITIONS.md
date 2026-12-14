# F3-041 — Rooms, doors and transitions

- Status: Outline (2026-12-14); expanded to template depth when I3-450 starts
- Phase: 3
- Module / package: `kit-gameplay` (`kit.procgen`, or `kit.interaction` brought forward from Phase 4)
- Depends on: GD3-001 (decision 1: safe room, cleared rooms stay cleared), F3-023 (triggers), F3-038 (locks, special
  rooms), F3-039 (door pieces), F3-040 (cleared state)
- Task: I3-450

## Goal
Make rooms play: entering an uncleared room closes its doors until its enemies are beaten, locked doors need their
key, the player returns to a safe room after a death, and moving between rooms and sectors feels continuous.

## Proposed scope
- **Room lifecycle:** room triggers (from the module's floor bounds) give entered and left events; an uncleared room
  closes its doors when entered and opens them when cleared; cleared rooms stay open (F3-040).
- **Doors:** open, closed and locked states; open and close animations or movement; colliders that block when closed;
  a locked door opens when the player has its key tag.
- **Safe room:** where the player starts and returns after a death; rooms already cleared stay cleared.
- **Transitions:** the camera follows across rooms; entering a new sector needs no load screen (F3-039 has loaded it).
- **Events** for games: room entered, room cleared, door opened, door locked, key used.

## Owns / uses
- **Owns:** room and door components and systems; the key tags at run time.
- **Uses:** layouts (F3-038), door pieces (F3-039), room state (F3-040), triggers and colliders (F3-023).

## Non-goals
- Enemies and how a room's fight is defined (the game, Phase 4); keys as inventory items (Phase 4, `kit.inventory`).

## Open questions
1. Package: `kit.procgen` (rooms are procgen's), or bring `kit.interaction` (doors, switches) forward from Phase 4?
2. Does an uncleared room close its doors only when it has enemies (the game says), or always?
