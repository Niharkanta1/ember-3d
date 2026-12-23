# F3-148 — Resources, building and production

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.strategy`
- Depends on: F3-145, F3-146, F3-105 (prefabs), F3-090 (rules for places)
- Tasks: I3-1550

## Goal
Workers gather, stores fill, buildings go up where there is room for them, and make units: the economy of a strategy
game, and most of a builder's.

## Scope
- **`Stock`:** what a team has, by kind, with limits; a price is paid whole or not at all; event `StockChanged`.
- **`ResourceNode`** (component): kind, how much is left, how many can work at it. **`Gatherer`** (component): what it
  carries. The order `gather`: go, work, bring it to the nearest store, go back; when nothing is left, to the next.
- **`BuildingType`** (JSON): prefab, size in cells, price, time, what must stand first, what it makes, what it stores.
- **Placing:** a see-through building follows the pointer on the grid, green or red cell by cell, turned in quarters,
  and says why it cannot stand there: taken, too steep, not explored, too far away. Walls are drawn in a line.
- **`Construction`** (component): grows with the workers at it and its health with it; stopping gives a share back.
- **`Production`** (component): a queue of up to eight, paid when queued, with a place where new units gather; how many
  units a team may have.

## Non-goals
Goods carried from building to building by themselves (F3-149 has colonists for it), markets, research trees beyond
"needs this building", roads, electricity.

## API sketch
```java
@PublicApi public final class Stock {
    public int get(String kind);
    public void add(String kind, int amount);
    public boolean tryPay(Price price);
}
@PublicApi public final class Building {
    public Building(World world, NavGrid grid, PrefabLibrary prefabs, EventBus events);
    public BuildCheck check(BuildingType type, int cellX, int cellZ, int quarterTurns, int team);
    public int tryPlace(BuildingType type, int cellX, int cellZ, int quarterTurns, int team);   // or World.NONE
}
@PublicApi public final class Production { public boolean tryQueue(String type); public void cancel(int index); }
```

## Data
`strategy/buildings.json`, `units.json` and `damage.json`, checked when loaded: an unknown prefab, resource or building
is named with file and entry. Resources, start places and buildings that stand from the beginning are map objects with
these components, set in the editor.

## Performance
50 workers and 60 buildings: 0.3 ms a step on the phone. Placing a building stops no frame for more than 4 ms.

## Acceptance criteria
1. Ten workers empty three nodes, and the stock holds exactly what was in them.
2. Nothing is paid twice or lost: over 1000 random orders to build, queue, cancel and destroy, the sums are right.
3. A building stands only where all its cells are free; units on them step aside, and nobody is walled in inside it.
4. Units are made in order, stand at the gathering place, and wait when the limit is reached.
5. A map with resources and start places is made in the editor without code, and its page in the guide says how.

## Tests
`GatherTest` (1), `EconomyTest` (2), `PlacementTest` (3), `ProductionTest` (4), the editor's check part (5).

## Risks and questions
**Proposed default:** paid when placed or queued, and given back whole while nothing has been worked on it.

## Implementation notes (2026-12-23)
Criteria 1 to 4 are done in `GatherTest`, `EconomyTest`, `PlacementTest` and `ProductionTest`. **Criterion 5 is open:**
the map made in the editor, its check and its guide page come with `demo-strategy` (F3-151), the first project that has
these components. The times on the phone are measured there too.

- **Names:** `Building` is the component on a building, so that maps can have some from the beginning; what the sketch
  calls `Building` is the system `Buildings`. Queueing is in `ProductionSystem`, as it pays and spawns; `Production` is
  what a building is making. `BuildSystem` and `GatherSystem` carry out the orders `build`, `gather` and `deliver`.
- **What comes back:** the whole price while nothing has been worked on it, then the share that is not made yet,
  rounded down. A destroyed building gives back its queue, not its own price.
- **An order to gather names a kind** after its first step: the first tree may be gone long before the order is done.
  For this there is `Orders.change`.
- **Full stores:** who brings something waits at the store with it; nothing is thrown away.
- **More hands:** two builders are 1.6 times as fast as one, five 3.1 times. They go on to the next site within 12 m.
- **Units on a site** are pushed out by `GroupMoveSystem`; the site closes its cells at once.
- **`BuildPlacer`** is the building in the player's hand, with its cells and walls drawn in a line; the game reads the
  input for it.
- **Inside a system** the world attaches components only after that system. So a new unit gets its first order in the
  next step, and a site its first look; a computer player can build from a system. A unit's prefab must have a `Unit`.
- **`StartPlace`** marks where a team begins. The game puts its first building and units there.
- **Criterion 5 (2026-12-23):** `phone-strategy.sh build` builds barracks and makes five swordsmen by touch alone (F3-151).
