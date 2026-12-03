# ADR3-005: Planar collision first; physics through gdx-bullet later

- Status: Accepted (the developer, 2026-11-30; first proposed 2026-11-29)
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
