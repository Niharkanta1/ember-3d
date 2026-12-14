# F3-049 — The boss: the Warden

- Status: Outline (2026-12-15); expanded to template depth when I3-560 starts
- Phase: 4
- Module / package: `games/ember-shooter`; `kit.ai` for a generic "phases by health" state if it proves useful to
  other games
- Depends on: F3-044 (the game module), F3-030 (`kit.ai`: brains and states), F3-029 (weapons and fire patterns),
  F3-041 (rooms: the boss room's fight and doors), GD3-001 ("The boss: the Warden")
- Task: I3-560

## Goal
End the sector with a fight the player remembers: the Warden, a large enemy with three phases of readable patterns,
fought in the locked boss room, with a health bar and a clear victory.

## Proposed scope
- **The Warden prefab:** the dummy model at scale 2.2 with its own outline, 300 health, a collider to match, a
  `Weapon` per pattern (or one weapon whose values change by phase).
- **Phases by health:** 100–66% walks towards the player and fires a ring of 12 slow shots every 2 s; 66–33% stands
  in the middle and fires a turning spiral, calling 2 chasers every 8 s; below 33% faster, aimed bursts of 5 between
  rings. Between phases: shielded (no damage) for 1 s, a flash, a camera shake.
- **The boss room's fight:** the room's spawners are replaced by the Warden: its fight starts on entering, the doors
  shut (F3-041), and it ends when the Warden dies; a death during the fight resets the Warden to full health with the
  room (as any fight).
- **Health bar:** `HudBar` at the top of the screen with the name, shown during the fight.
- **Death:** a burst of particles, scrap, and `BossDefeated` for the run (F3-050: the victory screen, exits open).
- **Saved:** defeated or not (the room's cleared flag is enough; a defeated boss does not come back).

## Owns / uses
- **Owns:** the Warden's prefab, brain and phases, its patterns, the bar.
- **Uses:** `kit.ai` (`Brain`, states), `kit.combat` (`Weapon`: `count`, `arc`, `spin`, `burst`), `Spawner` (the
  chasers it calls), `Rooms` (the fight), `HudBar`, the camera shake.
- **Used by:** F3-050 (the sector's end), F3-053.

## Non-goals
- A boss per sector or different bosses; the sectors after the first have no boss in the slice (GD3-001: same
  content).
- Boss animations beyond the dummy's clips; cutscenes.

## Open questions
1. Is the boss room's content the generic fight room with a boss marker (a `prefab.warden` spawn in `boss.gltf`), or
   does the game spawn the Warden when the room loads? Proposed: a marker in the room module.
2. Phase states in the game, or a generic `PhaseBrain` (states chosen by a health threshold) in `kit.ai`? Proposed:
   in the game first; move it to the kit if Phase 5+ needs it.
3. The camera shake exists (`ember.camera.CameraShake`, used by `TopDownCameraSystem`); the boss uses it with its
   own strength per phase change.
