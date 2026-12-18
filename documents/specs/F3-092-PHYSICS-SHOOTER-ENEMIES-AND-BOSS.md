# F3-092 — The physics shooter: enemies and the boss

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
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
