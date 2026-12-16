# GD3-002 — A top-down shooter with physics

- Status: Draft 2026-12-16, for the developer's review. **Decided by the developer (2026-12-16):** a second shooter,
  seen from above, with destructible props, explosions, ragdoll enemies, and jumping and platforms; a full game, built
  after Phase 5, which keeps its two platformer demos. Everything else here is a proposal
- Phase: 5b (proposed), after Phase 5
- Module: `games/<name>`; Android minSdk 29 (ADR3-004, amended)
- Depends on: ADR3-005 (amended: Jolt through xJolt), Phase 5 (`ember-physics`, `kit-physics`, animation), spike S3-09

## The game in one paragraph
A single-player top-down shooter with a cartoon look in which the room is the weapon. Crates and barrels tumble, shots
push what they hit, explosions throw props and enemies about, and the rooms have ramps, ledges and moving platforms.

## What makes it different from Ember Shooter
| | Ember Shooter | This game |
|---|---|---|
| Floor | flat | ramps, ledges, pits, moving platforms |
| Player | walks, dodges | also jumps and can fall |
| Props | stand still, break | are pushed, thrown, stacked, broken |
| Explosions | damage | damage and throw |
| Defeated enemies | play an animation | become ragdolls |
| Collision | `ember.collision`, flat | `ember-physics`, 3D |
| Android | 23 | 29 |

Ember Shooter is not changed and stays playable on API 23.

## Pillars (proposed)
1. **The room is a weapon:** most enemies can be beaten with a barrel, a ledge or a platform as well as with a gun.
2. **Readable chaos:** physics never hides a shot. Debris does not stop the player, and shots are drawn over it.
3. **Same on phone and desktop:** the limits below are set on the phone.

## What physics does
- **Props:** rigid bodies from prefabs (mass, friction, health). Shots and walking into them push them. Broken ones are
  swapped for a few pieces that fade out after some seconds.
- **Explosions:** every body in a radius gets a push that falls off with distance; walls give cover (a ray). Barrels
  set each other off.
- **Ragdolls:** on defeat the enemy's animated model is handed to a ragdoll, which gets the last hit's push and is
  removed after a few seconds.
- **Jumping and platforms:** the capsule character of Phase 5, with its jump helpers; falling into a pit costs health
  and returns the player to the last safe ground.
- **Shots** stay moving points checked by rays, not bodies: cheaper, and they cannot miss at high speed.

## Limits (proposed, to be measured)
| On the phone at 60 FPS | |
|---|---|
| Moving bodies at once, props and pieces | 150 (S3-02: 200 took about 1.5 ms) |
| Ragdolls at once | 6, the oldest removed first (S3-09) |
| Enemies at once | 24, as in Ember Shooter |

Bodies that rest should fall asleep. In S3-02 they mostly did not, which must be solved in Phase 5.

## What is reused and what is new
- **Reused:** rendering, effects, sound, input, weapons' data, health, stats, inventory, interaction, menus, saving, the
  map editor.
- **Needs a physics version in `kit-physics`:** character movement, projectiles, hits, trigger zones, the enemies'
  senses and swarm movement. They use the flat `ember.collision` today.
- **Enemies finding their way over heights:** the grid of today knows one flat floor. Proposal: each cell gets a height
  and links to its neighbours by ramp or drop. This works as long as **no floor lies above another**, so no bridges one
  can also walk under. Full navmeshes wait for Phase 6.
- **Aiming from above over heights:** the pointer aims at what is under it, and a stick aims level from the player's
  height; small snapping to enemies on other heights. To be tried early, as it decides whether heights feel good.
- **Map editor:** props, ramps and platforms as prefabs; a check that no floor lies above another.

## Risks
1. **Ragdolls are untested.** xJolt has them, but whether they fit our skinned models and the phone is S3-09's
   question. Fallback: a fall animation with a single thrown body.
2. **Heights from above** are hard to judge. Shadows, ledge colours and a landing marker help; a prototype decides.
3. **Physics and saving:** the exact place of every crate is not saved; a visited room keeps broken props broken and
   puts the rest back. Results differ slightly between devices (S3-02), so no replays across them.
4. **Not Ember Shooter twice:** without rooms built around physics it would feel the same. Hence pillar 1.

## Questions for the developer
1. **Structure.** Proposed: **hand-made levels** from the map editor, finished one after another, because ramps,
   platforms and chains of barrels need design. The alternative is a generated world as in Ember Shooter.
2. **Size of the first version.** Proposed: 5 levels and a boss, 3 enemies, 4 weapons.
3. **Setting and name.** Proposed: decide at the start of Phase 5b; until then "the physics shooter".

## Steps in Phase 5b (proposed)
1. Spike S3-09, ragdolls; a prototype room for aiming and jumping seen from above.
2. The physics versions of the shooter systems, and path finding with heights.
3. Props, breaking, explosions, ragdolls.
4. The game module with its levels, enemies, weapons, boss and menus.
5. Phone budgets and a guide chapter.

The task list with specs is written when Phase 5 is done and this design is approved.
