# F3-100 — `kit-nav`: the AI kit on navmeshes

- Status: Implemented 2026-12-21 (I3-1050), speed not measured yet; approved by the developer 2026-12-21 with the
  rest of Phase 6's specs (F3-095 to F3-101), every proposal as written. Where the code differs from the text
  below, the implementation notes at the end say so
- Phase: 6
- Module / package: `kit-gameplay` (`kit.ai`: a navigation interface, ways and walkers, added beside the swarm);
  `kit-nav` (`dev.ember3d.kit.nav`, the bridge)
- Depends on: F3-096, F3-097, F3-099 (the `kit-nav` module), F3-030 (brains, swarm), F3-064 (characters),
  F3-086 (grid paths over heights)
- Tasks: I3-1050

## Goal
Let `kit.ai`'s brains send characters somewhere **without knowing whether a grid or a navmesh finds the way**: a
small interface in `kit.ai` that the grid fulfils in `kit.ai` itself and the navmesh fulfils in `kit-nav`, as
`kit.character`'s `CharacterBackend` is fulfilled by `kit-physics` (rule 8). Characters walk ways or join a crowd and
are moved by `kit.character` as today, so they keep their capsules, animation and abilities. **Nothing in the grid
path changes:** `SwarmSystem`, `FlowField`, `PathFinder` and every game and demo using them stay as they are.

## Scope
- **`kit.ai` (added, nothing changed):**
  - `NavBackend`: `findWay(from, to, kind, Way out)`, `nearestWalkable(point, out)`, `walkableStraight(from, to)`,
    `randomWalkable(around, radius, random, out)`. `kind` is the agent's kind number (the grid's `NavAgent` settings or
    the navmesh's filter, by the backend's own table).
  - `Way`: points with a kind each (`WALK`, `JUMP`, `DROP`, `LADDER`, `DOOR`, `CUSTOM`), `partial`, reused.
  - `GridNavBackend`: the interface over today's `NavGrid` and `PathFinder` (heights and links of F3-086), written
    beside them; `JUMP` and `DROP` come from the grid's `LinkKind`.
  - `Walker` component: a target point or entity, a kind, a speed share, an arrival distance, a re-plan interval
    (default 0.5 s for a moving target), state (`idle`, `walking`, `arrived`, `no way`) and what the walker is at
    (`WALK` or a link kind).
  - `WalkerSystem` (`FIXED`, after the brains, before the character system): for walkers not in a crowd, finds a way
    through the backend (re-planned at the interval or when told by `NavWaysChanged`), steers along it with look-ahead
    and writes the entity's `Intent` move and face; at a `JUMP` corner asks for a jump (as `SwarmSystem` does), at a
    `DROP` walks off, at `LADDER` and `DOOR` raises `WalkerAtLink` for the game.
  - Brain helpers: `Brains.goTo(world, entity, point)`, `follow(entity, target)`, `wander(radius)`, `patrol(points)`
    as small states over `Walker`, usable in state machines and behaviour trees.
- **`kit-nav`:**
  - `NavMeshBackend`: `NavBackend` over a `NavMesh` and a `NavQuery`, with a filter per kind.
  - **Crowd walkers:** `CrowdWalkerSystem` for entities with both `Walker` and `CrowdAgent` in `DESIRED_VELOCITY`
    mode: the walker's target becomes the crowd's target; the crowd's wanted velocity becomes the `Intent` move; the
    character system moves the capsule (planar or physics); the crowd reads the real position back (F3-097). Links:
    `CrowdLinkReached` becomes the character's jump or drop and `finishLink` when it lands.
  - Sight along the floor: `NavMeshBackend.walkableStraight` uses the mesh's raycast; `kit.ai`'s senses are not
    changed (sight stays rays in collision or physics).
  - `NavKitBridge.register(...)`: registers `Walker` and `CrowdAgent` for prefabs and adds the systems in their order.

## Non-goals
- Changing or replacing `SwarmSystem`, flow fields or the grid builders; moving Ember Shooter or Tumble Valley to
  navmeshes.
- Cover, squads, formations (Phase 7b), RPG schedules (Phase 7c).
- Root-motion-driven agents (a later change if the RPG needs it).

## User-facing behaviour
A guard with a brain patrols between points, sees the player, follows them across floors and down a ledge, and goes
back to patrolling when it loses them; on a navmesh a group of guards spreads round a doorway instead of queuing in
one line. The same brain works on a grid game, with grid ways.

## API sketch
```java
// dev.ember3d.kit.ai (kit-gameplay)
@PublicApi public interface NavBackend {
    boolean findWay(Vector3 from, Vector3 to, int kind, Way out);           // a search: not constant time
    boolean nearestWalkable(Vector3 point, int kind, Vector3 out);
    boolean walkableStraight(Vector3 from, Vector3 to, int kind);
    boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out);
}

@PublicApi public enum WayKind { WALK, JUMP, DROP, LADDER, DOOR, CUSTOM }

@PublicApi public final class Way {
    public Way(int capacity);                                // default 64
    public int size(); public Vector3 point(int i, Vector3 out); public WayKind kind(int i);
    public int linkId(int i); public boolean partial(); public void clear();
}

@PublicApi public final class GridNavBackend implements NavBackend {
    public GridNavBackend(PathFinder finder, NavGrid grid);
    public void setAgent(int kind, NavAgent agent);          // kind 0 by default: new NavAgent()
}

@PublicApi public final class Walker {                       // component
    public enum State { IDLE, WALKING, ARRIVED, NO_WAY }
    public final Vector3 target = new Vector3();
    public int targetEntity = -1;                            // follows an entity when set
    public int kind;                                         // the backend's agent kind
    public float speed = 1f;                                 // share of the character's top speed
    public float arrivalDistance = 0.6f, replanSeconds = 0.5f;
    public State state = State.IDLE;
    public WayKind at = WayKind.WALK;
}

@PublicApi public final class WalkerSystem extends EntitySystem { public WalkerSystem(NavBackend backend); }
@PublicApi public record WalkerAtLink(int entity, WayKind kind, int linkId) {}
@PublicApi public record NavWaysChanged() {}                 // raised by a backend when its world changed

// dev.ember3d.kit.nav (kit-nav)
@PublicApi public final class NavMeshBackend implements NavBackend {
    public NavMeshBackend(NavMesh mesh, int maxNodes);
    public NavFilter filter(int kind);
}
@PublicApi public final class CrowdWalkerSystem extends EntitySystem { public CrowdWalkerSystem(NavCrowd crowd); }
@PublicApi public final class NavKitBridge {
    public static void register(ComponentRegistry registry);
    public static void addSystems(World world, NavMeshBackend backend, NavCrowd crowd);   // walker, crowd, crowd walker
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `world.add(guard, new Walker()); walker.target.set(point);` with `WalkerSystem(backend)` added once;
  the backend is a grid's or a navmesh's.
- **Names:** "way" and "walker" are new in `kit.ai` so that they do not clash with `ember.navgrid`'s `NavPath` and
  `NavAgent` or `ember.nav`'s `NavMeshPath` and `CrowdAgent`.
- **Units and conventions:** metres, seconds; Y up.
- **Per-frame calls:** the walker and crowd walker systems; no allocation (ways reused per walker, made when the
  component is added).
- **Cost:** `findWay` is a search; the walker system re-plans at most `replanSeconds` apart per walker and at most
  `plansPerStep` (default 4) walkers a step, oldest first.
- **Internal state:** a walker's way is private to the system; the component shows the state only.
- **Misuse:** a `Walker` on an entity without `Intent` → `IllegalStateException` naming the entity when the system
  first sees it; `CrowdWalkerSystem` with a `CrowdAgent` in `MOVE_ENTITY` mode → the same, naming the mode; an unknown
  kind → kind 0 and a warning once.

## Data model
`Walker` (component, prefab fields as listed), `Way`; nothing saved (brains set targets again after loading).

## Dependencies
`kit.ai`: `kit.common`, `ember.navgrid` (already used). `kit-nav`: `kit.ai`, `kit.character` (jumps), `ember-nav`.

## Lifecycle/resource ownership
Backends belong to the scene with their grid or mesh. A walker's way is dropped with the component.

## Error handling
As in the API review. A way that fails leaves the walker `NO_WAY` and still; brains decide (the helpers wander).

## Performance considerations
24 walkers on the phone (S3-04 final): walker steps at most 0.3 ms a frame on top of the crowd and the character
system; re-planning spread so that no step does more than 4 searches. Checked in the demo (F3-101).

## Worked example
```java
NavMeshBackend nav = new NavMeshBackend(mesh, 2048);
NavKitBridge.addSystems(world, nav, crowd);
Walker w = world.get(guard, Walker.class); w.targetEntity = player;
```

## Acceptance criteria
1. The same brain (patrol, follow, give up) runs on `GridNavBackend` over F3-086's test heights and on
   `NavMeshBackend` over F3-095's test level, and reaches its goals on both.
2. 24 crowd walkers as capsule characters (planar collision) follow a moving target for two minutes without getting
   stuck for more than 3 s.
3. A walker at a `JUMP` corner jumps through `kit.character`'s jump and lands at the corner's end.
4. Every navigation test and Ember Shooter's and Tumble Valley's tests pass unchanged; `SwarmSystem` is untouched
   (no diff).

## Tests
`WalkerSystemGridTest`, `WalkerSystemNavMeshTest` (1), `CrowdWalkersTest` (2), `WalkerLinksTest` (3), the existing
suites (4).

## Risks/open questions
1. Two movers (crowd and character) can disagree; the crowd reads the real position each step, and the character's
   push on agents is limited by the crowd's separation.
2. Whether a later `Swarm` on navmeshes is wanted (a swarm following a crowd instead of a flow field) is left to Phase
   7b's needs.

## Implementation notes (I3-1050, 2026-12-21)
- `kit.ai`: `NavBackend`, `GridNavBackend`, `Way`, `WayKind`, `Walker`, `WalkerSystem`, `WalkerAtLink`, `Brains`.
  `kit-nav`: `NavMeshBackend`, `CrowdWalkerSystem`, `NavKitBridge`. `SwarmSystem` and the grid's code have no change.
- **A way's kinds:** `kind(i)` says how one gets from the point before to point `i`, on both backends.
- **States:** `ARRIVED` holds until the target is 0.5 m beyond the arrival distance. A target more than 1.5 m above or
  below is on another floor and not reached. `NO_WAY` is looked at again when the ground changes, at the latest after
  two seconds; on a navmesh a walker first goes as near as it can, on a grid it stands.
- **Links:** a walker goes to a link's start first, for at most a second. A jump is held; one that fell short is over
  after 3 s and the way is looked for again. At a ladder, a door or a custom link it waits: the game moves it to the
  other end, or calls `Walker.finishLink()` and it walks straight through.
- **In a crowd** the `WalkerSystem` leaves the ways to the crowd and only takes walkers over links.

```java
NavMeshBackend nav = new NavMeshBackend(mesh, 2048, new NavCrowd(mesh));
brains.state("patrol", Brains.patrol(1f, "hunt", gate, tower)).state("hunt", Brains.hunt("patrol"));
world.addSystem(brains);
NavKitBridge.addSystems(world, events, nav);     // walkers, crowd, crowd walkers
world.addSystem(new CharacterControllerSystem(world, events, characters));
```

**Two faults in `ember-nav` found and mended**
- **Links lost by rounding (F3-095).** Detour drops a link that starts more than `agentClimb` under a tile's lowest
  ground, but measures that up to two cells too high. With the default settings the limit lay exactly on the ground, so
  a link from a tile's lowest floor was kept or lost by the last digit; with a smaller climb it was always lost. Such
  starts are now lifted to the limit. **Meshes baked before may miss links and are not noticed as old: bake them again.**
- **Agents standing in each other (F3-097).** Detour parts overlapping agents by moving them, not by their velocities,
  so in `DESIRED_VELOCITY` mode that push was lost and two of them stood still for up to 4.4 s. It is now part of
  `desiredVelocity`, at most 0.3 of the top speed.

**Checked**
- `WalkerSystemGridTest` and `WalkerSystemNavMeshTest` (criterion 1; alone and in a crowd), `CrowdWalkersTest` (2; eight
  random starts, the longest stand 0.9 s), `WalkerLinksTest` (3), the existing suites (4), and regression tests for both
  faults (`NavMeshAreaSwitchTest`, `CrowdVelocityModeTest`).
- 24 walkers alone on a grid allocate nothing per step. Searches on a navmesh and crowds do (F3-096, F3-097).
- Not checked: the time a step takes, on desktop or phone (F3-101's), and characters on real physics: the tests move them
  over heights or by planar collision.

**Deviations**
- `NavWaysChanged` became `NavBackend.version()`, a number that walkers compare: nobody has to raise an event, and a
  change nobody told of is not missed. New for it: `NavMesh.version()`.
- `Walker` is registered by `AiKit` with the package's other components, and `CrowdAgent` by `NavKit`, so
  `NavKitBridge.register` is left out: it would register them twice.
- `Walker` has `active`, `goTo`, `follow`, `stop`, `finishLink` and `takeLink`; `Way` has `add` and `setPartial` for
  backends. `WalkerAtLink` also gives the link's two ends.
- `Brains.patrol`, `wander` and `hunt` are ready `AiState`s; `goTo` and `follow` are plain calls. There is no behaviour
  tree in the kit to make nodes for.
- Constructors take the `World` and the `EventBus`; a `NavMeshBackend` takes the crowd, whose filters it shares.
- With a crowd, `NavKitBridge` turns `CrowdSystem.handleLinks` off: agents without a `Walker` wait at links for the game.

**Open**
3. Crowds are not always the same between runs when two neighbours are exactly as far from an agent: Detour keeps
   neighbours in a hash set. Uneven starting places avoid it.
