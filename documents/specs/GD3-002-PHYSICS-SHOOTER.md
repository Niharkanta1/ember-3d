# GD3-002 — A top-down shooter with physics

- Status: **Approved by the developer 2026-12-18, with every proposal as written** (questions 3 and 4 included).
  **Decided by the developer (2026-12-16):** a second shooter,
  seen from above, with destructible props, explosions, ragdoll enemies, and jumping and platforms; a full game, built
  after Phase 5, which keeps its two platformer demos; a **generated world whose ground is uneven, not a plane, with
  different props and items on it**. The rest was a proposal until the approval
- Phase: 5b, after Phase 5
- Module: `games/<name>`; Android minSdk 29 (ADR3-004, amended)
- Depends on: ADR3-005 (amended: Jolt through xJolt), Phase 5 (`ember-physics`, `kit-physics`, animation), spikes
  S3-09 and S3-10

## The game in one paragraph
A single-player top-down shooter with a cartoon look in which the place is the weapon. The world is generated from a
seed: hills, hollows, slopes and ledges, strewn with props and items. Crates and barrels tumble and roll downhill, shots
push what they hit, and explosions throw props and enemies about.

## What makes it different from Ember Shooter
| | Ember Shooter | This game |
|---|---|---|
| World | generated rooms | generated landscape: areas joined by paths |
| Floor | flat | uneven ground with slopes and ledges, pits, moving platforms |
| On the floor | props placed in each room | props and items scattered by the generator |
| Player | walks, dodges | also jumps and can fall |
| Props | stand still, break | are pushed, thrown, stacked, broken |
| Explosions | damage | damage and throw |
| Defeated enemies | play an animation | become ragdolls |
| Collision | `ember.collision`, flat | `ember-physics`, 3D |
| Android | 23 | 29 |

Ember Shooter is not changed and stays playable on API 23.

## Pillars (proposed)
1. **The place is a weapon:** most enemies can be beaten with a barrel, a ledge or a platform as well as with a gun.
2. **Readable chaos:** physics never hides a shot. Debris does not stop the player, and shots are drawn over it.
3. **Same on phone and desktop:** the limits below are set on the phone.

## The world
Decided 2026-12-16: generated, uneven ground, areas joined by paths, different props and items. The rest is proposed.
- **Plan first, ground second.** Today's generator (`kit.procgen`, ADR3-006) makes a plan of areas, paths, gates, keys
  and special places from the seed. It is kept; what is new is how an area is built: ground instead of a floor, and
  cliffs, rocks and water instead of walls.
- **The ground** is one height for every spot, computed from the seed and the place, so neighbouring areas meet
  without a step in whatever order they load. Paths and gates are smoothed. Slopes are either walkable (up to 45
  degrees) or clearly cliffs, nothing between.
- **Every area has a theme** (for example forest, quarry, ruins) that sets its ground colours, how rough it is, and its
  list of props.
- **Props and items are scattered** by rules from data: how many, how far apart, on which slope, near what. Barrels like
  groups, crates lie at walls, items lie where a detour leads. The way between the gates is always kept free.
- **Hand-made places** from the map editor are set into the ground for what a generator does badly: moving platforms,
  jump passages, the boss's arena, the safe place.
- **Checks** on every generated area: each gate can be reached on foot, no prop inside another, items can be reached. An
  area that fails is built again with the next number from the seed.
- **The same world on every device:** heights and scattering use exact arithmetic, as the generator does today.

Areas are the size of today's rooms or somewhat larger. `VISION.md`'s line on open worlds was narrowed to allow them
(2026-12-16).

## What physics does
- **Ground:** one collision mesh per area, made with the area and removed with it. S3-02 ran on such a mesh of 24 x 24 m.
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
| Ragdolls at once | 3 on the phone, 6 on desktop by quality tier; the oldest removed first, each removed when asleep or after 4 s (S3-09, accepted 2026-12-18) |
| Enemies at once | 24, as in Ember Shooter |

Bodies that rest should fall asleep. In S3-02 they mostly did not, which must be solved in Phase 5.

## What is reused and what is new
- **Reused:** rendering, effects, sound, input, weapons' data, health, stats, inventory, interaction, menus, saving, the
  generator's plan, streaming, minimap, the map editor.
- **Needs a physics version in `kit-physics`:** character movement, projectiles, hits, trigger zones, the enemies'
  senses and swarm movement. They use the flat `ember.collision` today.
- **Enemies finding their way over heights:** the grid of today knows one flat floor. Proposal: each cell gets a height
  and links to its neighbours by ramp or drop. This works as long as **no floor lies above another**, so no bridges one
  can also walk under. Full navmeshes wait for Phase 6.
- **Aiming from above over heights:** the pointer aims at what is under it, and a stick aims level from the player's
  height; small snapping to enemies on other heights. To be tried early, as it decides whether heights feel good.
- **Map editor:** hand-made places with props, ramps and platforms; a check that no floor lies above another.
- **Ground shown from above:** a mesh per area with colours by height, slope and theme in the cartoon look; no
  textures needed at first.

## Risks
1. **Ragdolls are untested.** xJolt has them, but whether they fit our skinned models and the phone is S3-09's
   question. Fallback: a fall animation with a single thrown body.
2. **Heights from above** are hard to judge. Shadows, ledge colours and a landing marker help; a prototype decides.
3. **Physics and saving:** the exact place of every crate is not saved; a visited room keeps broken props broken and
   puts the rest back, as Ember Shooter saves its world. Items taken stay taken. Results differ slightly between
   devices (S3-02), so no replays across them.
4. **Not Ember Shooter twice:** without places made for physics it would feel the same. Hence pillar 1.
5. **Everything rolls downhill.** On slopes loose props must be at rest when placed and fall asleep, or they wander off
   and cost time. Round ones are placed in hollows or flat spots.
6. **Generated ground can be dull or unfair.** Themes, hand-made places and the checks are the answer; tuned in play.
7. **Loading while playing:** making ground, its collision and 100 props must not cause a hitch on the phone (S3-10).

## Questions for the developer
1. **Structure:** answered 2026-12-16, a generated world with uneven ground, different props and items.
2. **Areas or open land:** answered 2026-12-16, **areas joined by paths.** An area can close for a fight, the camera and
   the phone have less to show, and today's generator fits.
3. **Size of the first version.** Approved 2026-12-18 as proposed: one sector of about 12 areas with 3 themes and a boss, 3 enemies, 4
   weapons, about 15 kinds of props and 8 kinds of items; then new sectors go on with the same content.
4. **Setting and name.** Approved 2026-12-18 as proposed: decide at the start of Phase 5b; until then "the physics shooter".

## Steps in Phase 5b (approved 2026-12-18)
1. Spikes S3-09 (ragdolls) and S3-10 (generated ground); a prototype area for aiming and jumping seen from above.
2. Ground, themes, scattering and the checks.
3. The physics versions of the shooter systems, and path finding with heights.
4. Props, breaking, explosions, ragdolls.
5. The game module with its areas, enemies, weapons, items, boss and menus.
6. Phone budgets and a guide chapter.

The task list with specs is written when Phase 5 is done and this design is approved.
