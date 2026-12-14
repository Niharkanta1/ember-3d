# GD3-001 — The first game: an original top-down roguelike shooter

- Status: Approved (the vertical slice's scope approved by the developer as proposed, 2026-12-14; first drafted 2026-12-06), written at the start of Phase 2 under the developer's standing approval of 2026-12-04.
  The developer answered the four questions under "Decisions" on 2026-12-14, and approved the vertical slice's scope
  (I3-500) with the recommended answers to its questions the same day.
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

## Vertical-slice scope (I3-500, approved 2026-12-14)
The slice is one sector played from a new world to its boss, then the game goes on into new sectors with the same
content. Everything below is data and game code on the Phase 2–3 engine and kits plus Phase 4's `kit.stats`,
`kit.inventory` and `kit.interaction`; numbers are starting values, tuned in play.

### The run
- **New world:** a seed (random, or typed in a dev build), sector (0, 0)'s safe room, the pistol, 6 health, no scrap.
- **The world is the run.** A save slot holds one world; the title shows up to **3 slots** (Continue a slot, New world
  in an empty one, delete with `ConfirmDialog`). Nothing carries over between worlds in the slice (no meta
  progression).
- **Death:** back to the sector's safe room with full health (decision 1); the fight in progress resets; weapons and
  upgrades are kept; **half of the unspent scrap is lost** (question 2).
- **The sector's end:** killing the boss shows a victory screen (time, rooms cleared, upgrades taken), then play goes
  on: the sector's exits open and new sectors generate as in `demo-world` (question 3).
- **Saving:** as `demo-world` (a won fight, a key, a purchase, pause, every 60 s, suspend), plus the player's weapons,
  upgrades and scrap.

### The slice's sector
- Rules: grid 6, **12–14 rooms** including the safe room, one treasure room (a leaf) and the boss room (deepest,
  locked; its key in another room). The ten `demo-world` modules, with spawner markers in the fight rooms.
- **Difficulty by depth:** the game picks each spawner's enemy when its room loads, from a table keyed by the room's
  depth from the safe room, with the room's seed (so a room is the same after a reload): depth 1–2 the three
  archetypes, depth 3+ adds the variants, rooms next to the boss room have one more spawner wave.
- **Loot:** enemies drop 1 scrap (chasers) to 3 (variants); crates and barrels 0–2 scrap or a heart, from loot tables
  (`kit.inventory`); scrap is picked up by walking over it.
- **The safe room** has a **workbench** (`Workbench_Decorated`): interact (E, X, or the touch context button) to see 3
  upgrades drawn from the pool and buy one with scrap (cost 10, then +5 each purchase).
- **The treasure room** has a **weapon rack** with one weapon the player does not have, and a free choice of 1 upgrade
  from 3.
- **Lockers** (`Locker`) in about 2 normal rooms hold a weapon or 5–10 scrap (loot table).

### Weapons (4; `Weapon` component values)
| Weapon | Model | Fire | Values |
|---|---|---|---|
| Pistol (start) | `Gun_Pistol` | single, held | rate 6, speed 18, damage 1, range 18, knockback 0.6 |
| Rifle | `Gun_Rifle` | automatic | rate 11, speed 22, damage 1, spread 5°, range 20, knockback 0.4 |
| Scatter | `Gun_Rifle`, its own material | 6 shots in a 40° arc | rate 1.6, speed 16, damage 1, range 9, knockback 1.5 |
| Lance | `Gun_Sniper` | slow, piercing | rate 1.2, speed 40, damage 5, pierce 3, range 30, knockback 1.2 |

The player carries **one weapon**; taking another drops the held one where it stands, so it can be taken back
(question 1). The held weapon shows in the player's hand and on the HUD.

### Upgrades (8; `kit.stats` modifiers, kept for the world)
| Upgrade | Effect | Stack |
|---|---|---|
| Quick Hands | fire rate +20% | up to 3 |
| Heavy Rounds | damage +1 | up to 2 |
| Long Barrel | projectile speed +25%, range +20% | up to 2 |
| Piercing | pierce +1 | up to 2 |
| Twin Shot | +1 projectile in an 8° arc | 1 |
| Vitality | max health +2, heals 2 | up to 3 |
| Fleet Foot | move speed +12% | up to 2 |
| Quick Dodge | dodge cooldown −30% | 1 |

Upgrades apply to whatever weapon is held (they modify the player's stats, which the weapon reads). An upgrade at its
stack limit is not offered.

### Enemies (3 archetypes and 3 variants)
| Enemy | From | Change |
|---|---|---|
| Chaser, Shooter, Spreader | Phase 2 | as in `demo-arena` |
| Brute | Chaser | scale 1.4, 4 health, speed −30%, knockback taken −70%, contact damage 2 |
| Gunner | Shooter | bursts of 3 aimed shots |
| Spinner | Spreader | a turning spiral (`spin`) instead of rings |

Variants keep their archetype's look with an outline colour of their own, so they read at a glance (pillar 1).

### The boss: the Warden
- The dummy model at scale 2.2 with its own outline, 300 health (a slice player deals about 5–8 damage a second with
  misses, so a fight of about 45–60 s), in the boss room (2 × 2 cells). A health bar (`HudBar`) at the top while the fight runs.
- **Phase 1** (100–66%): walks towards the player; a ring of 12 slow shots every 2 s.
- **Phase 2** (66–33%): stands in the middle and fires a turning spiral; calls 2 chasers every 8 s.
- **Phase 3** (below 33%): faster; aimed bursts of 5 between rings.
- Between phases it is shielded for 1 s, with a flash and a camera shake. On its death: a burst of particles, scrap,
  the victory screen.

### Menus, settings and sound
- Title (slots), pause (resume, settings, quit to title), settings (music, effects and UI volume; controls with
  `RebindMenu`; the touch layout with `TouchLayoutEditor`; graphics quality: shadows on or off and the shadow map
  size), game over is not needed (death returns to the safe room), victory.
- Music: one exploration track and one fight track, crossfaded when a fight starts and ends; the sound categories
  mixed (music, effects, UI). Audio from CC0 sources or made for the game; any new asset source is asked first.

### Budgets
As the earlier phases: at most 250 render calls on the phone, no frame over budget on the phone while playing
(I3-590, with F3-043 risk 6), a save under 8 KB with the player's items, 60 fps on desktop and the emulator.

### Out of scope for the slice
Meta progression between worlds, more than one boss, story and dialogue, more weapon slots, active items, co-op,
content that differs between sectors.

### Questions for the developer (answered 2026-12-14: the recommended answers, all four)
1. **Weapon slots:** one held weapon, swapped by picking up (recommended: no swap button, simpler on touch), or two
   slots with a swap button?
2. **Death penalty:** lose half the unspent scrap (recommended: death costs something but no progress), or nothing?
3. **After the boss:** a victory screen and play goes on into new sectors (recommended: the world stays the game), or
   the slice ends at the victory screen?
4. **Typed seed:** only in dev builds (recommended), or a seed field on the New world screen (needs a text field
   style in the skin)?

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
5. **Slice scope (2026-12-14):** approved as proposed, with the recommended answers: one held weapon swapped by
   picking up; death loses half the unspent scrap; after the boss a victory screen and play goes on; a typed seed only
   in dev builds.
