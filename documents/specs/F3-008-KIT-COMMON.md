# F3-008 — `kit-gameplay` module and `kit.common`

- Status: Implemented (I3-080, 2026-12-03). Approved by the developer 2026-12-03 with the proposed defaults.
- Phase: 0
- Module / package: `kits/kit-gameplay` (`dev.ember3d.kit.common`)
- Depends on: F3-001 (3D `Transform`, `world.transforms()`); F3-003 (component registry, prefabs, `PrefabLibrary.reset`);
  ADR3-007 (one kit module of feature packages); Ember2D F-021 and F-026 (the design being ported)
- Tasks: I3-080

## Goal
Create `kit-gameplay`, the single kit module of ADR3-007, with its first feature package, `kit.common`. It holds the
genre-free pieces every game in the roadmap needs:
- health and damage, with events;
- teams;
- despawning, entity pools and lifetimes;
- spawners;
- hit-flash timing.

These are ported from Ember2D's `kit-common`. The parts that need collision or Ink wait for their phases.

## Scope
Ported from Ember2D's `kit-common`, renamed to `dev.ember3d.kit.common`. Behaviour stays the same except for the
items under "Changed for 3D":
- **Health and damage:**
  - `Health`: max and current hit points, invulnerability window, damage multiplier, `destroyOnDeath`.
  - `HealthSystem` (`FIXED`):
    - `damage`: respects invulnerability, publishes `Damaged`, and publishes `Died` exactly once;
    - `heal` and `kill`;
    - `isInvulnerable`.
  - `Damaged` and `Died` events.
- **Teams:** `Team` (an id; entities without one are team 0).
- **Despawning and pools:**
  - `Despawn.despawn(world, entity)` returns pooled entities to their pool and destroys the others.
  - `EntityPool`: free, reset, re-attach; no new entities or components after warm-up. `ofPrefab` resets through
    `PrefabLibrary.reset`.
  - `Pooled`: the pool's marker.
- **Lifetimes:** `Lifetime` and `LifetimeSystem` (`UPDATE`, scaled time).
- **Spawners:**
  - `Spawner` and `SpawnerSystem` (`UPDATE`):
    - delay, interval, burst, total and max alive;
    - waits for a `ZoneEntered` event when `waitFor` names a zone;
    - publishes `Spawned` and `SpawnerFinished`.
  - The `ZoneEntered` and `ZoneExited` event records, so `waitFor` works. A game can publish them from its own trigger
    code until Phase 2's `TriggerZone` does it.
- **Hit flash:** `HitFlash` and `HitFlashSystem` (`UPDATE`, scaled time): flash timing on `Damaged` (see "Changed for
  3D").
- **`CommonKit.register(registry)`:** registers `Health`, `Team`, `Lifetime`, `Spawner` and `HitFlash` for prefabs.
- **Ported tests:** the parts of `CommonKitTest` that need no collision (8 of Ember2D's 12 cases, adapted to 3D), and
  `ArchitectureTest`.
- **Build:**
  - `settings.gradle` includes `kits:kit-gameplay`.
  - The module check lets it depend on `ember-core` only (rule 7).
  - The API check (F3-007) finds its sources by itself.

Changed for 3D:
- **Knockback is a 3D vector.**
  - `Damaged` becomes `(target, source, amount, healthLeft, knockbackX, knockbackY, knockbackZ)`.
  - `HealthSystem.damage` takes `(target, amount, source, knockbackX, knockbackY, knockbackZ)`.
  - The kit still only reports knockback; `kit.combat` and `kit.character` apply it (Phase 2).
- **Positions are 3D:**
  - `EntityPool.obtain(x, y, z)` (Ember2D: `obtain(x, y)`).
  - `Spawner.offset` is a `Vector3`, replacing Ember2D's `offsetX` and `offsetY`.
  - `SpawnerSystem` spawns at the spawner's world position plus `offset` turned by the spawner's world rotation,
    through `world.transforms()`. Ember2D used the local position and an unturned offset. In a hierarchy, the 3D form
    places spawns where the spawner really is, and a turned spawner turns its offset with it.
- **The hit flash does not touch rendering yet.**
  - Ember2D's `HitFlashSystem` wrote `Sprite.flash`, and Ember3D has no render components until Phase 1.
  - Here `HitFlash` gains a runtime `strength` (1 while flashing, 0 otherwise) next to `color`, `seconds` and `left`,
    and the system family is `HitFlash` alone.
  - The Phase 1 model spec adds a tint or flash field to its render component; `HitFlashSystem` then writes it.
    (Done in F3-016: `Model.flash`.)
  - The engine never reads kit components (rule 7), so the link has to go in that direction.
- **Package documentation** names the ADR3-007 rule: feature packages talk through `kit.common`'s events and small
  component interfaces.

Left out, each with its phase:
- `Hitbox`, `Hurtbox`, `HitSystem`, `TriggerZone` and `TriggerZoneSystem`. They test 2D `Collider` overlaps and come
  back on planar colliders (`ember.collision`) in Phase 2.
- `DialogueRunner` and `DialogueFunction` (blade-ink) move to `kit.dialogue` in Phase 7. blade-ink is not a
  dependency of `kit-gameplay` until then.

Architecture rules:
- **`EmberArchitectureRules` gains `kitFeatureRules("dev.ember3d.kit")`** for ADR3-007's package rules inside
  `kit-gameplay`:
  - a feature package depends only on `kit.common` among the kit packages;
  - `kit.common` depends on no feature package;
  - no package cycles.

  With only `kit.common` present the rules hold trivially. They are in place for Phase 2's `kit.character`,
  `kit.combat` and `kit.ai`.
- The kit's `ArchitectureTest` runs `kitRules` (Android-safe APIs, no threads, no file access, no reflection, public
  API) and the new `kitFeatureRules`.

## Non-goals
- Collision-based hits and trigger zones: Phase 2, on `ember.collision`.
- Applying knockback, and any movement: `kit.character` and `kit.combat`, Phase 2.
- Rendering the flash: Phase 1 (see above).
- Dialogue: `kit.dialogue`, Phase 7.
- A debug panel for the kit (F3-006, "Risks", item 5). Ember2D's `kit-common` has none, so `ember.debug` gets no
  `DebugPanel` interface here.

## User-facing behaviour
```java
// Game setup
config.components = registry -> {
    CommonKit.register(registry);
    registry.register(PlayerControl.class, PlayerControl::new);
};

// In a scene's enter(...)
HealthSystem health = new HealthSystem(world(), ctx.events());
world().addSystem(health);
world().addSystem(new LifetimeSystem(world()));
world().addSystem(new SpawnerSystem(world(), ctx.prefabs(), ctx.events()));
world().addSystem(new HitFlashSystem(world(), ctx.events()));
ctx.events().on(Died.class, e -> score += 10);

// Anywhere in gameplay code
health.damage(enemy, 1, player, push.x, 0f, push.z);
EntityPool sparks = EntityPool.ofPrefab(world(), ctx.prefabs(), "fx/spark", 16);
int spark = sparks.obtain(x, 0.5f, z);   // later Despawn.despawn(world(), spark), or a Lifetime on the prefab
```
Prefab data:
```json
{ "version": 1, "components": {
  "Transform": {},
  "Health": { "max": 5, "invulnerableSeconds": 0.3, "destroyOnDeath": true },
  "Team": { "id": 2 },
  "HitFlash": { "seconds": 0.1, "color": "#FF4040" },
  "Spawner": { "prefab": "enemy/slime", "interval": 3, "maxAlive": 4, "offset": [0, 0, 1.5] }
} }
```

## API sketch
```java
package dev.ember3d.kit.common;

@PublicApi public final class Health { public int max = 3, current = -1, damageMultiplier = 1;
    public float invulnerableSeconds = 0.5f; public boolean destroyOnDeath; public float invulnerableLeft; public boolean dead; }
@PublicApi public final class HealthSystem extends EntitySystem {
    public HealthSystem(World world, EventBus events);
    public boolean damage(int target, int amount, int source, float knockbackX, float knockbackY, float knockbackZ);
    public void heal(int target, int amount);
    public void kill(int target, int source);
    public boolean isInvulnerable(int target);
}
@PublicApi public record Damaged(int target, int source, int amount, int healthLeft,
                                 float knockbackX, float knockbackY, float knockbackZ) {}
@PublicApi public record Died(int entity, int killer) {}
@PublicApi public final class Team { public int id; }

@PublicApi public final class Despawn { public static void despawn(World world, int entity); }
@PublicApi public final class EntityPool {
    public EntityPool(World world, IntSupplier create, Consumer<List<Object>> reset, int warm);
    public static EntityPool ofPrefab(World world, PrefabLibrary prefabs, String prefab, int warm);
    public int obtain(float x, float y, float z);
    public void free(int entity);
    public boolean owns(int entity); public int freeCount(); public int inUse();
}
@PublicApi public final class Pooled { public EntityPool pool(); }

@PublicApi public final class Lifetime { public float seconds = 1f; public float left = -1f; }
@PublicApi public final class LifetimeSystem extends EntitySystem { public LifetimeSystem(World world); }

@PublicApi public final class Spawner { public String prefab = ""; public float interval = 2f; public int burst = 1,
    total, maxAlive = 5; public float delay; public String waitFor = ""; public final Vector3 offset = new Vector3();
    public boolean started; public float wait = -1f; public int spawned; }
@PublicApi public final class SpawnerSystem extends EntitySystem {
    public SpawnerSystem(World world, PrefabLibrary prefabs, EventBus events);
}
@PublicApi public record Spawned(int spawner, int entity) {}
@PublicApi public record SpawnerFinished(int spawner) {}
@PublicApi public record ZoneEntered(int zone, int entity, String name) {}
@PublicApi public record ZoneExited(int zone, int entity, String name) {}

@PublicApi public final class HitFlash { public float seconds = 0.1f; public final Color color = new Color(Color.WHITE);
    public float left; public float strength; }                      // strength: 1 while flashing (runtime)
@PublicApi public final class HitFlashSystem extends EntitySystem { public HitFlashSystem(World world, EventBus events); }

@PublicApi public final class CommonKit { public static void register(ComponentRegistry registry); }
```
```java
// ember-core test fixtures (archtest)
public static List<ArchRule> kitFeatureRules(String kitBase);   // ADR3-007 package rules inside kit-gameplay
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `CommonKit.register` once, the systems in a scene's `enter`, and `HealthSystem.damage` as the one way
  to hurt an entity, as in Ember2D.
- **Names:** Ember2D's. The 3D additions follow F3-001 and F3-003: `obtain(x, y, z)`, `offset` as a `Vector3`, and
  knockback as three components.
- **Units and conventions:**
  - metres and seconds;
  - knockback is a vector in world space;
  - `Spawner.offset` is in the spawner's local space (turned by its world rotation).
- **Per-frame calls:** none of the systems allocate per frame after warm-up. The exceptions are the event records
  (`Damaged`, `Died`, `Spawned`), which are allocated per event as in Ember2D, and spawning, which creates entities
  when no pool is used. `SpawnerSystem` keeps scratch `Vector3` and `Quaternion` objects.
- **Internal state:** `Pooled.inUse` and the pool reference stay package-private, as in Ember2D.
- **Misuse:**
  - `free` on an entity that is not in use throws, naming the entity;
  - a negative warm count throws;
  - a spawner with an unknown prefab throws `PrefabException` from `PrefabLibrary`, at its first spawn.

## Data model
- **Prefab fields:**
  - `Health`: `max`, `current`, `invulnerableSeconds`, `damageMultiplier`, `destroyOnDeath`.
  - `Team`: `id`.
  - `Lifetime`: `seconds`.
  - `Spawner`: `prefab`, `interval`, `burst`, `total`, `maxAlive`, `delay`, `waitFor`, `offset` (`[x, y, z]`).
  - `HitFlash`: `seconds`, `color`.
- **Runtime fields:** `Health.invulnerableLeft`, `Health.dead`, `Lifetime.left`, `Spawner.started`, `Spawner.wait`,
  `Spawner.spawned`, `HitFlash.left`, `HitFlash.strength`. These are public as in Ember2D, so the inspector shows
  them.
- **`ComponentSchema`:** writes the new components into the schema JSON for editors (F3-003), unchanged.

## Dependencies
- **`kit-gameplay`:** `api project(':ember-core')`; tests use `testFixtures(project(':ember-core'))`, JUnit, AssertJ and
  ArchUnit.
- **No new libraries.** blade-ink stays out until Phase 7.
- **Engine packages used:** `ember.core`, `ember.ecs`, `ember.event`, `ember.data`.

## Lifecycle/resource ownership
- **Systems** belong to the scene's world, and are created in `enter` as in Ember2D.
- **Event subscriptions** in `SpawnerSystem` (`ZoneEntered`) and `HitFlashSystem` (`Damaged`) are made in the scene's
  `enter`, inside the scene's event scope (`SceneManager` opens it on enter and closes it on exit). They end with the
  scene, as in Ember2D.
- **`EntityPool`** belongs to the game code that made it. Freed entities stay alive with only `Pooled`, and die with the
  world.

## Error handling
As in Ember2D:
- `damage` and `heal` on dead, missing or non-`Health` entities return false or do nothing;
- `Despawn` ignores dead entities;
- `free` throws for foreign or already-free entities;
- a spawner whose prefab fails throws from `PrefabLibrary`, with the prefab path in the message.

## Performance considerations
- **No per-frame allocation** in `HealthSystem`, `LifetimeSystem`, `HitFlashSystem`, or `SpawnerSystem` between
  spawns.
- `EntityPool` creates nothing after warm-up; one test checks this, as in Ember2D.
- `SpawnerSystem`'s world-space position costs one hierarchy walk per spawn, not per frame.

## Worked example
A slime spawner sits at (4, 0, 2), turned 90° (facing +X), with `offset` [0, 0, 1.5] and `maxAlive` 2.
1. Every 3 s it spawns `enemy/slime` at (5.5, 0, 2), until two are alive.
2. The player's sword calls `health.damage(slime, 1, player, 0f, 0f, 3f)`.
3. The slime's `HitFlash.strength` is 1 for 0.1 s, and `Damaged` carries the knockback (0, 0, 3) for `kit.combat` to
   apply in Phase 2.
4. At 0 health, `Died` is published once and the slime despawns (`destroyOnDeath`). The spawner then has room for a
   new one.

## Acceptance criteria
1. `kits/kit-gameplay` builds, its `ArchitectureTest` passes (`kitRules` and `kitFeatureRules`), and the module check
   and the API check pass with it.
2. The 8 ported `CommonKitTest` cases pass, adapted to 3D:
   - damage multiplier;
   - death fires once and can despawn;
   - lifetime and pooled entities;
   - pool reuse after warm-up with no new entities or components;
   - spawner interval, burst, total and cap;
   - spawner waiting for a zone;
   - components from data;
   - hit flash timing.
3. **New tests:**
   - knockback in three components in `Damaged`;
   - `obtain(x, y, z)` places the entity;
   - a turned, parented spawner spawns at its world position plus its turned offset;
   - `HitFlash.strength` goes to 1 on `Damaged` and back to 0 after `seconds`;
   - invulnerability and heal limits. Ember2D tested these inside a hitbox case, so they get a case of their own.
4. `kitFeatureRules` fails on an `archfixture` with a feature package that depends on another feature package, and
   on a `kit.common` class that depends on a feature package.
5. `gradlew build --offline` passes, including Android build and lint and the API check.

## Tests
- **`CommonKitTest`** (ported and adapted): the 8 cases above. Ember2D's 4 collision cases are left out and come back
  in Phase 2:
  - a hit damages once per activation;
  - teams, windows and destroy-on-hit;
  - an empty hurtbox uses the collider;
  - zones filter by tag and team.
- **`CommonKit3dTest`** (new): the 3D cases of criterion 3.
- **`ArchitectureTest`** (ported).
- **`EmberArchitectureRulesTest`** (in `ember-core`): `kitFeatureRules` against two new `archfixture` packages, one
  good and one bad.

## Risks/open questions
1. **Spawning at the world position with a turned offset** changes Ember2D's behaviour, which used the local position
   and an unturned offset. In 3D games spawners often hang under moving or rotating parents (a turret, a boss).
   **Proposed: world position, offset turned by the world rotation. The spawned entity's own rotation stays the
   prefab's.**
2. **Hit flash without rendering until Phase 1.** Alternatives:
   - leave `HitFlash` out until Phase 1;
   - port it now with timing only.

   Timing now lets Phase 0 and Phase 1 games and tests rely on the events and data. Phase 1 adds the render link
   (one field written by the system).
   **Proposed: port now with `strength`; Phase 1's model spec connects it.**
3. **`ZoneEntered` and `ZoneExited` before trigger zones exist.** Porting the records keeps `Spawner.waitFor` working
   and lets games publish them from their own trigger code. The risk is that Phase 2's trigger design wants different
   fields. **Proposed: port as is; Phase 2 may add fields, since records are cheap to extend before release.**
4. **`kitFeatureRules` belongs in `ember-core`'s test fixtures,** next to `kitRules`, because kits and games reuse them.
   This is a small change in `ember-core` (test fixtures only, no production code).

## Implementation notes (2026-12-03, I3-080)
- **Test layout.** The shared fixture (world, registry, event bus, prefab setup) is in an abstract `KitTestBase`.
  `CommonKitTest` (8 ported cases) and `CommonKit3dTest` (5 new cases) both extend it, so no case runs twice.
- **`kitFeatureRules` fixtures** live in their own test package root, `kitfixture` (`common`, `combat`, `ai`), next
  to `archfixture`, so the engine-rule fixtures and the kit-rule fixtures stay apart.
- **`kitFeatureRules`** is a custom ArchUnit condition (a feature package may depend only on itself and `common`;
  `common` depends on no feature) plus a slices cycle check over `<kitBase>.(*)..`. The test
  `EmberArchitectureRulesTest.kitFeaturePackagesUseOnlyKitCommon` proves both fire.
- **`HitFlashSystem` checks `world.isAlive(target)`** before reading `HitFlash`, so a `Damaged` event whose target was
  despawned before the event is handled is skipped instead of failing.
- **The turned-spawner test** parents with `setParent(spawner, parent, false)`, so the spawner's local position is
  the stated offset from the parent (the default keeps world placement).
- **`ZoneEntered`'s Javadoc** says Phase 2's trigger zones publish it and that games may publish it until then.
