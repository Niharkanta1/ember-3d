# F3-025 — Grid navigation: walk grids, A* paths and flow fields

- Status: Implemented (I3-310, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`, `dev.ember3d.navgrid` (new)
- Depends on: ADR3-008 (grid navigation first), F3-023 (planar collision); spike S3-07 (the prototype `ArenaGrid` and
  its numbers)
- Tasks: I3-310

## Goal
Path finding for games on flat floors: a grid of walkable cells built from the planar colliders, A\* paths for single
agents, and flow fields for swarms. A flow field is one direction map towards a goal, shared by every agent that
follows it. Pure Java, deterministic, nothing allocated per query or rebuild. The first game's chasers and shooters
(F3-030) use the flow field towards the player; scripted agents (an escort, a boss walking to a point) use paths.

## Scope
- **`NavGrid`**: a `width x depth` grid of square cells of `cellSize` metres on XZ, its corner at (`originX`,
  `originZ`).
  - Each cell is walkable or blocked and has a cost (1-255, default 1; a higher cost is a cell to avoid, for example
    a puddle of acid).
  - It converts world positions to cells (`cellX`, `cellZ`) and cells to their centres (`centerX`, `centerZ`).
  - Every change bumps a `version`, so fields know when to rebuild.
- **`NavGridBuilder`** marks cells from `ember.collision`. A cell is blocked when an agent circle of `agentRadius` at
  the cell's centre, at height `height`, overlaps a non-trigger collider whose layer is in `mask` and that is not a
  `Mover`. That is the grid grown by the agent's radius, as in S3-07.
  - It can rebuild the whole grid or a region (a door that opened, a crate that broke).
  - The collision grid must be up to date, so build after a `Collision.step()`.
- **`PathFinder`**: A\* on a `NavGrid`.
  - Eight neighbours. A diagonal step costs 1.4 times a straight one, and neither side cell may be blocked, so paths
    never cut corners.
  - Step costs are multiplied by the cell's cost. The heuristic is the octile distance.
  - `find(fromX, fromZ, toX, toZ, path)` fills a `NavPath` with world points from the start to the goal.
    - The goal point itself ends the path.
    - The path is smoothed by default: a point is dropped when the grid line from the previous kept point to the next
      one crosses only walkable cells with cost 1.
    - It returns false, with an empty path, when there is no way.
  - A start in a blocked cell (an agent pushed into a wall) searches from that cell anyway. A blocked goal cell has no
    path.
  - `setMaxNodes` limits the search (default: the whole grid).
- **`NavPath`**: the points (x, z pairs) of a path, reusable, with the number of points and a point at an index.
- **`FlowField`**: the distance from every cell to a goal cell and the direction to take.
  - `setGoal(x, z)` picks the goal cell. `update()` rebuilds when the goal cell or the grid's version changed and
    returns whether it rebuilt, so callers can move the goal every frame cheaply.
  - The field is Dijkstra over eight neighbours with the same costs as `PathFinder`.
    - S3-07 used breadth-first search with four neighbours. Weighted diagonals give straighter swarms, the option S3-07
      recorded.
  - `direction(x, z, out)` writes the unit direction (x, z) towards the neighbour with the lowest distance, with the
    same corner rule. At the goal cell it is (0, 0); a blocked or unreachable cell gives (0, 0) and returns false.
  - `distance(x, z)` gives the path length in metres, or `Float.POSITIVE_INFINITY`.
  - One field per goal is shared by every agent that follows it.
- **Determinism:** ties go to the first neighbour in a fixed order. The same grid and goal always give the same field
  and path.

## Non-goals
- Navmeshes and multi-level paths (`ember-nav`, recast4j, Phase 6).
- Steering, separation and avoidance between agents (`kit.ai`, F3-030).
- Several goals in one field (fleeing, nearest of several players). That is a later option on `FlowField`.
- Debug drawing of the grid and fields in the dev tools: added with `demo-arena` (I3-390), where there is a grid to
  show. `NavGrid` exposes what it needs.
- Hierarchical paths and paths across sectors (Phase 3, with procedural generation).

## User-facing behaviour
None by itself; agents move along paths and fields.

## API sketch
```java
package dev.ember3d.navgrid;

@PublicApi public final class NavGrid {
    public NavGrid(int width, int depth, float cellSize, float originX, float originZ);
    public int width(); public int depth(); public float cellSize(); public float originX(); public float originZ();
    public int cellX(float x); public int cellZ(float z);          // may be outside the grid
    public float centerX(int cellX); public float centerZ(int cellZ);
    public boolean inside(int cellX, int cellZ);
    public boolean isWalkable(int cellX, int cellZ);               // false outside
    public void setWalkable(int cellX, int cellZ, boolean walkable);
    public int cost(int cellX, int cellZ);                         // 1-255
    public void setCost(int cellX, int cellZ, int cost);
    public void fill(boolean walkable);                            // every cell, cost 1
    public int version();
}

@PublicApi public final class NavGridBuilder {
    public NavGridBuilder(Collision collision, World world);
    public NavGridBuilder agentRadius(float metres);   // default 0.4
    public NavGridBuilder height(float y);            // default 0.5
    public NavGridBuilder mask(int layers);           // default all
    public void build(NavGrid grid);                  // every cell
    public void build(NavGrid grid, float minX, float minZ, float maxX, float maxZ);   // cells whose centre is inside
}

@PublicApi public final class NavPath {
    public int size(); public float x(int i); public float z(int i); public void clear();
}

@PublicApi public final class PathFinder {
    public PathFinder(NavGrid grid);
    public void setSmoothing(boolean smooth);   // default true
    public void setMaxNodes(int nodes);         // default width * depth
    public boolean find(float fromX, float fromZ, float toX, float toZ, NavPath out);
}

@PublicApi public final class FlowField {
    public FlowField(NavGrid grid);
    public void setGoal(float x, float z);
    public boolean update();                                   // rebuilds if the goal cell or the grid changed
    public boolean direction(float x, float z, Vector2 out);   // unit (x, z) in out.x, out.y
    public float distance(float x, float z);                   // metres, or +infinity
    public boolean reachable(float x, float z);
}
```

A swarm follows a field:

```java
FlowField toPlayer = new FlowField(grid);
// each fixed step:
toPlayer.setGoal(playerX, playerZ);
toPlayer.update();                              // only rebuilds when the player changed cell
toPlayer.direction(enemyX, enemyZ, dir);
collision.move(enemy, dir.x * speed * dt, dir.y * speed * dt);
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** build a grid once per room, one field per goal, `update` and `direction` each step.
- **Names:** grid, cell, walkable, cost, path, flow field: the usual words. Cells are `cellX` and `cellZ`, as the
  plane is XZ.
- **Units and conventions:** metres; cells are indices; directions are on XZ, with `Vector2.y` holding z (said in the
  Javadoc).
- **Per-frame calls:** `direction`, `distance`, `update` without change: O(1), no allocation. A rebuild or a path
  search allocates nothing (arrays sized to the grid at construction).
- **Cost:** a field rebuild is O(cells log cells); a 64 x 64 grid well under 1 ms on desktop. A path is bounded by
  `maxNodes`.
- **Internal state:** the grid's arrays are private; everything goes through cell coordinates.
- **Misuse:**
  - bad grid sizes and costs throw `IllegalArgumentException`;
  - cells outside the grid read as blocked, and setting them throws `IndexOutOfBoundsException`;
  - a goal outside the grid makes every cell unreachable.

## Data model
No components: a grid belongs to a room or a scene and is built in code. Data-driven grids come with procedural rooms
(Phase 3).

## Dependencies
- `ember.core` (`PublicApi`), `ember.ecs` (`World`, to skip movers), `ember.collision` (building), libGDX math
  (`Vector2`). `ARCHITECTURE.md` rule 3 allows `ember.navgrid` to use `ember.collision`. No new libraries.

## Lifecycle/resource ownership
Plain Java objects owned by the game; nothing to dispose. A `PathFinder` and a `FlowField` keep a reference to their
grid and size their arrays from it. A grid never changes size.

## Error handling
See "Misuse". Nothing logs; queries return false or infinity.

## Performance considerations
- Fields are rebuilt only when their goal cell or the grid changes (S3-07: a player crossing cells rebuilt about 10
  times a second at 6 m/s on 0.5 m cells).
- The binary heap and the visited stamps are `int` arrays: no boxing, no clearing per search.
- Benchmark tests:
  - a 64 x 64 field rebuild with obstacles, best of five batches, under 1 ms on desktop;
  - an A\* path across the same grid under 0.5 ms.

## Worked example
A 32 x 32 m arena on a grid of 0.5 m cells (64 x 64). It has blocks of 2 x 2 m, and enemies of radius 0.4 m.
- `new NavGridBuilder(collision, world).agentRadius(0.4f).build(grid)` blocks the cells within 0.4 m of a block.
- `field.setGoal(player)`; `field.update()` whenever the player moves; 60 enemies call `direction` each step.
- A crate breaks: `builder.build(grid, crateMinX, crateMinZ, crateMaxX, crateMaxZ)` updates those cells. The version
  changes and the field rebuilds at its next `update`.

## Acceptance criteria
1. World-to-cell and cell-to-centre conversions round-trip; cells outside read as blocked.
2. The builder blocks exactly the cells whose centre circle overlaps a blocking collider (box, circle, polygon). It
   ignores triggers, movers, other layers and colliders outside the height. A region build changes only its cells.
3. A\* finds the shortest path (octile, with costs) around walls, never cuts a corner, returns false with no way, and
   ends at the goal point.
4. Smoothing removes points on open ground but keeps the path walkable; turned off, the path has one point per cell.
5. Costs make paths and fields go around expensive cells when a detour is cheaper.
6. The flow field gives distances equal to A\*'s path lengths (unsmoothed); directions lead to the goal from every
   reachable cell; unreachable cells give false.
7. `update()` rebuilds only when the goal cell or the grid version changed.
8. Queries and rebuilds allocate nothing after construction.
9. The benchmarks above hold.

## Tests
- `NavGridTest`: criterion 1 and costs.
- `NavGridBuilderTest`: criterion 2 (with `ember.collision`).
- `PathFinderTest`: criteria 3-5.
- `FlowFieldTest`: criteria 5-7, and following the field from cells reaches the goal.
- `NavBenchmarkTest`: criterion 9 (best of five batches) and an allocation check (criterion 8) through the thread's
  allocated bytes, as in `CollisionBenchmarkTest`.
- `EmberArchitectureRulesTest`: `navgrid` in tier 3, allowed to use `collision`.

## Risks/open questions
1. Proposed: weighted (Dijkstra) fields by default rather than S3-07's breadth-first fields. They cost more per rebuild
   (a heap), but S3-07's rebuild was 0.15-0.38 ms on the emulator, inside the budget even if doubled. Taken as
   proposed; the benchmark records the number.
2. Proposed: no navigation components or system yet; `kit.ai` (F3-030) decides how agents hold their fields. Taken as
   proposed.
3. Risk: cells are tested only at their centre. A collider thinner than a cell, between two centres, may not block.
   The builder documents that `agentRadius` should be at least half the thinnest wall. A cell's size should be at most
   the agent's diameter.

## Implementation notes (2026-12-06, I3-310)
- **Code:** `ember.navgrid`: `NavGrid`, `NavGridBuilder`, `PathFinder`, `NavPath`, `FlowField`, and the
  package-private `Neighbours` (order, step costs, corner rule), `IntHeap` (a binary heap with lazy deletion) and
  `GridLine` (the cell walk for smoothing).
  - The heaps hold up to eight entries per cell, so a 64 x 64 grid uses about 260 KB per finder or field.
  - `NavPath.length()` was added for agents that check how far they have to go.
  - `EmberArchitectureRules` puts `navgrid` in tier 3, allowed to use `collision`.
- **Tests:** +23 (`NavGridTest` 4, `NavGridBuilderTest` 4, `PathFinderTest` 7, `FlowFieldTest` 5,
  `NavBenchmarkTest` 3).
- **Benchmarks** (desktop, best of five batches, alone):
  - a 64 x 64 field rebuild with 60 direction reads takes 0.12 ms (limit 1 ms);
  - an A\* path across the grid takes 0.029 ms (limit 0.5 ms).
  - S3-07's breadth-first rebuild was 0.025-0.2 ms on desktop. The emulator is not measured until `demo-arena`
    uses the field.
- **Deviations:** none beyond `NavPath.length()`.

## Changed by F3-033 (2026-12-06, I3-390)
- `FlowField`: a blocked goal cell no longer makes every cell unreachable. The nearest open cells within four cells of
  it stand in for it (distance 0); a goal farther from open ground still reaches nothing. `demo-arena` found it: a
  target pressed against cover stands inside the agents' clearance, and every swarming enemy stopped. Tests:
  `FlowFieldTest.aBlockedGoalCellIsReplacedByTheNearestOpenCells`, `aGoalDeepInsideABlockReachesNothing`.
