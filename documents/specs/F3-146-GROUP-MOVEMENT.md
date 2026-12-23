# F3-146 — Groups that walk, and formations

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `kit.strategy`
- Depends on: S3-05, F3-086 (flow fields over heights), F3-145
- Tasks: I3-1530

## Goal
Two hundred units walk where they are sent, around buildings and past each other, and stand in order when they arrive.

## Scope
- **`Unit`** (component): speed, radius, turning; written: velocity, whether it stands, walks or is stuck.
- **`GroupMoveSystem`:** one flow field for all who go to the same place, kept in a pool and dropped when unused;
  neighbours keep apart by a spatial grid; who stands makes way for who walks; places on the ground's height.
  It writes the `Transform`: units have no physics body.
- **Formations:** `LINE`, `BLOCK`, `WEDGE`, `LOOSE`. Each unit gets the free place nearest to it, so ways do not cross;
  shooters stand behind. On the way the group goes as fast as its slowest, if the order says so.
- **Arriving:** a group is there when most are and the rest can get no nearer; nobody pushes for a point for ever.
- **Buildings** block cells while playing (`NavObstacles`); fields are made anew in parts,
  800 cells a step for all of them together (S3-05). Who is caught on a corner is pushed to its cell's middle.
- **Orders** `move`, `patrol`, `hold` and `stop`.

## Non-goals
Ships and aircraft, units in several storeys, squads as one thing that cannot be split, steering of vehicles.

## Decision: flow fields on a grid, not the navmesh crowd
The navmesh crowd takes the phone 4.8 ms a step for 50 agents (F3-101), and each has a way of its own. A flow field is
made once for a whole group. The navmesh stays the better choice for few characters in buildings with storeys.

## API sketch
```java
@PublicApi public final class Unit { public float speed = 3.5f, radius = 0.4f, turnRate = 540f; ... }
@PublicApi public final class GroupMoveSystem extends EntitySystem {
    public GroupMoveSystem(World world, NavGrid grid, EventBus events);
    public int send(IntArray units, float x, float z, Formation formation, float yaw);   // makes a field: not constant
}
@PublicApi public enum Formation { LINE, BLOCK, WEDGE, LOOSE }
```

## Performance
Phone, a map of 128 x 128 m with cells of 1 m: 200 units at most 2 ms a step in the middle and 4 ms at worst, with four
fields being made; desktop 500 units 1 ms. No garbage per step. At most 16 fields at once.

## Acceptance criteria
1. 100 units through a gap of 4 m all arrive, in 20 of 20 random starts.
2. Two groups of 50 walk through each other and both arrive.
3. No two stand in each other by more than 20% of their radius for longer than 1 s.
4. In formation, 95% stand within 0.5 m of their place, turned the way asked for.
5. A building put in their way is walked round; a place that cannot be reached ends the order beside it.
6. The same start and orders give the same end on one computer, step by step.

## Tests
`GroupMoveTest` (1, 2, 3, 5, 6), `FormationTest` (4), an allocation test and a benchmark.

## Risks and questions
- S3-05 moved 200 units on the phone in 1.1 ms a step, 4.0 ms at worst, so the worst step has nothing to spare.
- In S3-05 those who walk against each other could stand in each other up to half their width. Criterion 3 is stricter.

## Implementation notes (2026-12-23)
| Criterion | State |
|---|---|
| 1 A gap of 4 m | Done: 100 of 100 in 20 of 20 starts, `GroupMoveTest` |
| 2 Through each other | Done, five starts |
| 3 Not in each other | Done: checked in each step of the walks above |
| 4 In formation | Done: each formation with 7 and 40 units, `FormationTest` |
| 5 Buildings, closed places | Done |
| 6 The same end | Done |

- **A group is all who carry out the same `Order` object.** `GroupMoveSystem.march` makes one with a formation, a
  direction and `together`, as slow as the slowest; `send` of the sketch is `orders.give` with it.
- **Places** are given rank by rank from the front and from left to right within a rank, so ways do not cross. The spec
  said the nearest free place; one after another that leaves the last ones long ways across.
- **Order done:** when all are there, or 60% are and nobody came nearer for 1.5 s. Until then those who are there keep
  their places. After 8 s without any progress it fails, as it does beside a place that is closed off.
- **Single units** are sent by other systems with `walk`, `stand` and `release`; they find a way of their own, two
  searches a step. Groups of one or two do the same instead of making a field.
- **Heights** come from `kit.ai`'s `GroundProbe`. A `NavAgent` makes the fields mind slopes; tried only on level grids.
- Times: see `FormationTest` on the desktop; the phone is measured in `demo-strategy`.
