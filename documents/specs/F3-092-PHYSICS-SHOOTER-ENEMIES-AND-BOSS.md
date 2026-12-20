# F3-092 — The physics shooter: enemies and the boss

- Status: Implemented 2026-12-20 (I3-960); approved by the developer 2026-12-18 with the rest of Phase 5b's specs
  (F3-076 to F3-094), every proposal as written; the phone run (criterion 5) is still to be made
- Phase: 5b
- Module / package: `games/<name>` (`.enemy`, `.boss`); names follow F3-091's choice (proposed *Tumble Valley*)
- Depends on: F3-091; F3-084 (shots), F3-085 (senses, swarm), F3-086 (paths), F3-087 (props), F3-088 (explosions),
  F3-089 (ragdolls), F3-090 (the arena)
- Tasks: I3-960

## Goal
**Three enemies and a boss that use the place as a weapon** (GD3-002 pillar 1): each can be beaten with a barrel, a
ledge or a platform as well as with a gun, and each uses heights in its own way.

## Scope
- **Enemies** (proposed; names fit the proposed setting):
  1. **Scuttler** — small, fast, comes in swarms of 4–8, bites. Light: shots and blasts throw it far, pits kill it.
     Cannot jump; drops down ledges (F3-086). Teaches knocking enemies off edges.
  2. **Lobber** — keeps to high ground (prefers cells above the player within 12 m), lobs bombs that bounce and
     explode (F3-088, gravity shots, F3-084). Its bombs can be shot in the air and set barrels off. Teaches using
     heights and cover.
  3. **Bruiser** — heavy, slow, armoured from the front; charges and shoulders props at the player (pushes bodies in
     its way, F3-084's push). Stunned for 2 s when hit by an explosion or a heavy prop over 6 m/s; weak from behind.
     Teaches throwing the place at enemies.
  - All: capsule characters with senses and swarm movement on physics (F3-085), paths over heights (F3-086), become
    ragdolls on death (F3-089), drop items (F3-093). At most 24 at once (GD3-002).
  - Behaviour as small state machines (`kit.ai`, F3-030): idle, alert (heard or saw), chase, attack, stunned, dead.
- **Spawning:** by area: each area's theme and depth give a budget (from `enemies.json`); spawns come from places off
  the path, out of the player's view; an area closes its gates for its fight when entered (F3-041's room fights) and
  opens them when cleared.
- **The boss — the Foreman** (proposed): a large scrap machine in its arena (F3-090: a flattened ring with ramps to a
  raised rim, barrel racks and two moving platforms).
  - **Phase 1:** stays in the middle, rolls barrels down the ramps at the player from the racks; shooting a rolling
    barrel blows it up near the boss; three explosions near it open its armour.
  - **Phase 2:** walks, stomps (a shock that throws props and the player, F3-088 without damage at range), calls
    Scuttlers; the moving platforms carry the player above it to shoot its back.
  - **Phase 3:** at 30% health, tears up pillars and throws them (big props); fast; the remaining barrels are the way to
    stun it.
  - The boss's body: a compound of capsules (kinematic), animated; it does not ragdoll (it breaks into big pieces,
    F3-087).
- **Data:** `enemies/<id>.json` (health, speed, senses, attack, drops) and prefabs; `boss/foreman.json` (phases,
  thresholds, attack timings) so tuning needs no code.

## Non-goals
- More enemy kinds or bosses (later sectors).
- Enemies that use platforms on their own (they ride them only if standing on them).

## User-facing behaviour
Swarms of Scuttlers rush the player and fly off ledges when blasted; Lobbers on terraces rain bombs; Bruisers charge
through crates; the Foreman's arena is a fight with barrels, ramps and platforms.

## API sketch
Game code; the shape:
```java
// .enemy
public final class EnemyKinds { public static void register(StateMachines machines); }   // scuttler, lobber, bruiser
public final class EnemySpawner extends BaseSystem { /* spawns an area's budget out of view */ }
public final class LobberAim { /* picks high cells above the player within range, F3-086's grid */ }
public final class BruiserCharge { /* charge, push props, stun on heavy hits */ }
// .boss
public final class Foreman { /* phases as a state machine, data from boss/foreman.json */ }
public final class BarrelRack { /* releases barrels down the arena's ramps on the boss's command */ }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** n/a (game code); behaviour from data; classes small and named by what they do.
- **Names:** the game's words for enemies; engine words for engine things.
- **Units and conventions:** metres, seconds, health points.
- **Per-frame calls:** no allocation in enemy and boss updates.
- **Cost:** as F3-085's budget.
- **Internal state:** n/a.
- **Misuse:** n/a.

## Data model
`enemies/*.json`, `boss/foreman.json`, prefabs and ragdoll data (F3-089) for the enemies' skeletons.

## Dependencies
The game's core as F3-091. Enemy and boss models: KayKit packs already in the register (or a new pack, asked for first).

## Lifecycle/resource ownership
Enemies belong to their area; when an area unloads mid-fight the fight is reset (as Ember Shooter, F3-041).

## Error handling
Data errors at start with the file and field.

## Performance considerations
24 enemies on the phone with their senses, movement and 3 ragdolls within F3-094's frame budget.

## Worked example
```json
// enemies/lobber.json
{ "prefab": "prefab.lobber", "health": 40, "speed": 3.0, "senses": { "range": 16, "eyeHeight": 1.4 },
  "attack": { "weapon": "weapon.lob-bomb", "every": 2.2, "prefersHeight": 1.5 }, "drops": "loot.lobber" }
```

## Acceptance criteria
1. Each enemy can be killed by a gun, by a thrown or exploding prop, and (Scuttler, Lobber) by being knocked off an edge
   or into a pit; scripted headless tests show each way.
2. Lobbers move to higher cells when they can; Bruisers push crates; Scuttlers drop ledges but do not walk off cliffs.
3. The Foreman's three phases run from data; it can be beaten using barrels and platforms (a scripted run).
4. Enemies become ragdolls thrown by the killing hit; never more ragdolls than the level allows.
5. 24 enemies on the phone within the budget.

## Tests
State machine tests per enemy, `LobberAimTest`, `BruiserChargeTest`, `ForemanPhasesTest`, a headless fight in the
arena with scripted player input.

## Risks/open questions
1. **Enemies and boss are proposals**; the developer may rename or replace them in this review.
2. **Pillar 1 in practice:** whether places are used as weapons is judged in play; tuning in data.

## Implementation notes (I3-960, 2026-12-20)
**Layout** (checked by `TumbleArchitectureTest`): `enemy` and `boss` join F3-091's feature packages. They know the
valley (`world`) but not the player, the camera, the weapons or the HUD (they are told the player's entity and the
health system); `enemy` does not know `boss`. The scene's `ValleyFoes` puts them together; no class is over 360 lines.

**Names as proposed.** The sketch's classes became: `EnemyBrains` (idle, stunned and the Scuttler's chase),
`LobberStates` (climb, lob), `BruiserCharge` (stalk, charge, rest, the armour and stuns, a system), `AreaFights` (the
sketch's `EnemySpawner`: budgets, spots, gates, clearing), `LobberAim`, and in `boss` the `Foreman` component with
`ForemanSystem` (the phases), `ForemanFight` (arena, gate, defeat), `BarrelRack` and `ForemanData`. `ValleyEnemies`
makes the enemies' systems; `EnemyData` and `EnemyKind` read the data, with `JsonFields` collecting every problem of a
file. The states are `kit.ai` brains (F3-030), so the spec's "alert" is the idle state turning to the kind's first
state on awareness, and "dead" is the ragdoll.

**Data.** `world/fights.json` (at most 24 alive, budgets by theme as base + per depth, the mix by theme, spawn
distances), `enemies/scuttler|lobber|bruiser.json` (cost, swarm size, bite, lob, charge, stun, armour, hard landing)
and `boss/foreman.json` (arena point, rim height, armour, racks, barrels, stomps and calls, rage). Errors name the file
and every wrong field (`EnemyDataTest`, `ForemanPhasesTest.dataErrorsNameTheFileAndTheField`). Health and speed live in
the prefabs, as for the player: Scuttler 2, Lobber 5, Bruiser 16, the Foreman 120.

**Areas' fights.** On entering an area that is not the safe one, the boss's or cleared, its budget by theme and depth
buys swarms of the theme's mix; spots are cells reachable from the player (a flow field) at least `fromPlayer` (10 m)
away, `offPath` (3 m) from the way between gates and out of the camera's view (relaxed step by step when none are),
Lobbers on the highest. A static barrier of 3 m closes each gate 0.8 m outside it; when the area's enemies are all down
the barriers go, the area is cleared in `WorldState` and `RoomCleared` is published. The player's death gives the fight
up (its enemies go, the gates open) and it is fought again on coming back; while a fight is on the gates stay shut, so
its area cannot unload. The dev `--walk` turns the areas' fights off, so the scripted run still reaches the arena.

**Enemies.**
- *Scuttler:* fast, small (0.45 scale), swarms of 4 to 8, bites (1 every 0.8 s), cannot jump, steps down ledges up to
  1.5 m and stops at higher ones.
- *Lobber:* plans a path with `PathFinder` to the nearest walkable cell at least 1.5 m above the player within 12 m
  (else the highest at least 0.6 m above), jumps on the path's jump links, and lobs bombs on a ballistic arc (1.1 s
  flight); a bomb is a bouncing sphere with health 1 (it can be shot in the air) that explodes after 2.4 s or at once
  when shot; its blast sets barrels off (F3-088).
- *Bruiser:* stalks, charges in a straight line for 1.6 s at 9 m/s when within 10 m and in sight, shoves dynamic props
  in front of it towards the player, hits the player once a charge, rests 1.8 s. Armour: shots within 140° of its
  front do nothing, from behind they count; an explosion within 6 m or a prop of 30 kg or more coming at it faster than
  6 m/s stuns it for 2 s, when shots count twice.
- *All:* a hard landing hurts by the speed over the kind's safe one (knocked off a ledge by a blast or a shot), the dead
  fall as ragdolls (`ragdoll.kaykit`, F3-089) pushed by the killing hit, 3 at once (6 at the highest graphics level, as
  demo-ground), and the entity goes when its ragdoll ends.

**The Foreman.** A 2.6-scale character (6 m tall, 900 kg, no knockback) brought to the middle of the ring when the
player first enters the arena; the gate closes behind. Its armour is its `Health.damageMultiplier`, set each step.
- *Barrels:* it stands still; the two racks on the rim let a barrel go every 2.8 s, on its side, rolling down the
  stairs and turned a little towards the player; three explosions within 8 m of it (not its own) open the armour.
- *Stomps:* it walks at the player (stopping 4.8 m away, and never onto a lift), stomps within 6 m every 4 s
  (`explosion.stomp`: 7 m, mostly push, 2 damage near), calls 4 Scuttlers every 12 s within the limit of 24, and shots
  count only from 3 m above it (the two lifts rise 4.5 m) or from within 120° behind it.
- *Rage* (at 30% health): faster, it throws scrap (220 kg boxes) at the player on a ballistic arc every 3.5 s; a blast
  near it stuns it for 2 s, when shots count twice.
- *Defeat:* it breaks into 6 big pieces thrown out with a blast that pushes but does not hurt, the gate opens, the arena
  is cleared and `ForemanDefeated(room, seconds)` is published for F3-093; the HUD shows its health bar during the
  fight and "The Foreman is down" after.

**The arena** (`places/foreman-arena.map.json`, rebuilt): a 3 m rim along the north side, two stairs of 8 steps from
the floor up to the racks, two lifts, four pillars, two covers, five barrels and four crates, all on the flat part of
the floor (about 8 to 56 m across and 8 to 24 m deep of the 64 x 32 m footprint: toward the edges the flattened ground
dips up to 0.8 m and then climbs 7 m, and a barrel put there fell through the ground).

**Found and fixed on the way.**
- *Spawning inside a system.* `World` adds a new entity's components after the running system, so `get` on a fresh
  prefab finds nothing there: thrown bombs, rolled barrels and scrap take their speed and turn through spawn overrides,
  and the Scuttlers the Foreman calls are set up at the next update.
- *Swarm order.* A `Swarm` that is off still sets its mover's move to zero (F3-030), so the brains now run after the
  `SwarmSystem` (the kit's example has them before), so that a charge or a climb keeps its move. A swarm switched on
  moves from the next step.
- *Layouts.* The streamer keeps its own copy of the valley's sector layout, so `RoomEntered` is matched by sector
  (`ValleyWorld.isHome`) and not by identity.
- *Ledges of boxes.* The places are flattened ground with box ledges, which the terrain's height does not show, so
  Swarm's ledge sense is given `SolidGround`: a ray down from 5 m above the terrain onto the static layer.
- *Props took no shots.* The game's barrels and crates had no `Hurtbox`, so the blaster's shots passed through them
  (F3-087's tests damage props directly); both prefabs have one now. Demo-ground's props have the same gap (follow-up).
- *Ragdolls.* The game had no `Ragdolls` system; `ValleyFoes` adds it before the animation systems.
- *The Foreman rode the lifts.* Walking at a player on a lift it stepped onto the lift and rose with it; it now keeps
  its body off the lifts and stops farther from the player.

**Deviations.**
- *Pillars are not torn up:* in its rage the Foreman throws scrap boxes; the pillars stay as cover.
- *No pits:* the valley has no pits yet, so knocking a light enemy off a ledge kills it by the landing's damage.
- *Drops wait for F3-093* (`drops` is read but nothing is dropped yet).
- *Models:* the three enemies and the Foreman are KayKit's dummy (already in the register) at different scales and
  tints with a toon rim; no new pack was asked for.
- *The boss's body* is one large capsule character, not a kinematic compound of capsules; it breaks into pieces.
- *The Lobber's grid sees the terrain only:* it climbs hills of the valley's ground, not the places' boxes.

**Tests** (`games/tumble-valley`, 54 with F3-091's 21): `EnemyKillsTest` 9 (each kind by the gun, each by an exploding
barrel, a Bruiser by two, Scuttler and Lobber knocked off a 4 m ledge; the Bruiser's front armour), `EnemyBehaviourTest`
5 (a Lobber climbs a 1 m hill and throws 5 bombs from it, a Bruiser charges, shoves a crate 13.9 m and hits once a
charge, a heavy crate stuns it, Scuttlers step down 1 m but stay on a 4 m block, the dead become ragdolls pushed by the
killing hit), `LobberAimTest` 4, `AreaFightsTest` 3, `EnemyDataTest` 4, `ForemanPhasesTest` 6 (the gate and the Foreman
on entering, the arena's barrels on its floor, the armour shut until three blasts, stomps, calls and shots only from
above or behind, the rage, scrap and the stun, a scripted fight that beats it with 6 rack barrels in 15.6 s and the west
lift in 53 s more, the Foreman never off the floor, data errors), `EnemyCostTest` 2 (24 enemies make 0 bytes of garbage
in 120 frames; a frame with 24 and physics takes 0.70 ms median, 1.05 ms at the 95th percentile, headless on desktop).
Ragdolls start only when the render pass hands them the bones, so how they fly and the limit at once are seen on the
desktop run.

**Desktop run** (`--seed 7 --walk`, RTX 4070): the walk still reaches the arena with the areas' fights off (626 to 771
frames through 4 areas), the gate closes and the Foreman's fight begins: its bar at the top, barrels rolling down the
stairs from the racks, the dev line with enemies and ragdolls. Frames were slow this afternoon: median 5.54 ms but the
95th percentile 129 to 176 ms, and about one frame a second over 83 ms. JFR put the main thread's waiting in
`glfwSwapBuffers` and found one GC in the run, and the commit of I3-950 run the same way in a worktree was as slow (95th
148.63 ms), where it had measured 5.56 ms with one long frame on the day. So it is the machine's state at the time (the
window behind others, likely), not this task; to be measured again in front. The log also showed the arena's `barrel-5`
falling below the fall limit, which led to the move of the arena's objects onto its flat floor above.
