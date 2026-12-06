# F3-029 — `kit.combat`: weapons, projectiles and hits

- Status: Implemented (I3-350, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `kits/kit-gameplay`:
  - `dev.ember3d.kit.common`: hit shapes and trigger zones on planar colliders (Ember2D F-021's `Hitbox`, `Hurtbox`,
    `HitSystem`, `TriggerZone`, `TriggerZoneSystem`, left out of F3-008 until now);
  - `dev.ember3d.kit.combat` (new): weapons, fire patterns, pooled projectiles, impact decals.
- Depends on: F3-008 (`kit.common`), F3-023 (planar collision), F3-018 (instancing, decals), F3-028 (knockback is
  applied by `kit.character`), ADR3-007; GD3-001 (weapons, enemy fire); spike S3-07 (300 projectiles' cost)
- Tasks: I3-350

## Goal
GD3-001's fight: the player's pistol and the enemies' aimed bursts, rings and spirals fire many projectiles that
stop at walls (leaving a mark), hurt the other team, knock it back and flash it; chasers hurt on contact. Projectiles
are pooled entities drawn with instancing, so hundreds cost little (S3-07: 300 projectiles at 0.01 ms a step).

## Scope
### `kit.common`: hits and zones on planar colliders
- **`Hurtbox`** (marker): the entity's `Collider` can be hurt; it also needs `Health`.
- **`Hitbox`**: the entity's `Collider` deals damage to hurtboxes of other teams it overlaps, once per target per
  activation (Ember2D's rules): `damage` 1, `knockback` 0 (metres, pointing from the hitbox's centre to the
  target's), `active` true, `activeSeconds` 0 (with a value, it turns itself off that long after an activation
  starts), `destroyOnHit`, runtime `activation`, and `restart()`. A chaser's own mover collider can carry a `Hitbox`
  for contact damage; a melee swing is a trigger collider with a short `activeSeconds`.
- **`HitSystem(world, health, collision)`** (`FIXED`, after the `CollisionSystem`): tests each active hitbox against
  the hurtboxes with `Collision.overlaps` (shapes and heights), skipping its own team (`Team`, 0 without one) and
  itself. Damage goes through `HealthSystem.damage`, so invulnerability, `Damaged`, `HitFlash` and `kit.character`'s
  knockback follow.
- **`TriggerZone`** (`tag`, `team` -1 for any, `once`, runtime `fired`) and **`TriggerZoneSystem(world, events)`**:
  turns `TriggerEntered` and `TriggerExited` of `ember.collision` into `ZoneEntered` and `ZoneExited` for entities
  that pass the filters (Ember2D's rules), so `Spawner.waitFor` works with real triggers.
- `CommonKit.register` adds `Hitbox`, `Hurtbox` and `TriggerZone`.

### `kit.combat`
- **`Weapon`** (component, on the shooter):
  - Projectile: `projectile` (a prefab id, normally a `Transform` and an instanced `Model`), `speed` 18 m/s,
    `damage` 1, `knockback` 0.5 m, `range` 20 m, `radius` 0.1 m, `pierce` 0 (extra targets passed through),
    `impactDecal` ("" for none; a style name given to the `ProjectileSystem`), `mask` (collision layers met, all).
  - Firing: `rate` 6 (volleys per second), `burst` 1 (shots per volley) and `burstInterval` 0.08 s, `count` 1
    (projectiles per shot) spread evenly over `arc` degrees (360: a ring), `spin` (degrees added per shot: spirals),
    `spread` (a random ± degrees per projectile), `muzzleDistance` 0.6 m ahead and `muzzleHeight` 1 m up.
  - Control, written by gameplay, AI or the game's twin-stick wiring: `firing` (held), `aimX`, `aimZ` (zero: the
    entity's facing).
  - State: `cooldownLeft`, `shots` (shots fired so far, for muzzle flashes and sounds).
- **`WeaponSystem(world, projectiles)`** (`FIXED`): while `firing` and the cooldown is over, starts a volley
  (`1 / rate` cooldown); a volley fires `burst` shots `burstInterval` apart, even if `firing` is released; each shot
  fires `count` projectiles from the muzzle through `ProjectileSystem.fire`. The aim angle is taken per shot, so a
  burst follows a moving aim.
- **`ProjectileSystem(world, time, prefabs, events, collision, health, decals)`** (`FIXED`; `decals` may be null):
  - `fire(weapon, owner, x, y, z, dirX, dirZ)`: takes an entity from the pool of `weapon.projectile` (an
    `EntityPool` per prefab, kit.common), places and turns it, and remembers the shot's values (copied from the
    weapon; the team is the owner's). Returns the entity. Games can fire without a `Weapon` component by passing a
    `Weapon` used as a projectile type.
  - `warm(prefab, count)` creates pooled entities ahead of play; `decalStyle(name, style)` names an impact decal.
  - Every step each projectile moves `speed × delta` in pieces of at most 0.25 m. At each piece it looks for what
    its circle overlaps at its height (`Collision.overlapCircle` with its mask):
    - a **target** (an entity with `Hurtbox` and living `Health`, not the owner, of another team, not hit before by
      this projectile): damaged through `HealthSystem.damage` with knockback `knockback` metres along the
      projectile's direction. An invulnerable target (a dodging player) is passed through untouched. After the hit
      the projectile goes on if it has `pierce` left, otherwise it ends;
    - a **wall** (any collider without a `Mover`, `Health` or trigger): the projectile ends at the wall's surface,
      found with a circle cast, and leaves its impact decal facing out of the wall;
    - movers without a hurtbox and the projectile's own team are passed through.
  - A projectile ends at its range. Ending returns its entity to the pool (`Despawn`).
  - **`ProjectileImpact(projectile, target, x, y, z, normalX, normalZ)`** is queued at every hit and wall impact
    (`target` is the wall or the hurt entity), for particles and sound (I3-370, I3-380).
  - `active()` counts projectiles in flight.
- **`CombatKit.register(registry)`** registers `Weapon`.

## Non-goals
- Hitscan weapons (lasers), homing, gravity or arcs (grenades), area damage: later phases or games.
- Ammunition, reloading, weapon switching and pickups: game code in Phase 2 (GD3-001's weapon list is Phase 4).
- Particles, muzzle flashes and sound: I3-370 and I3-380 listen to `ProjectileImpact` and `Weapon.shots`.
- Recoil and screen shake: the game (`CameraShake`, F3-019) on `Damaged` or `shots`.
- Projectile-to-projectile hits (shooting bullets down).

## User-facing behaviour
The player's pistol fires six fast shots a second towards the aim; they stop at walls with a scorch mark and hurt
enemies, which flash and are pushed back. Enemy shooters fire bursts, spreaders fire rings and spirals; dodging
through their shots costs nothing during the dodge's invulnerability.

## API sketch
```java
package dev.ember3d.kit.common;

@PublicApi public final class Hurtbox { }
@PublicApi public final class Hitbox {
    public int damage = 1;
    public float knockback;
    public boolean active = true;
    public float activeSeconds;
    public boolean destroyOnHit;
    public int activation;
    public void restart();
}
@PublicApi public final class HitSystem extends EntitySystem {            // FIXED
    public HitSystem(World world, HealthSystem health, Collision collision);
}
@PublicApi public final class TriggerZone { public String tag = ""; public int team = -1; public boolean once, fired; }
@PublicApi public final class TriggerZoneSystem extends EntitySystem {    // FIXED, no per-entity work
    public TriggerZoneSystem(World world, EventBus events);
}
```

```java
package dev.ember3d.kit.combat;

@PublicApi public final class Weapon {
    public String projectile = "";
    public float speed = 18f;
    public int damage = 1;
    public float knockback = 0.5f, range = 20f, radius = 0.1f;
    public int pierce;
    public String impactDecal = "";
    public int mask = ~0;
    public float rate = 6f;
    public int burst = 1;
    public float burstInterval = 0.08f;
    public int count = 1;
    public float arc, spin, spread;
    public float muzzleDistance = 0.6f, muzzleHeight = 1f;
    public boolean firing;
    public float aimX, aimZ;
    public float cooldownLeft;
    public int shots;
}
@PublicApi public final class WeaponSystem extends EntitySystem {          // FIXED
    public WeaponSystem(World world, ProjectileSystem projectiles);
}
@PublicApi public final class ProjectileSystem extends EntitySystem {      // FIXED
    public ProjectileSystem(World world, Time time, PrefabLibrary prefabs, EventBus events, Collision collision,
            HealthSystem health, Decals decals);
    public ProjectileSystem decalStyle(String name, DecalStyle style);
    public void warm(String prefab, int count);
    public int fire(Weapon weapon, int owner, float x, float y, float z, float dirX, float dirZ);
    public int active();
}
@PublicApi public record ProjectileImpact(int projectile, int target, float x, float y, float z, float normalX,
        float normalZ) { }
@PublicApi public final class CombatKit { public static void register(ComponentRegistry registry); }
```

```java
// in a scene's enter: systems in this order
HealthSystem health = new HealthSystem(world(), context.events());
ProjectileSystem projectiles = new ProjectileSystem(world(), context.time(), context.prefabs(), context.events(),
        collision, health, context.renderer().decals()).decalStyle("scorch", scorch);
projectiles.warm("prefab.bullet", 200);
world().addSystem(new TwinStickControlSystem(world(), context.input()));
world().addSystem(new CharacterSystem(world(), context.events(), collision));
world().addSystem(new WeaponSystem(world(), projectiles));
world().addSystem(projectiles);
world().addSystem(new CollisionSystem(world(), collision));
world().addSystem(new HitSystem(world(), health, collision));
world().addSystem(health);
// each frame, the game wires the player's control to its weapon (kit packages do not see each other)
weapon.firing = control.firing; weapon.aimX = control.aimX; weapon.aimZ = control.aimZ;
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a `Weapon` with a projectile prefab on the shooter, `firing` and the aim set each frame, the
  systems added once.
- **Names:** "weapon" is in the architecture test's list of genre words, which applies to `ember-core` only
  (`engineRules`); kit feature packages are where genre concepts live (ADR3-007), so `Weapon` belongs in
  `kit.combat`. Projectile, impact, hitbox, hurtbox, pierce, spread, burst: the
  genre's words.
- **Units and conventions:** metres, seconds, degrees; directions (x, z); knockback in metres (F3-028).
- **Per-frame calls:** none from the game besides the control fields. The systems allocate nothing per step after
  warm-up (an allocation test checks a weapon firing into open space); `ProjectileImpact` is one record per hit.
- **Cost:** per projectile and step, one circle overlap query per 0.25 m piece; per hitbox, one overlap test per
  hurtbox.
- **Internal state:** the projectiles' values are kept in arrays inside `ProjectileSystem`, not in components (a
  pooled entity's components are attached only after the system that obtained it, as `EntityPool` documents).
- **Misuse:** an unknown projectile prefab throws from `PrefabLibrary` on the first shot; an unknown decal style name
  is logged once and no decal is made; `rate` 0 never fires; a non-positive `burst` or `count` counts as 1.

## Data model
Prefabs:

```json
"Weapon": { "projectile": "prefab.bullet", "rate": 6, "speed": 18, "impactDecal": "scorch" },
"Hitbox": { "damage": 1, "knockback": 1 },
"Hurtbox": {},
"TriggerZone": { "tag": "player", "once": true }
```

A projectile prefab is a `Transform` and a `Model` (instanced, F3-018); no collider (projectiles query, they are not
in the collision grid).

## Dependencies
- `kit.common` now uses `ember.collision` (hits and zones). `kit.combat` uses `kit.common`, `ember.collision`,
  `ember.data` (`PrefabLibrary`), `ember.render` (`Decals`, `DecalStyle`), `ember.ecs`, `ember.event` and libGDX.
- No new libraries.

## Lifecycle/resource ownership
- Projectile entities belong to the `ProjectileSystem`'s pools; ending a projectile returns it. A scene's exit
  destroys the world as usual.
- `HitSystem` keeps a small record per hitbox entity, dropped when the entity dies.
- `TriggerZoneSystem` subscribes with `EventBus.on`, so a scene's exit cancels it.

## Error handling
See "Misuse". A projectile whose entity was destroyed elsewhere is dropped quietly.

## Performance considerations
S3-07 measured 300 projectiles with its own code at about 0.01 ms per step on desktop. The kit's projectiles use the
collision grid; `ProjectileBenchmarkTest` measures 300 projectiles in a room of 60 hurtable movers and asserts under
0.5 ms per step on desktop (best of five batches).

## Worked example
`ProjectileSystemTest`'s room: a player (team 1) with a pistol fires at a chaser (team 2) behind which stands a wall:
the shot damages and knocks back the chaser; a second shot with the chaser moved away hits the wall and leaves a
scorch decal facing out of it; a spreader's 12-projectile ring with 15° of spin turns its next ring. `demo-arena`
(I3-390) plays it.

## Acceptance criteria
1. A hitbox damages an overlapping hurtbox of another team once per activation, with knockback from its centre;
   never its own team or itself; `restart()` and `activeSeconds` work; `destroyOnHit` despawns it.
2. A trigger zone turns collision trigger events into `ZoneEntered` and `ZoneExited` through its tag, team and once
   filters.
3. A weapon fires at `rate` while `firing`, bursts `burst` shots `burstInterval` apart, `count` projectiles evenly
   over `arc` (a full ring at 360), turns by `spin` per shot, and aims along `aim` or the facing; `shots` counts.
4. A projectile flies at `speed` from the muzzle and ends at `range`, returning its entity to the pool (reused by the
   next shot).
5. A projectile damages the first target of another team it meets, with knockback along its flight, passes through
   its own team, movers without a hurtbox and invulnerable targets, pierces `pierce` extra targets, and never hits
   the same target twice.
6. A projectile ends at a wall, at its surface, leaving its decal facing out of the wall; a `ProjectileImpact` is
   queued at every hit and wall.
7. Weapons and projectiles allocate nothing per step after warm-up when firing into open space.
8. 300 projectiles among 60 hurtable movers cost under 0.5 ms per step on desktop.
9. `CommonKit.register` and `CombatKit.register` let prefabs create the new components; the kit's architecture rules
   pass.

## Tests
- `HitSystemTest` and `TriggerZoneSystemTest` (`kit.common`, headless with `Collision`): criteria 1-2, porting
  Ember2D's hitbox and zone cases to planar colliders.
- `WeaponSystemTest`: criterion 3. `ProjectileSystemTest` with a recording `Decals`: criteria 4-6.
- `CombatAllocationTest`: criterion 7. `ProjectileBenchmarkTest`: criterion 8.
- Prefab tests and `ArchitectureTest`: criterion 9.

## Risks/open questions
1. Proposed: projectiles keep their values in the system, not in a component, so a game cannot read one projectile's
   damage; `ProjectileImpact` and `active()` are what it sees. Taken as proposed.
2. Proposed: invulnerable targets let projectiles pass (dodging through fire, GD3-001). Taken as proposed.
3. Proposed: a wall is any non-trigger collider without `Mover` or `Health`; a barrel with `Health` and `Hurtbox` is a
   target, one with `Health` but no `Hurtbox` stops shots like a wall. Taken as proposed.
4. Risk: walls thinner than a 0.25 m piece plus the projectile's radius can be tunnelled through at high speed. Level
   walls are thicker; the piece length is a constant that can shrink if a game needs it.

## Implementation notes (2026-12-06, I3-350)
- **Code:**
  - `kit.common`: `Hitbox`, `Hurtbox`, `HitSystem`, `TriggerZone`, `TriggerZoneSystem` (ported from Ember2D onto
    `ember.collision`); `CommonKit.register` adds the three components.
  - `kit.combat`: `Weapon`, `WeaponSystem`, `ProjectileSystem`, `ProjectileImpact`, `CombatKit`.
- **Tests (all headless, `kit-gameplay`):**
  - `HitSystemTest` (3) and `TriggerZoneSystemTest` (2): criteria 1-2. `CommonKitTest`'s listing now expects the
    three components (it asserted they were missing until Phase 2).
  - `WeaponSystemTest` (4): criterion 3. `ProjectileSystemTest` (5, with a recording `Decals`): criteria 4-6.
  - `CombatAllocationTest` (1): criterion 7. Four weapons (pistol, burst, spinning ring, shotgun) fire into open
    space; 0 bytes over 1 000 steps after a warmed measuring pass.
  - `ProjectileBenchmarkTest` (1): criterion 8. 300 projectiles among 60 hurtable movers in a walled room:
    **0.041 ms per step** (best of five batches) on the development machine, against the 0.5 ms limit.
  - `CombatKitTest` (1) and the existing `ArchitectureTest`: criterion 9.
- **Not checked on screen:** projectiles are drawn by the game's instanced prefab; the first run with models is
  `demo-arena` (I3-390).
- **Deviations:**
  - `ProjectileSystem` also takes the `Time` (systems get no step length in `begin`, where it works on its own list)
    and the `EventBus` (for `ProjectileImpact`); the spec is corrected.
  - `WeaponSystem` starts a volley when the cooldown is within 1e-6 s of 0, so float rounding does not slip a volley
    by one step.
