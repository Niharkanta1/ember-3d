# F3-086 — Path finding over heights

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `ember-core` (`ember.navgrid`); `kit-gameplay` (`kit.procgen`, building the grid from ground)
- Depends on: F3-025 (grid navigation), F3-078 (ground), F3-079 (the walk checks), F3-090 (hand-made places)
- Tasks: I3-900

## Goal
Let enemies find their way over uneven ground with today's grid: **each cell gets a height and links to its
neighbours by walk, ramp, drop or jump**, as long as no floor lies above another (GD3-002). Full navigation meshes stay
in Phase 6.

## Scope
- **Heights on the grid** (`ember.navgrid`): `NavGrid` gains an optional height per cell (metres, `NaN` for none) and,
  for each of the 8 directions, a **link kind**: `WALK` (height difference within `stepHeight`, slope ≤ `maxSlope`),
  `DROP` (down by more than a step and at most `maxDrop`), `JUMP` (up by more than a step and at most `jumpHeight`),
  or none. Kinds are derived from heights and the agent's settings when the grid is built; cost per kind is set by the
  agent (drops and jumps cost more).
  - The module's table: `ember.navgrid` depends only on rules 1–2 and `ember.collision`; heights are plain data, so no
    new dependency. (The plan named `kit.ai`; the data must live where `PathFinder` and `FlowField` are, so this spec
    puts it in `ember.navgrid` and `kit.ai` only uses it.)
- **Path finding and flow fields** follow links: `PathFinder` (A*) uses the link's cost and refuses missing links;
  `FlowField` (the swarm's) the same. A path step carries its link kind so a follower can jump or drop (F3-085).
- **Agent settings** (`NavAgent`): `stepHeight` (0.4 m), `maxSlope` (45°), `maxDrop` (1.5 m), `jumpHeight` (1.0 m;
  0 for enemies that cannot jump), `radius`.
- **Building from ground** (`kit.procgen`, `GroundNavBuilder`): an area's grid at 0.5 m cells from `AreaGround`
  (height = ground height at the cell's centre; blocked where props with bodies stand, under deep water, and at cliffs
  wider than a cell); built as a step of the area's staged build (F3-078). Neighbouring areas' grids are joined at their
  gates.
- **The check that no floor lies above another:** a hand-made place (F3-090) whose walkable surfaces overlap in plan
  view by more than one cell at heights more than 2 m apart is refused with an error naming the place and cells
  (the editor shows it; the game's loader refuses it).
- **Dynamic obstacles:** props that move far (more than 1 m) or break mark their cells changed; the grid updates those
  cells in the next step (bounded work per frame).

## Non-goals
- Bridges one can walk under, multi-floor buildings, ladders.
- Navmeshes, crowds, off-mesh links (Phase 6).

## User-facing behaviour
Enemies walk around cliffs, take ramps, drop down short ledges and jump onto low steps to reach the player; they do
not stand helplessly below a terrace that has a ramp.

## API sketch
```java
// ember.navgrid
@PublicApi public enum LinkKind { NONE, WALK, DROP, JUMP }

@PublicApi public final class NavAgent {
    public float stepHeight = 0.4f; public float maxSlope = 45f; public float maxDrop = 1.5f;
    public float jumpHeight = 1.0f; public float radius = 0.4f;
    public int dropCost = 3; public int jumpCost = 4;                  // multiples of a walk step
}

public final class NavGrid {
    /** Turns on heights for this grid (all NaN at first); allocates once. */
    public void enableHeights();
    public float height(int cellX, int cellZ);
    public void setHeight(int cellX, int cellZ, float metres);
    /** The link from a cell to its neighbour in one of 8 directions, for {@code agent}; computed on demand, cached. */
    public LinkKind link(int cellX, int cellZ, int direction, NavAgent agent);
}

public final class PathFinder { public boolean find(NavGrid grid, NavAgent agent, float fromX, float fromZ,
                                                    float toX, float toZ, NavPath out); }
public final class NavPath { public LinkKind link(int step); /* points now carry y */ }

// kit.procgen
@PublicApi public final class GroundNavBuilder {
    public void build(AreaGround ground, IntArray bodies, NavAgent agent, NavGrid out);   // one area, bounded
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** build a grid per area from the ground; `PathFinder.find` and flow fields take an agent.
- **Names:** "link", "drop", "jump", "step height", as in common navigation tools.
- **Units and conventions:** metres, degrees.
- **Per-frame calls:** path following reads `NavPath`; finding runs on demand; neither allocates once warm.
- **Cost:** `find` is A* over the grid (named as today); links are cached per agent kind (at most 4 kinds a game).
- **Internal state:** the grid's arrays are not handed out.
- **Misuse:** `link` on a grid without heights → `WALK` where walkable (flat grids behave as today); an agent with
  `jumpHeight > maxDrop` is allowed; negative values → `IllegalArgumentException` naming the field.

## Data model
`NavGrid` heights (float per cell) and a link cache per agent kind (a byte per cell and direction). Not saved.

## Dependencies
`ember-core` only; `kit.procgen` builds grids from its own ground.

## Lifecycle/resource ownership
Grids belong to their area and are dropped with it; joined edges are rebuilt when a neighbour loads or unloads.

## Error handling
As in the API review; the overlap check's error as in the scope.

## Performance considerations
- An area's grid (64 × 64) built in at most 2 ms on the phone, as one step.
- `find` across a 3 × 3-area region (192 × 192 cells) at most 2 ms on the phone; the swarm uses one flow field per
  target, rebuilt at most every 0.5 s.
- No allocation per frame.

## Worked example
```java
NavAgent grunt = new NavAgent(); grunt.jumpHeight = 0f;   // cannot jump; takes ramps and drops
if (finder.find(grid, grunt, ex, ez, px, pz, path)) { follower.follow(path); }
```

## Acceptance criteria
1. On the prototype's area rebuilt as a grid, an agent without a jump reaches the terrace by a ramp, the pit's floor by
   a drop or the ramp, and never the 3.5 m ledge; an agent with a 2 m jump reaches the block, not the ledge.
2. Flat grids give the same paths as today (Ember Shooter's navigation tests pass unchanged).
3. A hand-made place with a floor over another is refused with the error.
4. Budgets on the phone as above.

## Tests
`NavGridHeightsTest` (links by kind), `PathFinderHeightsTest`, `FlowFieldHeightsTest`, `GroundNavBuilderTest`,
`FloorOverFloorTest`; the existing navigation tests unchanged.

## Risks/open questions
1. **Module:** the plan said `kit.ai`; the spec puts the heights in `ember.navgrid` (see scope). The developer
   confirms.
2. **Thin cliffs and props** smaller than a cell may let paths pass where capsules cannot; the builder blocks cells by
   the agent's radius (as `NavGridBuilder` does today).
