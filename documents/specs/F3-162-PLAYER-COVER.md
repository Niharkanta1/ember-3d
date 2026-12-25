# F3-162 — Taking cover

- Status: Implemented 2026-12-25, not reviewed by the developer yet; spec approved 2026-12-23 with the proposed defaults
- Phase: 10
- Module / package: `kit.cover`, `kit.character`, `kit.ai`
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

## Implementation notes (I3-1690, 2026-12-25)
**Made.** The package `kit.cover`: `CoverEdge`, `CoverEdges` (finds them from the soldiers' `CoverPoints`), `CoverMover`
(the player's component), `CoverMoverSystem` (fixed step, before the character controller), `CoverControlsSystem`
(actions `cover` and `jump`, axis `move`), `CoverKit`. `kit.ai`: `CoverUser.suppressSeconds`, `grenadeAfter`, `grenades`,
`wantsThrow` and `throwAt`; all off unless set. `kit.character`: `Crouch.keepDown`, `AimBody.lean` and `side`.
`kit.combat`: `HitParts.coveredBelow`.

**Keys.** A short press takes or leaves cover; held for 0.25 s it runs to the cover that is looked at; `hold` makes it last
only while the key is down. Pushing away for 0.2 s leaves too. Pushing on at an end for 0.25 s goes round the corner.

**Deviations**
1. A package of its own instead of `kit.character` and `kit.ai`: those must not use each other, and cover needs both and
   `kit.combat`. ARCHITECTURE.md rule 7 and its test allow it that.
2. The edges are felt along the walls from the places that `CoverFinder` found. A wall without such a place has no edge.
3. Leaning out of high cover, the capsule still reaches the ground. Shots below `coveredBelow` (0.9 m) do nothing then.
4. `mayFire` holds a shot back that would end in the cover within 2 m, also when the player points at the cover itself.
5. For blind fire the kit gives the place of the weapon (`blindGun`) and says whether it may fire; how widely it spreads is
   the weapon's number, set by the game. The game also throws the soldiers' grenades.
6. No film yet: `demo-tps` is the first game with it, and its runs film it.

**Checked** (`gradlew :demos:demo-fps:core:test :kits:kit-gameplay:test :kits:kit-physics:test`; all passed)
| Criterion | Result |
|---|---|
| 1 | `CoverEdgeTest`, 50 seeded places of the Depot: 21 covers taken, 29 times none |
| 2 | `CoverFightTest`: no shot hits behind the crates; leaning out legs take no damage and the head does |
| 3 | `CoverEdgeTest`: along 28 edges both ways and round 20 corners, never more than 8 cm off the line |
| 4 | `CoverFightTest`: 250 looks from high and low cover, 154 may fire, none hits the cover; 96 are held back |
| 5 | `DepotFightTest` passes unchanged |
| 6 | `CoverBreakTest`: free within 0.3 s, hidden and aiming, and walks on |

84 edges of the Depot in 3 to 8 ms (budget 200); looking for a cover 0.013 ms (budget 0.05). How it feels is not judged yet.
