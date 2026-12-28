# F3-174 — A cheaper crowd step for phones

- Status: Implemented 2026-12-28 (approved by the developer that day with the proposed answers); the limit for 24 agents
  is missed by 0.11 ms, for 50 both are met. The result is not reviewed by the developer yet
- Phase: 6, later (the gate is met and stays so)
- Module / package: `ember-nav` (`ember.nav`, `ember.nav.internal`), `demos/demo-navmesh`
- Depends on: F3-097 (crowds), F3-101 (the demo, its meter and phone script), S3-04 (phone rounds)
- Tasks: I3-1070

## Goal
A crowd's step on the reference phone (RMX3461) within F3-097's limits: **1 ms for 24 agents, 2 ms for 50**. It takes
2.6 and 4.8 ms today. The developer accepted that miss on 2026-12-21, with a cheaper step as a task of its own if a
game needs more; this is that task.

**Where the time goes** (50 agents, F3-101, Detour's own timers, about 4.9 ms):

| Part | ms | Needed in every step? |
|---|---|---|
| Avoiding each other | 1.9 | no |
| Neighbours and walls | 1.0 | no |
| Corners of the way | 1.0 | no |
| The rest: moving, pushing apart, checking ways, searches | about 1.0 | yes, except the searches |

**What follows (estimated, not measured):** the first three are *planning* and can be spread. With each agent planning
in every 3rd step, 50 agents take about 1.3 + 1.0 = 2.3 ms and 24 about 1.2 ms. **Spreading alone just misses both
limits,** so the parts have to get cheaper too.

**Why Detour's crowd cannot simply be told to:** `Crowd.update` runs all parts in one call over one list of agents,
and the parts are private. Given half of the agents it does not see the other half. Given every 2nd step only, the
whole 4.8 ms come at once, so the worst frames stay as they are.

## Scope
1. **A step of our own** in `ember.nav.internal`, in place of Detour's `Crowd`, on Detour's public parts
   (`PathCorridor`, `LocalBoundary`, `NavMeshQuery`). Same order of parts, same formulas and weights, so that agents
   walk as today.
2. **Cheaper parts:** neighbours from a grid of plain arrays, and avoidance without a new object per velocity tried.
   Both make nothing for the garbage collector.
3. **Planning in turns:** `NavCrowd.setPlanEvery(steps)`, 1 to 4. The agents are dealt evenly to the turns, so each
   step costs about the same. Every agent still moves, keeps to the mesh and is pushed apart in every step.
4. **`demo-navmesh`** plans every 3rd step on Android and every step on the desktop; `--plan-every n` sets it for a
   run.
5. **Measuring:** three phone rounds before the change and three after each part, with the demo's script. The meter
   gets each part's time (neighbours, corners, avoidance, moving, pushing apart, searches).
6. **Documents:** guide chapter 06 (sections 8, 13 and 15), `NavCrowd`'s Javadoc, notes in F3-097 and F3-101.

## Non-goals
- Other changes to how agents behave: no new weights, no flow, no formations.
- Crowds over 100 agents, or rougher steps for agents far from the camera.
- Steps on a worker thread: the mesh changes on the main thread, and only documented threads are allowed.
- The other missed numbers of F3-101 and S3-04: a tile's build time (67 ms for 32 m) and the crate that took 1.7 s
  once.
- `kit.ai`'s swarm, `ember.navgrid` and `demos/spike-s3-04`.

## User-facing behaviour
Nothing changes for a game that sets nothing. With `setPlanEvery(3)` an agent answers an order, or another agent
stepping into its way, up to 2 steps (33 ms) later; it walks on smoothly meanwhile.

## API sketch
```java
// dev.ember3d.nav.NavCrowd: added; nothing else in the API changes
/** The most steps between two plans of an agent. */
public static final int MOST_PLAN_EVERY = 4;

/**
 * In how many steps each agent plans once: its next corner, who is near and how to pass. At first 1, every step. With
 * more, a step is cheaper, and agents answer up to that many steps less one later. May be changed at any time.
 *
 * @param steps 1 to {@value #MOST_PLAN_EVERY}
 */
public void setPlanEvery(int steps);
public int planEvery();
```
Inside (not public): `CrowdStep` (the order of the parts and the turns), `CrowdGrid` (neighbours), `Avoidance`
(velocities tried). `MeshCrowd` keeps its orders, links and searches and calls `CrowdStep` where it calls Detour's
crowd now.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing to do; on a phone one line, `crowd.setPlanEvery(3)`.
- **Names:** "plan" as in the guide's "a crowd that plans round others".
- **Units and conventions:** fixed steps, not seconds, since the cost is shared among steps.
- **Per-frame calls:** none new. Our own parts of the step allocate nothing once warm; Detour's corridor still does.
- **Cost:** `setPlanEvery` deals the turns anew, linear in the agents; its Javadoc says to set it once.
- **Internal state:** a number in, a number out.
- **Misuse:** outside 1 to 4 → `IllegalArgumentException`: "A crowd plans every 1 to 4 steps, not 6".

## Data model
For each agent, besides Detour's `CrowdAgent`: its turn, its neighbours (at most 6, as in Detour) with their
distances, its planned velocity and its push. Nothing is saved, and `CrowdAgent`'s prefab fields stay as they are.

- **Turns:** a new agent gets the turn with the fewest agents; when one leaves and two turns differ by more than one
  agent, one of the fuller turn changes over. An agent's first plan comes at its turn.
- **Between its plans** an agent keeps its wanted velocity, speeds up or slows down within its `maxAcceleration`, and
  is held on the mesh. Pushing apart uses the neighbours of its last plan at the places where they are now.
- **Links and arriving** are looked at in every step, with the corners of the last plan. At 3.5 m/s an agent goes 12
  cm in 2 steps, less than the metre before a link and the 0.5 m of `arrivalDistance`.
- **When a way breaks** (a door shuts, a tile goes) the agent plans at once, whatever its turn.

## Dependencies
No new ones. `detour-crowd` 1.5.12 stays, for `PathCorridor`, `LocalBoundary` and its agent. The new classes follow
its `Crowd` and `ObstacleAvoidanceQuery` closely: these are under the zlib licence, which allows it if changed source
is marked as changed and its notice is kept. Each such file carries both; ADR3-008 and the register get a line.

## Lifecycle/resource ownership
As in F3-097: the crowd belongs to its scene, and its system disposes it.

## Error handling
As in F3-097, and the misuse above. An agent whose polygon is gone is taken off the mesh as now (`NO_WAY` until it is
back).

## Performance considerations
On the RMX3461, profile build, `--run crowd`, 2 minutes, planning every 3rd step, middle one of three rounds:

| | Now | Limit |
|---|---|---|
| Step, 24 agents, median | 2.6 ms | 1 ms |
| Step, 50 agents, median | 4.8 ms | 2 ms |
| Step, 50 agents, 99 of 100 under | 10.3 ms | 5 ms |
| Desktop, 50 agents, every step planned, median | 0.29 ms | no slower than now |

**Built in parts, each measured on the phone before the next:** (a) our own step with cheaper parts, planning every
step; (b) planning in turns. If the limits are still missed after (b), the task ends there with its numbers; what is
left is Detour's corridor, and a replacement for that would need a spec of its own.

## Worked example
```java
NavCrowd crowd = new NavCrowd(mesh, 64, 0.6f);
if (Gdx.app.getType() == Application.ApplicationType.Android) {
    crowd.setPlanEvery(3);          // a third of the agents plans in each step
}
world.addSystem(new CrowdSystem(world, crowd, events));
```

## Acceptance criteria
1. The limits in the table above are met, or the task's notes say by how much they are missed and why.
2. Planning every step, our step walks as Detour's: 50 agents from the same start stay within 1 cm of Detour's for the
   first 10 s, and all of F3-097's tests pass unchanged.
3. Planning every 3rd step, 50 agents crossing the 4 m doorway from both sides all arrive within 30 s, none stuck for
   more than 3 s, in each of 20 layouts. No two come nearer to each other than 0.4 m between centres (0.43 m today).
4. Links, arriving, unreachable targets, doors that shut and tiles that go work at every setting from 1 to 4.
5. The neighbours' and avoidance's parts allocate nothing once warm.
6. The Android builds of the demos that use `ember-nav` pass; games that set nothing need no change.

## Tests
- `CrowdStepTest`: against Detour's own `Crowd`, which stays in the library and is used by the test only (2).
- `CrowdTurnsTest`: even turns as agents come and go, changing the setting while walking, planning at once after a way
  breaks, misuse; the doorway in 20 layouts at 3 (3).
- `CrowdLinksTest`, `CrowdReplanTest`, `CrowdVelocityModeTest`, `CrowdSystemTest`: run at 1 and at 3 (4).
- `CrowdAllocationTest`: the two parts (5). `CrowdSceneTest` and `CrowdWalkersTest` as they are.
- By hand on the phone: the Crowd scene at 1, 3 and 4, looked at for jerks and bodies in each other.

## Risks/open questions
1. **The limits may still be missed.** The estimate rests on one phone round and on the shares for 50 agents. That is
   why it is built and measured in parts.
2. **Detour's behaviour is easy to lose** in a rewrite: criterion 2 compares both step by step before turns come in.
3. **More code of our own** to keep, about 600 lines, in place of a library's.
4. **Question: what should a game get that sets nothing?** *Proposed:* every step, as today; the game chooses, and the
   guide says to take 3 on phones. The other way, 3 on every Android device by itself, would make a phone and a
   desktop play differently without anyone having asked for it.
5. **Question: is 33 ms later acceptable on phones?** *Proposed:* yes, 3; the demo is looked at with 1, 3 and 4 and
   the setting can be changed in one line.

## Implementation notes (2026-12-28)

### Measured
RMX3461, profile build, 2 minutes, the middle one of three rounds (lines in `F3-174-runs/`). ms; "99%" is what 99 of 100
steps stay under.

| | Before | (a) Own step, every step planned | (b) Every 3rd step | Limit |
|---|---|---|---|---|
| 24 agents, median | 2.78 | 1.61 | **1.11** | 1, **missed** |
| 24 agents, 99% | 6.98 | 2.91 | 2.00 | - |
| 50 agents, median | 4.88 | 2.92 | **1.92** | 2, met |
| 50 agents, 99% | 10.09 | 5.37 | **3.33** | 5, met |
| Frames over 20 ms, 24 / 50 agents | 3.86% / 3.28% | 0.67% / 3.18% | 0.54% / 1.28% | (2% in the demo's script) |

Desktop, every step planned: 50 agents 0.09 ms (0.20 before, same test and day), 24 agents 0.07 ms (0.12). Garbage of
50 agents: 13 MB a second (42 before).

**Why 24 agents miss 1 ms:** the third that plans is only part of the step; moving, holding on the mesh, pushing apart
and looking over the ways are done for everyone in every step. As the spec says, the task ends here. The times
of the single parts on the phone were not measured (see the deviations), so what is left is not split up further.

### How it was checked
- **Same walking:** `CrowdStepTest` runs 50 agents beside Detour's own `Crowd`: 0.00000 m apart after 10 s. The places of
  50 agents over 20 s, in four runs through the public API, were the same to the last bit before and after the change
  (a throw-away test, not kept; made before the last small savings, which `CrowdStepTest` covers).
- **Doorway, 20 layouts, every 1 / 3 / 4 steps:** the last one through after at most 19.3 / 20.4 / 19.8 s; nearest two
  0.46 / 0.48 / 0.45 m. In 100 layouts at 3 (tried once, not kept) two came as near as 0.35 m, at 1 as near as 0.39 m.
- **On the phone** the Crowd scene was looked at in pictures at 1, 3 and 4: nobody inside another. Pictures do not
  show jerks; that is left for the developer to judge.
- **`demo-tps`'s scripted game** (`DockTest`) failed once in the full run, three games lost in a row. Not from this change:
  of 24 games each, 16 were won with the old crowd and 14 with the new one. At that rate the test fails by chance about
  once in 20 runs.

### Found: "optimise by sight" and "over time" never did anything
recast4j 1.5.12 compares polygon numbers as objects (`==` on `Long`) where it joins the shortcut it found to the way,
so the shortcut is always thrown away. It did cost a ray for each agent in every step. Our step leaves both out and
walks the same. `CrowdAgent.optimiseBySight` and `optimiseOverTime` stay, so that prefabs still load; their Javadoc says
that they have no effect. Making them work would change how agents walk and is not part of this task.

### Deviations
1. **The limit for 24 agents is missed**, above.
2. **Criterion 3's "none stuck for more than 3 s" was stricter than the crowd is today:** planning every step, one stood
   4.5 s in the same 20 layouts. The test asks that nobody stands longer at 3 than at 1 (3.5 s against 4.5 s).
3. **The meter has no times of the single parts** (scope 5). They live in `ember.nav.internal`, which a demo may not use.
4. **No grid for the neighbours:** a plain look at all agents, kept in arrays. A crowd has at most about 100.
5. **All neighbours in range are kept**, as recast4j does, not 6; only avoiding looks at the nearest 6.
6. **An agent plans at once whenever it gets a new way**, not only when its way broke.
7. **Two late savings bring nothing one can measure:** each agent remembers its polygon, and pushing apart ends early.
   One round before them had 1.05 and 1.87 ms. They are kept, being small.
8. **`phone-budgets.sh`** takes `OUT`, `APK` and `PLAN_EVERY`.
