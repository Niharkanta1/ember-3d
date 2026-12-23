# F3-148 — Resources, building and production

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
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
