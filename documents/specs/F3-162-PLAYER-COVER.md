# F3-162 — Taking cover

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `kit.character`, `kit.ai`
- Depends on: F3-130 (cover and squads), F3-161
- Tasks: I3-1690

## Goal
One key presses the player against a wall or a crate. From there they look round, shoot over it and run to the next.

## Scope
- **The same places as the soldiers:** `CoverPoints` of F3-130 are extended to edges along which one can move, high or
  low, found when the map is loaded.
- **In cover:** move along the edge, stop at its end, crouch behind low cover, turn the corner when the edge goes on.
- **Out of cover to shoot:** aiming leans out to the side or rises above it. The shot leaves only when the muzzle is
  free. Shooting blindly without looking out is possible and spreads widely.
- **To the next cover:** hold the key while looking at a cover up to 12 m away and the character runs there; vault over
  low cover.
- **Camera:** goes to the open side by itself and looks along the wall; `ShoulderCamera.side` is set by the cover.
- **Soldiers know it:** they fire at where they saw the player last, throw a grenade after 6 s, and go round the side.
- **Key or stick:** hold or press as a setting. The keys are actions of the input map.

## Non-goals
Climbing, cover that is destroyed while in use beyond being thrown out of it, two people at one edge.

## API sketch
```java
@PublicApi public final class CoverEdge { public final Vector3 from, to, normal; public CoverKind kind; }
@PublicApi public final class CoverMover {               // component of the player
    public enum State { NONE, ENTERING, IN, LEANING, RUNNING, VAULTING }
    public State state();
    public boolean tryEnter(Vector3 look);
    public void leave();
    public float along;                                  // -1 to 1, from the controls
    public boolean aiming;
}
```

## Performance
Edges for `demo-fps`'s Depot: at most 200 ms when loading, or baked with the navmesh. Looking for the next cover:
0.05 ms.

## Acceptance criteria
1. At 50 seeded places of the test map the key takes the cover one looks at, or says there is none.
2. Behind high cover no shot from the covered side hits; when leaning out only head, arm and shoulder can be hit.
3. Moving along an edge never leaves it, enters a wall or falls off a ledge.
4. No shot of the player hits the cover they lean out of.
5. The soldiers' fights of `DepotFightTest` end as before.
6. When the cover breaks, the player stands free within 0.3 s and can move.

## Tests
`CoverEdgeTest` (1, 3), `CoverFightTest` (2, 4, 5), `CoverBreakTest` (6), a film for the feeling.

## Risks and questions
- How it feels cannot be tested by script; the developer has to play it before `demo-tps` is built on it.
- **Proposed default:** press once to enter and again to leave; pushing away from the wall leaves too.
