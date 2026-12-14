# GD3-001 — The first game: an original top-down roguelike shooter

- Status: Draft (2026-12-06), written at the start of Phase 2 under the developer's standing approval of 2026-12-04.
  The developer answered the four questions under "Decisions" on 2026-12-14. The rest stays a proposal, tuned in
  `demo-arena` and settled with the game's module in Phase 4.
- Phases: 2 (combat core), 3 (procedural persistent world), 4 (vertical slice)
- Module: `games/<name>` (created with `gradlew newGame` in Phase 4); demos until then
- Depends on: ADR3-009 (the first game), ADR3-005, ADR3-006, ADR3-008, ADR3-010; spike S3-07

## The game in one paragraph
A single-player top-down shooter with a cartoon look. The player crosses a world of rooms generated from one seed,
clears them with twin-stick gunfire and dodges, and finds weapons and upgrades. Enemies come in readable waves and
fire patterns. The world remembers: cleared rooms stay cleared, opened doors stay open, broken props stay broken.
Each run pushes further into new sectors.

## Pillars
1. **Readable chaos:** many enemies and projectiles, but every shot can be seen and dodged. Enemy shots are slow,
   bright and outlined; the player's are fast and small.
2. **Weight:** hits flash, knock back and leave marks (decals on walls and floors). The camera shakes on big hits.
3. **A world that remembers** (Phase 3): progress is the map itself, not only stats.
4. **Phone and desktop alike:** every action works with two touch sticks, a gamepad, or keyboard and mouse.

## Core loop (proposed)
Enter a room, and the doors close. Fight the waves. Doors open, with loot or an upgrade choice. Pick a door to the
next room. A sector ends with a harder room; the next sector opens on the map.

## Controls (proposed)
| Action | Keyboard and mouse | Gamepad | Touch |
|---|---|---|---|
| Move | WASD | left stick | left stick (appears where the thumb lands) |
| Aim | mouse on the ground plane | right stick | right stick |
| Fire | left mouse button (held) | right trigger | right stick pushed past half |
| Dodge | Space | left trigger or A | double tap, or a button |
| Interact | E | X | a context button |
| Pause | Esc | Start | pause button |

Aim snapping (a slight pull towards the nearest enemy in the aim cone) on gamepad and touch only.

## Camera (decided 2026-12-14)
A fixed-angle perspective top-down camera (`TopDownCamera`: pitch about 55–60°, distance 14–18 m), with
look-ahead towards the aim, inside room bounds. Its angle is fixed by default, but the game can turn it: rotation
stays possible (`TopDownCamera.yaw`), and the controls follow the camera's yaw (`TwinStickControl.viewYaw`), so stick
up is always away from the camera. When and how the game turns it is settled in Phase 4.

## Combat feel (proposed starting values; tuned in `demo-arena`)
- **Player:** speed 6 m/s; dodge 4 m in 0.25 s with 0.15 s of invulnerability, 0.6 s cooldown; 6 health.
- **Starting weapon:** a pistol, 6 shots per second, 18 m/s, 1 damage.
- **Enemy shots:** 6–8 m/s, drawn larger and brighter than the player's.
- **Enemy archetypes for Phase 2:**
  1. **Chaser:** runs at the player on the flow field and hits on contact.
  2. **Shooter:** keeps its distance and fires aimed bursts.
  3. **Spreader:** stands still and fires rings or spirals of slow shots.
- **Hits:** a white flash for 0.1 s and a knockback of 0.5–1.5 m by weapon; impact decals on walls; screen shake on
  hits to the player.

## Look
Cartoon shading (`ember.toon`) with outlines (ADR3-010), from the low-poly KayKit-style art the developer provided
(CC0). Characters are one-part models (S3-07: at most 250 render calls on the phone).

## Vertical-slice scope (Phase 4; proposed)
- One sector of about 12 generated rooms and a boss room.
- 3 enemy archetypes and their variants, 4 weapons and about 8 upgrades.
- Menus, settings, saves, a sound mix and the touch layout.
- Runs from start to boss on desktop and Android within budget.

## Phase 2 needs from this spec
Phase 2 builds the engine and kit parts these proposals use:
- planar collision, grid navigation and flow fields;
- twin-stick controls on three input types, and movement with a dodge;
- weapons, projectiles, fire patterns, hits and knockback;
- perception, simple AI states and swarm movement;
- animation playback, particles and positional sound.

`demo-arena` (I3-390) plays the core fight: one hand-made arena with waves of the three archetypes.

## Decisions (the developer, 2026-12-14)
1. **Death in a persistent world:** the player returns to a safe room; cleared rooms stay cleared, and new sectors
   open. Rooms do not repopulate. Phase 3's persistence keeps the cleared rooms and the opened sectors across deaths.
2. **Working title and art direction:** the recommended default. The working title is **Ember Shooter**, a
   descriptive placeholder until the developer names the game; the module is `games/ember-shooter` (Phase 4). The art stays the KayKit prototype
   art with the cartoon look (`ember.toon` and outlines, "Look" above) until the developer chooses other art.
3. **Camera:** fixed but flexible for rotation, as in "Camera" above.
4. **Dodge:** the recommended default: a short dash with brief invulnerability, not a roll animation tied to root
   motion (root motion is Phase 5).
