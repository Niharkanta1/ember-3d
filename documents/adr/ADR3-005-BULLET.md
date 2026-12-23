# ADR3-005: Planar collision first; 3D physics in an optional module later

- Status: Accepted (the developer, 2026-11-30; first proposed 2026-11-29). **Amended 2026-12-16** (the developer):
  Jolt through xJolt instead of gdx-bullet, see "Amendment"
- Date: 2026-11-30

## Context
The first game (ADR3-009) is a top-down shooter on flat floors. Its movement, walls, enemies and projectiles are
collisions on the ground plane: circles against boxes and polygons. Later genres (platformers, FPS, racing, physics
props) need real 3D physics. libGDX ships gdx-bullet, a binding of the Bullet physics library, with natives for
desktop and Android.

## Decision
### Planar collision in `ember-core` (`ember.collision`), Phases 2–4
- **Shapes on the XZ plane:** circles, axis-aligned and rotated boxes, convex polygons. Each has a height range, so
  a low wall can block walking but not shots that pass over it.
- **Broad phase:** a uniform spatial grid; layers and masks; triggers.
- **Movement:** kinematic movement with sliding along walls; ray and circle casts on the plane.
- **Projectiles** are moving points or circles checked against the grid, not bodies.
- **Pure Java,** Android-safe, no natives, deterministic at the fixed step. Positions stay `Vector3`; the solver
  works on X and Z.

### gdx-bullet in an optional `ember-bullet` module, from the physics phase (Phase 5)
- **No Bullet types in its public API,** as Ember2D's `ember-box2d` hid Box2D.
- **Bodies and joints** are components, built the same way as Ember2D's.
- **Characters** are kinematic capsules with sweep tests (`kit.character`).
- **Vehicles** use Bullet's raycast vehicle (`kit.vehicle`).
- **Games that use `ember-bullet`** may still use `ember.collision` for cheap planar queries.

## Amendment (the developer, 2026-12-16, after spike S3-02)
Where this record says gdx-bullet or `ember-bullet`, this now holds:
- **Library:** Jolt Physics 5.3 through xJolt 5.3.0.2 (with jParser 1.0.0). gdx-bullet is dropped.
- **Modules:** `ember-physics`, and the bridge `kit-physics`. The names do not say the library, and no xJolt type
  appears in their API, so that jolt-jni can replace xJolt if its upkeep (one developer) ends.
- **Android:** games that use `ember-physics` need minSdk 29 (ADR3-004, amendment). Everything else stays on 23.
- **No worker threads:** contact callbacks crash with them, and on the phone they do not make the step faster.
- **Vehicles** use wheels of our own on rays, not Jolt's vehicle constraint (decided in Phase 8, 2026-12-23, F3-138).

Numbers and traps: `../spikes/S3-02-PHYSICS.md`.

## Alternatives
1. **gdx-bullet from the start:** one physics system for every game, but natives on Android and a 3D solver for what
   is a flat problem; slower to the first game.
2. **Jolt Physics (Java bindings):** modern and fast, but the bindings are young and Android support is uncertain.
   Reconsidered in Phase 5; the hidden API keeps a switch possible.
3. **Ember2D's 2D collision or Box2D on the XZ plane:** close to the decision. Ember2D's collision design is the
   model for `ember.collision`, but its 2D types are not reused, so positions stay 3D.

## Consequences
- **No natives until Phase 5.** Spike S3-02 (gdx-bullet on desktop and the emulator) moves to the start of Phase 5.
- **Two collision systems later,** with documented roles: `ember.collision` for planar games and cheap queries,
  `ember-bullet` for 3D physics.
- **Floors in the first game** are flat per room; height changes between rooms are handled in the game design spec.

## Risks
- **gdx-bullet upkeep:** maintained with libGDX but little developed; Bullet 2.x is stable.
- **Planar limits:** a game with multi-storey walkable spaces needs `ember-bullet`, not `ember.collision`.

## Impacted specifications
The Phase 2 collision spec, spike S3-02, `ARCHITECTURE.md`.
