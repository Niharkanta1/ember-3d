# F3-096 — Path queries on navmeshes

- Status: Implemented 2026-12-21 (I3-1010), measured on desktop only; approved by the developer 2026-12-21 with the
  rest of Phase 6's specs (F3-095 to F3-101), every proposal as written (the nav worker thread included)
- Phase: 6
- Module / package: `ember-nav` (`ember.nav`)
- Depends on: F3-095 (the mesh, areas, links), S3-04 (costs and garbage)
- Tasks: I3-1010

## Goal
Answer the questions an AI asks a navmesh, without allocation in a frame: **a path from here to there** as corner
points with the off-mesh links on it, **the nearest point on the mesh**, **can I walk straight there** (a ray along
the mesh), **a random point** to wander to, and **moving along the surface** for characters steered by the mesh.
Long searches are **sliced** over frames through a request queue with a budget.

## Scope
- **Filters** (`NavFilter`): which areas are allowed (a bit mask) and a cost multiplier per area (water 3, grass 1.2,
  doors 1 by default). A filter per kind of agent; changed at any time.
- **Points on the mesh** (`NavPoint`): a position plus the polygon it lies on (an opaque `long`); found with
  `nearest(position, searchExtents, filter, out)`.
- **Paths** (`NavMeshPath`): `findPath(from, to, filter, out)` finds the corridor of polygons (A* over the mesh) and
  pulls the string into corners. Each corner carries a **kind**: `WALK`, or the off-mesh link's kind and user number at
  the link's start and end (`JUMP`, `DROP`, `LADDER`, `DOOR`, `CUSTOM`). A path whose goal cannot be reached ends at
  the closest reachable point and says so (`partial()`). At most `maxCorners` (default 64) corners.
- **Straight walks:** `raycast(from, to, filter, out)` says whether the way along the mesh is free and, if not, where
  it is stopped and the wall's normal (for sight along the floor, "can I charge straight at the player").
- **Random points:** `randomPoint(filter, random, out)` and `randomPointAround(centre, radius, filter, random, out)`,
  with the caller's seeded random (deterministic for tests).
- **Moving along the surface:** `moveAlongSurface(start, target, filter, out)` gives where a character ends when it
  tries to move from a point on the mesh towards a target, sliding along walls; the player in a game without physics
  is moved with it (F3-101), and `heightAt(point, out)` gives the mesh's detail height under a point.
- **Requests over frames** (`NavPathRequests`): `request(from, to, filter, requester)` queues a search; `update(budget
  in iterations)` advances the queued searches with Detour's sliced search and finishes them into the requesters'
  paths; at most a set number of searches finish in a frame. For games with many agents choosing new goals at once.
- **Queries are per thread:** a `NavQuery` belongs to one thread; the main thread has one per mesh.

## Non-goals
- Crowds and local avoidance (F3-097); path following for characters (F3-100, `kit-nav`).
- Flow fields on navmeshes (the grid has them; swarms keep the grid if a game wants flow fields).
- Hierarchical path finding across very large worlds (Phase 9 if strategy needs it).

## User-facing behaviour
An agent asked to go across a level finds the shortest way allowed by its filter, takes the ramp rather than wading
through water when water costs more, jumps down a ledge through a link, and stops at the nearest reachable point when
the goal is on an island.

## API sketch
```java
// dev.ember3d.nav
@PublicApi public final class NavFilter {
    public int includeAreas = ~0, excludeAreas = 0;     // bit per area number (NavAreas)
    public void setCost(int area, float multiplier);    // default 1; WATER 3
    public float cost(int area);
    public int includeLinks = ~0;                       // bit per NavLinkKind ordinal
}

@PublicApi public final class NavPoint { public final Vector3 position = new Vector3(); public long polygon; public boolean valid(); }

@PublicApi public enum NavCornerKind { WALK, JUMP, DROP, LADDER, DOOR, CUSTOM }

@PublicApi public final class NavMeshPath {
    public NavMeshPath(int maxCorners);                 // default 64
    public int size();
    public Vector3 corner(int index, Vector3 out);
    public NavCornerKind kind(int index);
    public int linkUserId(int index);                   // -1 for WALK corners
    public boolean partial();                           // the goal was not reachable; ends nearest to it
    public float length();
    public void clear();
}

@PublicApi public final class NavRayHit { public boolean blocked; public final Vector3 point = new Vector3(), normal = new Vector3(); public float fraction; }

@PublicApi public final class NavQuery {
    public NavQuery(NavMesh mesh, int maxNodes);        // maxNodes bounds a search (default 2048)
    public boolean nearest(Vector3 position, Vector3 searchExtents, NavFilter filter, NavPoint out);
    /** A* over the mesh, then corners. Not constant time: bounded by maxNodes. */
    public boolean findPath(Vector3 from, Vector3 to, NavFilter filter, NavMeshPath out);
    public boolean raycast(NavPoint from, Vector3 to, NavFilter filter, NavRayHit out);
    public boolean randomPoint(NavFilter filter, RandomXS128 random, NavPoint out);
    public boolean randomPointAround(NavPoint centre, float radius, NavFilter filter, RandomXS128 random, NavPoint out);
    public boolean moveAlongSurface(NavPoint start, Vector3 target, NavFilter filter, NavPoint out);
    public boolean heightAt(NavPoint point, Vector3 out);
}

@PublicApi public interface NavPathRequester { void pathFound(int requestId, NavMeshPath path, boolean found); }

@PublicApi public final class NavPathRequests {
    public NavPathRequests(NavQuery query, int capacity, int maxCornersEach);
    public int request(Vector3 from, Vector3 to, NavFilter filter, NavPathRequester requester);   // -1 when full
    public void cancel(int requestId);
    /** Advances searches by at most {@code iterations} nodes in all, finishing at most {@code maxFinished}. */
    public void update(int iterations, int maxFinished);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `query.findPath(from, to, filter, path)` then read `path.corner(i, out)`.
- **Names:** Detour's words (corridor, corners, raycast, nearest); `find` for searches as in `ember.navgrid`.
- **Units and conventions:** Y up, metres; `searchExtents` half sizes in metres (default 2, 4, 2).
- **Per-frame calls:** every query and `NavPathRequests.update`. Allocation-free on our side (out parameters, reused
  arrays); recast4j's own allocation is measured in S3-04, and where it allocates per call the internal layer uses
  its lower-level calls or reused result holders. The criterion is the garbage per second in the demo, not zero.
- **Cost:** `findPath` and `raycast` say they are searches bounded by `maxNodes`; `NavPathRequests` exists for budgets.
- **Internal state:** polygons are plain `long`s; nothing of the mesh is handed out.
- **Misuse:** a query used from another thread than its first → `IllegalStateException` (checked in debug builds);
  `findPath` from a point off the mesh → `false` and the log names the point and extents; a path with too few corners
  for the way → `partial()` and a debug warning naming `maxCorners`.

## Data model
`NavFilter`, `NavPoint`, `NavMeshPath` (a float array of corners, a byte array of kinds, an int array of link ids),
`NavRayHit`; the requests' ring of slots. Nothing saved.

## Dependencies
F3-095, libGDX math.

## Lifecycle/resource ownership
A `NavQuery` lives as long as its mesh and is dropped with it. Tiles removed while a path uses them make the path's
later polygons stale: followers re-find (F3-098 raises an event when tiles change).

## Error handling
As in the API review. A request whose tiles disappear before it finishes is finished as not found.

## Performance considerations
On the phone (S3-04 final): `findPath` across 100 m at most 1 ms median, 3 ms worst with `maxNodes` 2048;
`nearest`, `raycast`, `moveAlongSurface` at most 0.05 ms each; `NavPathRequests.update` with 2,000 iterations at most
1 ms. Garbage in the demo's crowd run: no collection longer than 2 ms in 2 minutes. A benchmark test in `ember-nav`
and the demo's meter check them.

## Worked example
```java
NavFilter grunt = new NavFilter(); grunt.setCost(NavAreas.WATER, 3f); grunt.includeLinks &= ~(1 << NavLinkKind.LADDER.ordinal());
if (query.findPath(enemy, player, grunt, path)) {
    for (int i = 0; i < path.size(); i++) { path.corner(i, corner); if (path.kind(i) == NavCornerKind.DROP) { /* play a drop */ } }
}
```

## Acceptance criteria
1. On F3-095's test level, a path from the road to the bridge goes up the ramp, not through the 50 degree slope; with
   water costing 3 it goes round the pool; with water excluded and no way round, the path is partial and ends at the
   shore.
2. A path over a drop link carries a `DROP` corner with the link's user id; a filter without drops goes round.
3. A raycast across an open floor is free; into a wall it is stopped with the wall's normal.
4. The same seed gives the same random points on desktop and in tests.
5. A sliced search over several `update` calls gives the same path as `findPath`.
6. The demo's crowd run meets the garbage criterion (F3-101).

## Tests
`NavQueryPathTest` (1, 2), `NavQueryRaycastTest` (3), `NavQueryRandomTest` (4), `NavPathRequestsTest` (5, cancel,
full queue), `NavQueryAllocationTest` (bytes allocated per call after warming up, recorded).

## Risks/open questions
1. **recast4j's garbage per query** may be more than a frame can hide; then the internal layer wraps Detour's
   lower-level calls or the requests limit how many run a frame.
2. **Partial paths** to unreachable goals can send agents to odd places; followers decide what to do (F3-100).

## Implementation notes (I3-1010, 2026-12-21)
**Built**
- `NavQuery`, `NavFilter`, `NavPoint`, `NavMeshPath`, `NavCornerKind`, `NavRayHit`, `NavPathRequests` and
  `NavPathRequester`; inside, `MeshSearch` on Detour's `NavMeshQuery`, `PolyFilter` and `Corners`.
- **Links:** a link always gives two corners in a row, its start and its end, both with its kind and number; it is
  left out whole when the path has room for only one. The corridor is pulled into corners stretch by stretch between
  links, because Detour drops a link's corner when the path starts right at it.
- **Partial paths** end at the point of the visited ground nearest to the goal. Detour's own choice goes by the middle
  of the edge a polygon was entered through, which is metres off in a large one.
- **`nearest`** keeps only points inside the search box. Detour takes polygons by their bounding boxes, so a ramp would
  be found far above and below its surface.
- **Ends of a path:** a goal on ground the filter forbids is walked up to (partial); one who stands on such ground,
  with none allowed within reach, still gets away from it.

**Good to know**
- `raycast` and `moveAlongSurface` see the mesh from above: under a bridge a "free" ray to a point on it ends on the
  road below. Compare `NavRayHit.point` with the target's height.
- Off-mesh links are allowed by kind only, whatever areas the filter allows, and cost their length.
- `randomPoint` goes through all polygons; while playing `randomPointAround` is the one to use.

**Checked**
- 34 new tests, 72 in `ember-nav`: `NavQueryPathTest` (criteria 1 and 2, solo and tiled; partial, too long, off the
  mesh, misuse), `NavQueryRaycastTest` (3; nearest, sliding, up a ramp, tiles taken away), `NavQueryRandomTest` (4;
  evenly spread, only allowed ground, inside the circle), `NavPathRequestsTest` (5: 60 random paths in slices of 7
  polygons are the same as `findPath`'s; full queue, cancel, asking again, tiles taken away), `NavQueryAllocationTest`.
- Desktop, generated ground of 96 x 96 m with 90 boxes, and the garbage of one call (all of it recast4j's):

| Call | Median | 99 of 100 under | Garbage |
|---|---|---|---|
| `findPath` between random points | 21 us | 41 us | 63 kB |
| `nearest` | 1.1 us | 5.8 us | 5.6 kB |
| `raycast` | 1.0 us | 3.4 us | 2.5 kB |
| `moveAlongSurface`, 7 cm | 0.4 us | 1.3 us | 2.7 kB |
| `randomPointAround`, 10 m | 5.1 us | 16 us | 15 kB |

- Not checked: the phone's times, and criterion 6 (the garbage in the demo's crowd run), which is F3-101's.

**Deviations**
- No check that a query is used from its own thread: the thread rule keeps `Thread` out of all code but the nav
  worker's, and that never sees a query. The Javadoc says it.
- Costs below 1 are allowed; the search's guess is lowered to match, so it stays exact and looks at more polygons.
- `raycast` returns whether the way is free.
- `randomPoint` draws evenly over the whole mesh, not a tile first and then a polygon as Detour does, which fails when
  the tile drawn has no allowed ground.
- A finished request's path is lent for the call only (`NavMeshPath.set` copies it): one path serves the whole queue.
- Added: `nearest` with the default box, constructors with the default sizes, `NavMeshPath.set`, `NavPoint.set`,
  `NavPathRequests.pending`. A path has room for at least 2 corners.
