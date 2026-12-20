# F3-097 — Crowds on navmeshes

- Status: Draft, approved by the developer 2026-12-21 with the rest of Phase 6's specs (F3-095 to F3-101), every
  proposal as written (the nav worker thread included)
- Phase: 6
- Module / package: `ember-nav` (`ember.nav`)
- Depends on: F3-095, F3-096, S3-04 (crowd costs)
- Tasks: I3-1020

## Goal
Move many agents on a navmesh at once, each to its own target, **keeping off each other and the walls** (Detour's
crowd: corridors, local avoidance, separation), as an ECS component and system. The crowd either **moves the entity
itself** (games without physics) or **gives a wanted velocity** to whatever moves it (a capsule character, F3-100) and
takes the real position back.

## Scope
- **`CrowdAgent` component:** radius, height, top speed, acceleration, separation weight, avoidance quality (low,
  medium, high), a filter number (the crowd's filters, F3-096), a **mode** (`MOVE_ENTITY` or `DESIRED_VELOCITY`), and
  what it may do: anticipate turns, optimise its corridor by sight and over time, separate.
- **Targets:** `crowd.setTarget(entity, point)`, `setVelocity(entity, velocity)` (steered by hand, still avoided by
  others), `stop(entity)`; the agent's state (`idle`, `moving`, `arrived`, `on link`, `no way`) and its wanted and real
  velocity are read back.
- **`CrowdSystem`** in the `FIXED` phase: adds agents for new `CrowdAgent`s (placed at the nearest mesh point),
  removes them for removed ones, steps the crowd, then writes either the entity's `Transform` (position, and a turn
  towards its velocity at a set rate) or the agent's wanted velocity. In `DESIRED_VELOCITY` mode the system reads the
  entity's position back before the next step, so a character pushed or stopped by physics is followed.
- **Off-mesh links:** when an agent reaches a link, the crowd stops steering it and raises `CrowdLinkReached`
  (entity, kind, user id, start, end). By default the system moves it along the link in a set time by kind (a jump an
  arc of 0.6 s, a drop 0.4 s, a ladder at 1 m/s, a door 0.3 s); a game that animates it itself sets `handleLinks
  = false` and calls `crowd.finishLink(entity)`.
- **Limits:** a crowd's size is set at its making (default 64 agents); the crowd's filters (at most 16); the area
  around an agent looked at for neighbours (default 4 × radius × 3).
- **Events:** `CrowdArrived` (within an arrival distance of its target), `CrowdNoWay` (the target is unreachable:
  the agent goes to the nearest reachable point and stops), `CrowdLinkReached`.
- **Drawing:** each agent's corridor, its next corner, its velocity and its neighbours, through `ember.debug`.

## Non-goals
- Formations, squads, cover (Phase 7b, `kit.ai`), group orders (Phase 9).
- Changing `kit.ai`'s `SwarmSystem` or its flow fields: a game uses a swarm on the grid or a crowd on the navmesh.
- Animation choice from velocity (games and `ember.animation` do it; the demo shows how).

## User-facing behaviour
Fifty agents sent across a level flow round each other in corridors and doorways instead of piling up, slow down
when they arrive, take a ramp in a stream and jump down a ledge through a link one after the other.

## API sketch
```java
// dev.ember3d.nav
@PublicApi public final class CrowdAgent {                 // component
    public enum Mode { MOVE_ENTITY, DESIRED_VELOCITY }
    public enum Avoidance { LOW, MEDIUM, HIGH }
    public float radius = 0.4f, height = 1.8f, maxSpeed = 3.5f, maxAcceleration = 8f;
    public float separationWeight = 2f, arrivalDistance = 0.5f, turnRate = 540f;   // degrees a second
    public Avoidance avoidance = Avoidance.MEDIUM;
    public int filter;                                     // index into the crowd's filters
    public Mode mode = Mode.MOVE_ENTITY;
    public boolean anticipateTurns = true, optimiseBySight = true, optimiseOverTime = true, separate = true;
    public final Vector3 desiredVelocity = new Vector3();  // written by the system in DESIRED_VELOCITY mode
}

@PublicApi public enum CrowdState { IDLE, MOVING, ARRIVED, ON_LINK, NO_WAY }

@PublicApi public final class NavCrowd implements Disposable {
    public NavCrowd(NavMesh mesh, int maxAgents, float maxAgentRadius);
    public NavFilter filter(int index);                    // 0..15, made on first use
    public boolean setTarget(int entity, Vector3 point);   // false if no mesh point near it
    public void setVelocity(int entity, Vector3 velocity);
    public void stop(int entity);
    public CrowdState state(int entity);
    public Vector3 velocity(int entity, Vector3 out);
    public boolean nextCorner(int entity, Vector3 out);
    public void finishLink(int entity);
    public int size();
    public void dispose();
}

@PublicApi public final class CrowdSystem extends EntitySystem {
    public CrowdSystem(NavCrowd crowd);                    // FIXED phase
    public boolean handleLinks = true;
    public void setLinkTime(NavLinkKind kind, float seconds);
}

@PublicApi public record CrowdArrived(int entity) {}       // events on the world's bus, as RagdollEnded
@PublicApi public record CrowdNoWay(int entity) {}
@PublicApi public record CrowdLinkReached(int entity, NavLinkKind kind, int userId) {}

@PublicApi public final class CrowdDrawing { public static void draw(NavCrowd crowd, World world, DebugCanvas canvas); }

@PublicApi public final class NavKit { public static void register(ComponentRegistry registry); }   // CrowdAgent in prefabs
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add `new CrowdSystem(new NavCrowd(mesh, 64, 0.6f))`; give entities a `CrowdAgent`; call
  `crowd.setTarget(entity, point)`.
- **Names:** Detour's (crowd, agent, separation, avoidance) and the engine's (`Transform`, `EntitySystem`).
- **Units and conventions:** metres, metres a second, degrees a second; Y up.
- **Per-frame calls:** the system's step; reading state and velocity; no allocation on our side except an event
  record when an agent arrives, has no way or reaches a link (rare, as the engine's other events). recast4j's crowd
  garbage is measured (S3-04).
- **Cost:** the step grows with agents and their neighbours; the Javadoc of `NavCrowd` names the phone's cost per
  agent count.
- **Internal state:** the crowd's agents are reached only through entity numbers.
- **Misuse:** more agents than `maxAgents` → the extra agent stays idle and the log names the crowd's size once;
  an agent with a radius over `maxAgentRadius` → `IllegalArgumentException` naming both; `setTarget` on an entity
  without a `CrowdAgent` → `IllegalArgumentException`; an agent placed off the mesh → `NO_WAY` and a warning with its
  position.

## Data model
`CrowdAgent` (component, prefab fields as listed), the crowd's agent table (entity number → Detour index), events. Not
saved: a loaded game sets targets again.

## Dependencies
F3-095, F3-096, `ember.ecs`, `ember.event`, `ember.data` (component registration), `ember.debug`.

## Lifecycle/resource ownership
A crowd belongs to the scene with its mesh; disposed before the mesh. Tiles removed under an agent (F3-098) leave it
`NO_WAY` until its tile returns; it is not moved.

## Error handling
As in the API review.

## Performance considerations
On the phone (S3-04 final): a step of 24 agents at most 1 ms, of 50 at most 2 ms, at 60 Hz; `MEDIUM` avoidance by
default, `LOW` on the low tier (a tier setting the game applies). No allocation on our side after warming up.

## Worked example
```java
NavCrowd crowd = new NavCrowd(mesh, 64, 0.6f);
crowd.filter(0).setCost(NavAreas.WATER, 3f);
world.addSystem(new CrowdSystem(crowd));
int guard = world.create(); world.add(guard, new CrowdAgent());
crowd.setTarget(guard, doorway);
```

## Acceptance criteria
1. 50 agents crossing a 4 m doorway from both sides all arrive within 30 s in a test, none stuck for more than 3 s.
2. An agent in `DESIRED_VELOCITY` mode held back by an outside push is followed from its real position, and arrives.
3. An agent reaching a drop link raises `CrowdLinkReached` and, with links handled, lands at the link's end in the set
   time; with `handleLinks` off it waits until `finishLink`.
4. Removing an entity removes its agent; the crowd's slots are reused.
5. Phone budgets as above in the demo (F3-101).

## Tests
`CrowdSystemTest` (1, 4, events), `CrowdVelocityModeTest` (2), `CrowdLinksTest` (3), `CrowdAllocationTest`.

## Risks/open questions
1. Detour's crowd moves agents on the mesh without physics; a character pushed off the mesh by physics is pulled back
   to the nearest point, which can look like a jump. The bridge (F3-100) keeps pushes small.
2. Crowds larger than about 100 agents need more than one crowd or a coarser update rate (Phase 9).
