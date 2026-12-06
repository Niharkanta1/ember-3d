# F3-031 — 3D particles

- Status: Implemented (I3-370, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`:
  - `dev.ember3d.particles` (new): effects, the particle pool's API, emitter component and system;
  - `dev.ember3d.particles.internal`: the pool (no GL);
  - `dev.ember3d.render.internal`: drawing camera-facing quads from any billboard source (the decals' machinery);
  - `dev.ember3d.app`: `EngineContext.particles()`; `dev.ember3d.data`: registers `ParticleEmitter`.
  - `kits/kit-gameplay` (`kit.combat`): muzzle and impact effects on `Weapon`.
- Depends on: F3-011 (`ember.unlit`), F3-013 (fog), F3-018 (decals: one dynamic mesh, material queues), F3-029
  (weapons and impacts); GD3-001 (hits, muzzle flashes, deaths); spike S3-07 (combat budget)
- Tasks: I3-370

## Goal
GD3-001's fights need sparks where projectiles hit, a flash at the muzzle, a puff of smoke and debris when an enemy
dies, and a few steady sources (a burning barrel, a portal). Ember3D gets small, cheap particles: effects described
once in code or prefabs, bursts fired by name from anywhere, emitters on entities, all simulated on the CPU in reused
arrays and drawn as camera-facing quads in one draw call per texture and blend mode, like the decals.

## Scope
- **`ParticleEffect`**: what one kind of particle looks like and how a burst of it is thrown, read when particles are
  emitted (later edits do not change live particles):
  - `texture` (manifest ID of a `"texture"` asset; null uses the built-in soft round dot), `additive` (true: added to
    the colour behind, for sparks and flashes; false: alpha blended, for smoke and debris);
  - `count` (particles per burst, 12);
  - `minLifetime`, `maxLifetime` (seconds, 0.4-0.7), `minSpeed`, `maxSpeed` (m/s, 2-5);
  - `spread` (degrees from the burst's direction; 180 throws in all directions; default 180);
  - `gravity` (m/s² pulling down, 0), `drag` (fraction of speed lost per second, 0);
  - `startSize`, `endSize` (metres, 0.25 to 0), `startColor`, `endColor` (`Color`, alpha included; white to
    transparent white), interpolated over each particle's life;
  - `randomRotation` (true: each quad starts at a random angle), `minSpin`, `maxSpin` (degrees per second, 0);
  - `stretch` (seconds; > 0 stretches each quad along its motion by speed × stretch, for sparks and streaks; 0).
- **`Particles`** (`context.particles()`): the pool.
  - `define(name, effect)` names an effect (replacing one of that name); `effect(name)` returns it or null.
  - `burst(effect or name, x, y, z, dirX, dirY, dirZ)` emits the effect's `count`; `emit(effect or name, x, y, z,
    dirX, dirY, dirZ, count)` emits a given number. The direction need not be unit length; zero means up. Both
    return how many were emitted.
  - `clear()`, `count()`, `capacity()` / `setCapacity(n)` (default 2048, at most 16 384), `dropped()` (particles
    not emitted because the pool was full, since the start), `setSeed(seed)` (random numbers are the pool's own, so
    tests and replays repeat).
  - When the pool is full, new particles are dropped (and counted); live ones finish their lives.
  - Particles move while the world is drawn, by the scaled frame delta (they freeze while the game is paused), and
    are cleared when the scene's world changes. They are not saved.
- **`ParticleEmitter`** (component) and **`ParticleEmitterSystem(world, particles)`** (`UPDATE`): a steady source on
  an entity.
  - `effect` (a defined name), `rate` (particles per second, 10), `active` (true), `offsetX`, `offsetY`, `offsetZ`
    (world-space offset from the entity's position, metres), `directionX`, `directionY`, `directionZ` (world space;
    0, 1, 0).
  - The system emits `rate × delta` particles a frame (the fraction carried over) at the entity's world position plus
    the offset. An unknown effect name is logged once per name.
- **Drawing** (`render.internal`): any billboard source (decals' sibling interface) is updated and written each
  frame; every live particle is a quad facing the camera (rotated about the view direction, or stretched along its
  motion), written into one dynamic mesh and drawn with `ember.unlit` (texture × vertex colour, fog), depth test on
  and depth write off, no shadow, no outline, after the other transparent materials (material queue 1000), in one
  draw call per (texture, blend) group. Particles are not sorted by depth.
- **`kit.combat`**: `Weapon.muzzleEffect` and `Weapon.impactEffect` (effect names, null for none);
  `ProjectileSystem.particles(Particles)` gives it the pool. A shot bursts the muzzle effect at the muzzle along the
  shot; an impact bursts the impact effect at the hit point along the surface normal (a wall) or back along the flight
  (a target).

## Non-goals
- libGDX's 3D particle system and its `.pfx` editor format (see question 1).
- Particles that collide, sub-emitters, ribbons and trails as continuous strips, soft particles (depth fade), lit or
  shadowed particles, GPU simulation, sorting by depth.
- A particle editor or a JSON asset type for effects: effects are made in code or set on prefab components by name;
  a dev-tools panel can come with the Phase 2 guide if wanted.
- Local-space emitters (particles that move with their entity).

## User-facing behaviour
A bolt hits a wall: a spray of bright stretched sparks flies off the wall and a small dark puff hangs a moment; an
enemy dies in a burst of smoke and debris; a barrel with an emitter smokes steadily. Pausing the game freezes them;
switching scenes removes them.

## API sketch
```java
package dev.ember3d.particles;

@PublicApi public final class ParticleEffect {
    public String texture;                         // null: the built-in soft dot
    public boolean additive = true;
    public int count = 12;
    public float minLifetime = 0.4f, maxLifetime = 0.7f, minSpeed = 2f, maxSpeed = 5f;
    public float spread = 180f, gravity, drag;
    public float startSize = 0.25f, endSize;
    public final Color startColor = new Color(Color.WHITE), endColor = new Color(1f, 1f, 1f, 0f);
    public boolean randomRotation = true;
    public float minSpin, maxSpin, stretch;
    public ParticleEffect();
    public ParticleEffect(String texture);
    public ParticleEffect setColors(Color start, Color end);   // returns this, like the other setters
    public ParticleEffect setSizes(float start, float end);
    public ParticleEffect setLifetime(float min, float max);
    public ParticleEffect setSpeed(float min, float max);
}

@PublicApi public interface Particles {
    void define(String name, ParticleEffect effect);
    ParticleEffect effect(String name);            // null when not defined
    int burst(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ);
    int burst(String name, float x, float y, float z, float dirX, float dirY, float dirZ);
    int emit(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ, int count);
    int emit(String name, float x, float y, float z, float dirX, float dirY, float dirZ, int count);
    void clear();
    int count();
    int capacity();
    void setCapacity(int capacity);                // keeps as many live particles as fit
    long dropped();
    void setSeed(long seed);
}

@PublicApi public final class ParticleEmitter {
    public String effect;
    public float rate = 10f;
    public boolean active = true;
    public float offsetX, offsetY, offsetZ, directionX, directionY = 1f, directionZ;
}

@PublicApi public final class ParticleEmitterSystem extends EntitySystem {   // UPDATE
    public ParticleEmitterSystem(World world, Particles particles);
}

// ember.app
public final class EngineContext { ... public Particles particles(); }

// kit.combat
public final class Weapon { ... public String muzzleEffect, impactEffect; }
public final class ProjectileSystem { ... public ProjectileSystem particles(Particles particles); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** define an effect once at load (`particles.define("sparks", new ParticleEffect()...)`), then one
  `burst` per event; a prefab gets a steady source from `"ParticleEmitter": {"effect": "smoke"}`; a weapon gets its
  flashes from two strings.
- **Names:** effect, burst, emit, emitter (the usual particle words); `define` as a name registry; nothing from the
  genre list in `ember-core`.
- **Units and conventions:** metres, seconds, degrees, colours as libGDX `Color`; Y up; directions need not be unit
  length.
- **Per-frame calls:** `burst` and `emit` allocate nothing (primitive arguments, pooled slots, name lookup in a map);
  updating and writing vertices use reused arrays.
- **Cost:** emitting is constant time per particle; updating and writing are linear in live particles (2 048 by
  default); one mesh upload and one draw per (texture, blend) group.
- **Internal state:** effect values are copied into each particle when it is emitted; the pool's random numbers are
  its own (`setSeed`).
- **Misuse:** a null effect, `count` < 0, sizes < 0, lifetimes ≤ 0 or `min` > `max` throw
  `IllegalArgumentException` naming the value when emitted (`define` checks too); an unknown name is logged once per
  name and emits nothing (returns 0); capacity outside 1-16 384 throws; an unknown texture fails in dev runs at the
  first draw naming the texture, release builds log once and skip that group (as decals).

## Data model
- `ParticleEmitter` is registered with the engine components, so prefabs use it:
  `"ParticleEmitter": {"effect": "smoke", "rate": 6, "offsetY": 1.2}`.
- `Weapon` prefabs: `"muzzleEffect": "flash", "impactEffect": "sparks"`.
- Effects themselves are defined in code (`ParticleEffect`'s public fields).

## Dependencies
- `ember.particles` uses `ember.core`, `ember.ecs`, `ember.render` (its internal billboard drawing) and libGDX
  maths and `Color` (ARCHITECTURE.md rule 3 allows `ember.particles` → `ember.render`). `ember.render` does not know
  `ember.particles`: it draws any billboard source handed to it. `ember.app` creates the pool and hands it to the
  renderer.
- `kit.combat` uses `ember.particles` (an engine package; kits depend on `ember-core`).
- No new libraries.

## Lifecycle/resource ownership
- The pool (`ParticlePool`) belongs to the engine context, created at boot; it holds no GL objects.
- The particle mesh, the built-in dot texture (made from a pixmap, managed, so it comes back after a context loss)
  and the group materials belong to the world pass and are disposed with it, like the decals'.
- Particles are cleared when the world drawn changes (scene switch, restart).

## Error handling
See "Misuse". A failure to make the built-in dot texture is a GL error and propagates.

## Performance considerations
- 2 048 particles: about 20 floats of state each (≈ 160 KB), 4 vertices × 9 floats written each frame (≈ 74 000
  floats, one upload).
- `ParticlesBenchmarkTest`: updating and writing 2 048 live particles (half of them stretched) under 0.5 ms per frame
  on desktop, best of five batches.
- `ParticlesAllocationTest`: bursts, emitters, updating and writing for 1 000 frames allocate nothing.
- Budget on screen (`demo-shaders`): about 800 particles from the bolts' impacts plus a smoking emitter cost at most
  1 ms more on the phone than the same scene without them (key 9 hides both).

## Worked example
```java
// at load
Particles particles = context().particles();
particles.define("sparks", new ParticleEffect().setColors(new Color(1f, 0.8f, 0.3f, 1f), new Color(1f, 0.2f, 0f, 0f))
        .setSizes(0.12f, 0.02f).setSpeed(4f, 9f).setLifetime(0.2f, 0.45f));
particles.effect("sparks").spread = 60f;
particles.effect("sparks").gravity = 9f;
particles.effect("sparks").stretch = 0.03f;
ParticleEffect smoke = new ParticleEffect().setColors(new Color(0.3f, 0.3f, 0.3f, 0.7f), new Color(0.2f, 0.2f, 0.2f, 0f))
        .setSizes(0.4f, 1.4f).setSpeed(0.3f, 1f).setLifetime(1f, 1.8f);
smoke.additive = false;
smoke.count = 4;
particles.define("smoke", smoke);

// a weapon's flashes, a death puff, a burning barrel
weapon.impactEffect = "sparks";
projectiles.particles(particles);
events.on(Died.class, d -> { world().transforms().getWorldPosition(d.entity(), p); particles.burst("smoke", p.x, 1f, p.z, 0f, 1f, 0f); });
world().add(barrel, new ParticleEmitter()).effect = "smoke";
world().addSystem(new ParticleEmitterSystem(world(), particles));
```

## Acceptance criteria
1. A burst emits `count` particles at the point, in the cone of `spread` degrees around the direction, at speeds and
   lifetimes within their ranges; they fall by `gravity`, slow by `drag`, spin, change size and colour over their
   life and are removed at its end.
2. The pool: `emit` counts, a full pool drops new particles and counts them, `setCapacity` keeps as many as fit,
   `clear`, the same seed gives the same particles, and misuse fails as stated.
3. Vertices: each particle is a quad facing the camera, rotated by its angle, or stretched along its motion; written
   grouped by (texture, blend); faded colours as interpolated.
4. Emitters emit `rate` per second at their entity plus offset, carry fractions over, stop when inactive, and log an
   unknown effect once.
5. Weapons burst their muzzle effect when firing and their impact effect at impacts (normal or back along the flight).
6. No allocation per frame; 2 048 particles update and write under 0.5 ms on desktop.
7. Drawn on screen with `ember.unlit`, in one draw call per (texture, blend) group, over the opaque models, additive
   and alpha blending both right, freezing while paused; desktop and the phone run `demo-shaders` with the impacts'
   sparks and smoke within the budget; screenshots recorded.
8. Prefabs create `ParticleEmitter`; the architecture rules pass.

## Tests
- `ParticlePoolTest` (headless): criteria 1-2 (emission maths, motion, colour and size over life, removal, full
  pool, capacity, seed, misuse).
- `ParticleVerticesTest` (headless, a camera made in the test): criterion 3.
- `ParticleEmitterSystemTest`: criterion 4. `ProjectileSystemTest` gains the effects: criterion 5.
- `ParticlesAllocationTest`, `ParticlesBenchmarkTest`: criterion 6.
- The component schema test and `ArchitectureTest`: criterion 8.
- Run check: criterion 7 in `demo-shaders` on desktop and the phone.

## Risks/open questions
1. Proposed: Ember3D's own CPU billboards drawn through the decals' machinery, not libGDX's 3D particle system
   (`com.badlogic.gdx.graphics.g3d.particles`): libGDX's system has its own shaders, batches and editor format, which
   bypass `ember.unlit`, fog, the material queues, the context-loss handling and the allocation rules, and GD3-001
   needs only bursts and simple emitters. ARCHITECTURE.md's `ember.particles` row is updated. Taken as proposed.
2. Proposed: particles move with the scaled frame delta while the world is drawn (as decals age), so a game without a
   renderer (headless tests) has no moving particles; the pool can be stepped by hand in tests. Taken as proposed.
3. Proposed: a full pool drops new particles rather than replacing old ones (cheaper; 2 048 is far above GD3-001's
   needs). Taken as proposed.
4. Risk: unsorted alpha-blended particles can overlap in the wrong order; smoke is soft enough that this rarely shows.
   Additive particles are order-independent.
5. Risk: fog over additive particles brightens them towards the fog colour in the distance; GD3-001's arenas are
   small.

## Implementation notes (2026-12-06, I3-370)
- **Code:**
  - `ember.particles`: `ParticleEffect`, `Particles`, `ParticleEmitter`, `ParticleEmitterSystem`;
    `ember.particles.internal.ParticlePool` (state in packed arrays; a dead particle is replaced by the last).
  - `ember.render.internal`: `BillboardSource` (the interface the pool implements) and `BillboardDraw` (one dynamic
    mesh, one renderable per group, the built-in dot made from a managed pixmap texture); `WorldPass` and
    `GdxRenderer` take billboard sources with `addBillboards`, clear them when the world changes and dispose their GL
    objects with the pass.
  - `ember.app`: `EngineContext.particles()`; `EmberGame` hands the pool to the renderer at boot.
    `ember.data`: `ParticleEmitter` among the engine components.
  - `kit.combat`: `Weapon.muzzleEffect`, `Weapon.impactEffect`, `ProjectileSystem.particles(Particles)`.
  - `demo-shaders`: every landing bolt throws stretched sparks, one in three a puff of smoke, and a smouldering crater
    smokes through a `ParticleEmitter`; key 9 hides them with the bolts.
- **Tests (headless):**
  - `ember-core`: `ParticlePoolTest` (7), `ParticleVerticesTest` (4), `ParticleEmitterSystemTest` (2),
    `ParticlesAllocationTest` (1: 0 bytes over 1 000 frames after a warmed measuring pass),
    `ParticlesBenchmarkTest` (1: **0.031 ms per frame** to update and write 2 048 particles, best of five batches,
    against the 0.5 ms limit); the component listings (`EngineContextTest`, `PrefabLibraryTest`,
    `ComponentSchemaTest`) now include `ParticleEmitter`.
  - `kit-gameplay`: `ProjectileSystemTest.particleEffectsBurstAtTheMuzzleAndWhereProjectilesHit` (1).
- **On screen (2026-12-06):**
  - Desktop (RTX 4070, 1280 × 720, preset 3 without post effects): sparks streak away from the landings and smoke
    puffs drift, drawn over the decals and hidden behind rocks by the depth test (`F3-031-desktop.png`); 181-182 fps
    (the frame cap) with and without them; render calls 127 with them and 124 with the bolts and particles hidden by
    key 9 (`F3-031-desktop-hidden.png`): the bolts' instanced draw and one draw per particle group.
  - Phone (RMX3461, 2412 × 1080): 60 fps (16.68 ms) on preset 5 with the particles (`F3-031-phone.png`) and 60 fps
    (16.64 ms) with them hidden on preset 3; vsync caps both, so they fit in the frame. F3-018 measured preset 5 at
    50 fps with the bolts on the same scene; this run's 60 fps suggests the phone was in a faster state, so no cost
    in milliseconds could be read off.
  - Pausing was not tried on screen: the demo has no pause key. `ParticlePool.update` ignores a zero delta, which
    is what a paused game passes.
- **Deviations:**
  - `setCapacity` keeps as many live particles as fit (the pool does not keep them in age order).
  - `ParticleEmitterSystem` leaves the unknown-name warning to the pool (logged once per name, as specified).
- **Risks:** as in "Risks/open questions"; also, the phone capture's preset differs from the hidden run's, and
  the emulator was not run this time.
