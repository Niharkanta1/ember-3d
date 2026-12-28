# ADR3-008: Grid navigation and flow fields first; navmeshes through recast4j later

- Status: Accepted (the developer, 2026-11-30; first proposed 2026-11-29)
- Date: 2026-11-30

## Context
AI needs path finding. The first game (ADR3-009) has flat rooms snapped to a grid and swarms of enemies chasing one
player. Later genres (FPS, RPG, strategy on varied terrain) need path finding on 3D geometry and crowds.

## Decision
### Grid navigation in `ember-core` (`ember.navgrid`), Phases 2–4
- **A walkability grid** built from planar colliders (`ember.collision`, ADR3-005) or from room data, rebuilt per room
  or sector when doors open or props are destroyed.
- **A\* paths** for single agents, and **flow fields** (one direction map towards a goal, shared by every agent that
  follows it) for swarms.
- **Pure Java, allocation-free per frame,** deterministic. Written in Ember3D because flow fields are not in gdx-ai;
  gdx-ai's `IndexedAStarPathFinder` is the reference for the A\* part.

### Navmeshes in an optional `ember-nav` module (recast4j), Phase 6
- **recast4j**, a Java port of Recast and Detour: navmesh building from level geometry, path queries, crowd steering.
- **No recast4j types** in its API.
- **The crowd's step is our own since 2026-12-28** (I3-1070, F3-174): a changed version of recast4j's, on its paths and
  walls, so that agents can plan in turns. The files (`StepAgent`, `StepPaths`, `StepGround`, `CrowdStep`, `Avoidance`)
  carry the zlib notice and say that they are changed.

## Alternatives
1. **recast4j from the start:** one system, but navmesh building at run time for every generated sector costs load
   time on phones, and the first game does not need multi-level paths.
2. **gdx-ai's grid A\* only:** no flow fields; swarms of 50+ enemies would each run A\*.
3. **Native Recast via JNI:** faster, but needs native builds per platform.

## Consequences
- **Spike S3-04** (recast4j: licence, Android build, build cost) moves to the start of Phase 6. recast4j is
  published under the zlib licence; to be confirmed there.
- **Flow field costs** for the first game (grid size, agents, rebuild time) are measured in spike S3-07.

## Impacted specifications
The Phase 2 navigation spec, spikes S3-04 and S3-07, `ARCHITECTURE.md`.
