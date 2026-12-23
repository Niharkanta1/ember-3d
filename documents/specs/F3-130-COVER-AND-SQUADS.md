# F3-130 — Cover and squads

- Status: Implemented 2026-12-23. Written for Phase 7b under the developer's standing approval ("proceed with
  implementation dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
- Phase: 7b
- Module / package: `kit.ai`
- Depends on: F3-030 (brains, senses), F3-085 (noise), F3-096 (raycasts, random points), F3-100 (walkers)
- Tasks: I3-1330

## Goal
Enemies that use the level: go behind something that hides them from the player, come out to shoot, change place when
they are flanked, and work together so that not all of them shoot or run at once.

## Scope
- **`CoverPoints`:** places with a direction and a height (`LOW`: shoot over; `HIGH`: shoot round the side). They
  come from map objects with the property `cover`, or from `CoverFinder`, which walks the navigation's edge near walls,
  casts against the level and keeps places at least 1 m apart; spread over frames, and asked again when
  `NavBackend.version()` changes near them.
- **Choosing:** `find(entity, threat, wish, out)`: hidden from the threat now (a cast), reachable, not taken, scored by
  way, distance to the threat and whether the way there is seen. A point is reserved until it is left or its user dies.
- **`CoverUser`** (component): the point, whether it peeks or hides, and the side.
- **`Squad`:** members, the shared last known place of the target, and **permits**: at most `shooters` fire and `movers`
  change place at once. Roles `HOLD`, `SUPPRESS`, `FLANK`; the flanker's way avoids what the target sees, by the
  cover it chooses. One member's sight is told to all after `tellSeconds`.
- **Brain states:** `Brains.takeCover`, `peekAndShoot`, `flank`, `search`, beside those there are.

## Non-goals
Behaviour trees, utility AI in general, throwing grenades, vehicles, speech (events are there for it).

## API sketch
```java
@PublicApi public final class CoverPoints {
    public CoverPoints(World world, SenseQueries sight, NavBackend nav);
    public int add(Vector3 place, float yaw, CoverKind kind);
    public boolean find(int entity, Vector3 threat, CoverWish wish, CoverSpot out);   // casts: not constant time
    public void leave(int entity);
}
@PublicApi public final class CoverFinder {
    public void scan(Vector3 around, float radius);
    public boolean update(int casts);
}
@PublicApi public final class Squad { public int shooters = 2, movers = 1; public boolean mayShoot(int member); ... }
@PublicApi public final class SquadSystem extends EntitySystem { }
```

## Performance
Eight enemies in two squads: 0.5 ms a step on the phone, at most 12 casts a step (a budget spread over them).

## Acceptance criteria
1. In a room with four crates, an enemy under fire is hidden from the player within 4 s in 20 random starts of 20.
2. Two never stand at one point; a dead one's point is free in the next step.
3. With `shooters` 2, no step has three firing in a run of two minutes with six enemies.
4. When the player goes round the crate, the enemy behind it changes place or shoots within 2 s.
5. The finder finds the four sides of each crate, and no point where a wall hides nothing.
6. No garbage per step beyond the searches on a navmesh (F3-096).

## Tests
`CoverFinderTest` (5), `CoverPointsTest` (1, 2), `SquadTest` (3), `SquadFightTest` (4) on a navmesh with physics.

## Risks
What looks clever is judged by playing. The debug drawing (points, who has them, roles) is part of the task for that.

## Implementation notes (I3-1330, 2026-12-23)
- `CoverPoints`, `CoverFinder`, `CoverWish`, `CoverSpot`, `CoverUser`, `Squad`, `SquadSystem`, `SquadMember`,
  `SquadRole` and `CoverDebugView` in `kit.ai`; the states `Brains.takeCover`, `flank`, `peekAndShoot`, `search`.
- `SenseQueries.clear(from, to, mask)`: a line that only the level blocks; for the plane and for physics.
- `Intent.aimY` and `Weapon.aimY`: enemies aim up and down; 0 shoots level as before.
- **Hidden** means legs and both shoulders. Who hides may stand up to 0.4 m along its cover from the place found: a
  place in the middle of a crate's side alone did not hide both shoulders from someone at an angle.
- A search looks closely at the four best places (`CoverWish.looks`); a search that failed goes on with the next four.
- The rays: 24 a step (`CoverPoints.raysPerStep`), not 12. One search may pass the limit; the next then waits a step.
- One seen for longer than 2 s changes its place without the squad's permit. Who has no cover fights in the open and
  looks again.
- The tests are in one class, `CoverTest` of `demos/demo-fps`: they need `kit-nav` and `kit-physics` at once, and the
  module rules let neither depend on the other.

**Measured** (desktop, tests): hidden within 4 s in 20 of 20 starts; never more than two of six shooting in two
minutes, and each had its turn; a step of eight in cover with physics: median 0.03 ms, no garbage. Not measured on the
phone yet: that comes with `demo-fps`.

**Deviation:** places from map objects with the property `cover` are read by the game, which calls `CoverPoints.add`;
the kit does not know maps.
