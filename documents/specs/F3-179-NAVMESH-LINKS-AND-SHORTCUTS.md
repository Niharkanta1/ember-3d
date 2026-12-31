# F3-179 — Navmeshes: links found, ground reopened, shortcuts that work

- Status: I3-1840 implemented 2026-12-29, I3-1841 2027-01-01; not reviewed by the developer yet (spec approved
  2026-12-28)
- Phase: 11, part A
- Module / package: `ember-nav`, `kits/kit-nav`, `demos/demo-navmesh`, `ember-editor` (one switch)
- Depends on: F3-095 to F3-100, F3-174
- Tasks: I3-1840 (links), I3-1841 (ground and shortcuts)

## Goal
Three open ends of guide chapter 06:
1. Every jump and drop is set by hand, and generated ground has none.
2. A prop that is broken or pushed away on generated ground stays closed until its tile is built again.
3. `optimiseBySight` and `optimiseOverTime` do nothing, because of a fault in recast4j 1.5.12 (F3-174).

## Scope
1. **Links found while a tile is built** (`NavMeshSettings.links`): from each open edge of the mesh the builder looks
   outward for walkable ground lower down (a drop) or across a gap (a jump), checks that an agent's body fits along
   the arc, and adds a link. Links closer than 2 m to another of the same edge are left out, and those a short walk
   replaces.
2. **Off by default.** Level words and `addLink` go on working and win over found ones.
3. **Drawn** in the navmesh view in a colour of their own; a switch in the editor's navigation panel, with its page
   `guide/editor/navigation.md`.
4. **Generated ground:** `GroundNavSource` hears when a prop is destroyed or has moved more than 0.5 m, and lets the
   tiles under it be built again, at most one tile every 0.5 s for each place.
5. **Shortcuts:** `StepPaths` compares polygon numbers by value, so what is found is used. Agents look only in steps
   in which they plan.

## Non-goals
Ladders and doors found by themselves, climbing up, jumps over moving things, links on the grid (F3-086 has its own).

## User-facing behaviour
Hunters jump off walls and over ditches without a designer's help. A smashed fence opens the way. Agents walk
straighter in open places.

## API sketch
```java
NavMeshSettings settings = new NavMeshSettings();
settings.links = new NavLinkRules();        // null, the default: none are looked for
settings.links.maxDrop = 3f;                // metres down; one way
settings.links.maxJump = 2.5f;              // metres across, both ways if the heights allow it
settings.links.maxRise = 0.8f;              // metres up at the far side of a jump
```
Found links have the kinds `DROP` and `JUMP` and the user ID `NavLinkRules.FOUND`.

## API review
- **Happy path:** one line. **Units:** metres. **Per-frame calls:** none; it runs where tiles are built, on the nav
  worker.
- **Cost:** building takes longer (Javadoc, with the measured share). **Internal state:** settings are copied by the
  builder, as today.
- **Misuse:** a drop below `agentClimb` → `IllegalArgumentException`: "that is a step, not a drop".

## Data model
The settings' hash takes the rules in only if they are set, so baked meshes stay valid. Found links are saved with
their tile like others; the file's version does not change.

## Dependencies
None new. recast4j has a jump link builder of its own in `recast-extras`; it is **not** used, since it would be a new
dependency for about 300 lines.

## Lifecycle/resource ownership, error handling
As in F3-095 and F3-098. More than 256 links in a tile: the shortest stay, one line in the log.

## Performance considerations
A tile of 32 m builds at most 25% longer with links (67 ms on the phone today, on the worker). Shortcuts: a step of 50
agents on the phone stays under F3-174's 2 ms with `setPlanEvery(3)` **or shortcuts stay off by default.**

## Worked example
`demo-navmesh`, *Ground*: `settings.links = new NavLinkRules()`; the navmesh hunters then jump up and down the banks
that only the grid's hunters can take today.

## Acceptance criteria
1. In the Tower without its hand-made drops and jumps, all of them are found, and none leads through a wall or a
   railing.
2. In 100 generated areas every found link can be taken by `kit-nav`'s walker with a `Jump` that reaches.
3. A broken crate opens its way within 1 s; a crate rolling down a slope does not build more than 2 tiles a second.
4. With shortcuts 50 agents in an open field with crates arrive no later, and walk at least 3% less, than without.
5. With `links` null every mesh is the same to the byte.

## Tests
`NavLinkFinderTest` (drop, jump, railing, low ceiling, tile edges, too many), `GroundNavSourceTest` (props),
`CrowdStepTest` and `CrowdTurnsTest` with shortcuts, the budget runs.

## Risks and open questions
1. **Bad links look silly**, more than missing ones do. Hence off by default, and drawn.
2. **Question: shall working shortcuts be on for every agent?** The flags are true in prefabs today without effect, so
   mending them changes how every crowd walks. *Proposed:* mend them and set both to false by default; the demo shows
   them on. Scenes of yours would then walk exactly as now.

## Implementation notes: I3-1840 (2026-12-29)
`LinkFinder` (`ember.nav.internal`) looks while `TileBuild` builds; `NavLinkRules` holds the rules. With `links` null the
code before F3-179 runs as it was.

**How it looks.** The ground is sampled as far as a link reaches past the tile, the mesh made from the middle of it:
so links cross tile borders, and only the cheap stages take in more cells. From a point for each metre of open edge it
goes outward by half cells to the first ground within the rules where the body fits.

| Criterion | Result |
|---|---|
| 1. Tower | Its one hand-made drop is found once that is taken out, and one off the high ledge; 47 links, none through a wall or railing. The Tower has no hand-made jumps, and its ladder is not looked for (non-goal) |
| 2. 100 generated areas | 102 areas: all 2,095 links taken by a walker that jumps 2.4 m high at 5 m/s. With the demo's rules and its hunters as they are: 34 areas, all 460 |
| 5. `links` null | Same code path, same settings hash; the baked Tower is still read as its level's |
| A tile at most 25% longer | Desktop 10.3 to 12.8 ms, 24%. Phone 47 to 57 ms, 22% in the median of 44 tiles and 14% over all of them |

Criteria 3 and 4 belong to I3-1841.

**What the 100 areas taught:** 16 of 2,141 links failed at first. Most led over a ditch the walker fell into; a drop is
now taken only where the ground under it goes nowhere up again, at the body's sides too. Drops also end up to a body's
half width further out than they must, so that who lands short is on the mesh.

**Decided here, not in the spec:**
- `maxJump` is the gap from rim to rim. The leap itself is two agent radii and two cells longer, about 1.4 m at the
  usual settings.
- What is no higher than `maxRise` either way is a `JUMP` both ways; what is deeper is a `DROP`.
- "A short walk" is one of up to twice the link's length and a metre.
- A drop may lead as far outward as `maxJump`, at least 1 m.
- `FOUND` is `Integer.MIN_VALUE`. `tileMargin()` grows with links, so tiles need more input around them.
- `nav/bake.json` takes `"links": true` or an object with the three numbers; the editor writes it.
- `NavMeshDrawing.drawFoundLinks` is new, for the editor, which draws the map's own links itself.

**Deviations:** the test of criterion 2 closes water from 0.6 m (`wadingDepth`): the characters stop at 0.9 m,
which ground of the usual 0.9 m can pass at a corner. That was so before links. The demo's rules are `maxJump` 1 m and
`maxRise` 1 m, since its hunters jump 1.4 m high at 4 m/s.

**Open:**
- With links on, single cells of the mesh may differ from the one without, by rounding.
- A link to a small island in the next tile, which that tile leaves out, is drawn but leads nowhere.
- The editor's switch is tested through its files and by compiling, not by clicking.
- The Ground scene ran on the phone for 30 s: 2.5% of frames over 20 ms, within the 1.7 to 3.7% of before. How the
  jumps look is the developer's to judge.

## Implementation notes: I3-1841 (2027-01-01)
**Ground.** `GroundNavSource.watchProps(world)` and `update(dt)` each frame. `GroundBuilder.madeOf(area)` is new: the
props and place objects with their entities. Each prop is looked at every 0.2 s (`WatchedProps`, `kit.nav`).

**Shortcuts.** `CrowdStep` has Detour's two searches with a merge of its own; the fault was in recast4j's
`PathCorridor`, not in `StepPaths` as the scope says. A straight line over dearer ground (water) than the way has is not
taken; Detour does take it. Both switches are false by default; the demo's agents have them on.

| Criterion | Result |
|---|---|
| 3. A broken crate opens within 1 s | Yes, tile built included. With Tumble Valley's own ground: all 98 breakable props checked, 79 scattered and 19 of places |
| 3. A rolling crate: at most 2 tiles a second | Yes, also over the corner of four tiles |
| 4. 3% fewer metres in an open field | **Missed: 0.1 to 0.5%.** The ways found at first are within 2% of the shortest, so there is no 3% to save. Nobody arrives later |
| 50 agents on the phone under 2 ms, `setPlanEvery(3)` | Two runs each: 1.90 and 1.98 ms with shortcuts, 1.80 and 1.82 ms without. **Only just** |

**Where shortcuts do pay:** when a way opens after the agent has set out. With a door that opens a second later, an agent
walks 28 m instead of 64 with `optimiseOverTime`; `optimiseBySight` alone does not find it.

**Decided here:** the limit of one tile in 0.5 s holds for each tile, and for all moving props together. What breaks is
not held up by what moves. A pushed prop is closed where it lies.

**Open:**
- Felled trees do not open the ground; the spec speaks of props.
- The Ground scene had 4.9% of frames over 20 ms in an 18 s run (2.5% on 2026-12-29). The Crowd without shortcuts gave
  3.3 and 6.0% in the same hour, so the phone itself varied; not looked into further.
- No prop of `demo-navmesh` breaks, so opening the ground was not watched in a running game.
