# F3-176 — Generated worlds without dropped frames

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers
- Phase: 11, part A
- Module / package: `kits/kit-gameplay` (`kit.procgen`), `demos/demo-world`, `games/ember-shooter`
- Depends on: F3-039 (streaming), F3-043 (risk 6, deferred since 2026-12-14), F3-152 (`saveLater`)
- Tasks: I3-1810

## Goal
Walking from room to room holds 60 frames a second on the reference phone. Three things in one frame break it (F3-043,
a debug build):

| What | On the phone | What there is by now |
|---|---|---|
| Generating a sector | 3 to 9 ms | nothing |
| Building a room | 3 to 8 ms, worst frame 23 ms | `StagedRoomBuilder` builds in steps; only `GroundBuilder` uses it |
| Saving | up to 30 ms | `SaveStore.saveLater` spreads it over frames; these two games do not call it |

## Scope
1. **Measure first:** three phone rounds of `demo-world`'s `--walk 15` with the profile build. The old numbers are
   from a debug build. A part already within the limits is not changed.
2. **`LevelRoomBuilder` builds in steps** (as a `StagedRoomBuilder`) with `LevelLoader.begin`, which loads a level
   part by part already. Rooms closest to the player first, as now.
3. **`SectorGenerator` in steps:** `begin(seed, sx, sz)` gives a job; each step does one phase or one try of the
   layout. `generate(...)` stays and runs all steps, so layouts and their hashes are the same.
4. **`WorldStreamer`** steps generation within `budgetMillis` too, and starts a sector earlier, when the player is one
   room from it, so that spreading never shows as a missing room.
5. **`demo-world` and `ember-shooter`** save with `saveLater`; the pause menu and suspend still write at once.

## Non-goals
A background thread: `CODING_GUIDELINES.md` allows none here, and steps should do. Quicker drawing in a room.
Streaming of `demo-ground` and `tumble-valley`, which build in steps already.

## User-facing behaviour
No jerks at doors and after fights. A room looks the same; its door opens only when it is complete, as today.

## API sketch
```java
SectorGenerator.Job job = generator.begin(worldSeed, sx, sz);
while (!job.step()) { }                       // one phase, or one try of the layout
SectorLayout layout = job.layout();           // the same as generate(worldSeed, sx, sz)
```
`StreamSettings` keeps its fields; `budgetMillis` now covers generation as well, said in its Javadoc.

## API review
- **Happy path:** unchanged; games that use `WorldStreamer` get it for nothing. **Names:** `begin` and `step` as in
  `LevelLoader`. **Units:** ms. **Per-frame calls:** `WorldStreamer.update`; it allocates only while it builds, as
  now.
- **Cost:** a step is meant to stay under 1 ms on the phone. **Internal state:** the layout is given only when done.
- **Misuse:** `layout()` before the end → `IllegalStateException` "the sector is not generated yet".

## Data model
Nothing saved changes. A seed gives the same world (hash test).

## Dependencies
None new.

## Lifecycle/resource ownership
A job holds no resources. A room dropped half built is cancelled and destroyed by the streamer, as staged rooms are.

## Error handling
As today: a layout that cannot be made throws `ProcgenException`, now from `step()`.

## Performance considerations
Phone, profile build, 15 rooms, middle of three rounds:

| | Limit |
|---|---|
| Streaming in any one frame (`Stats.worstMillis`) | 5 ms (one step may go over the 4 ms budget) |
| Frames over 20 ms on the walk | 2% |
| Frames over 33.4 ms | 0 after the first room |

## Worked example
`WorldScene` needs no new line except `saves.saveLater(slot, meta, data, null)` in place of `save`.

## Acceptance criteria
1. The limits, or the notes say what is left and why.
2. 1,000 sectors have the same hashes as before; rooms have the same entities in the same order.
3. `prime` still has everything there before the first frame.
4. A save asked for while another is being written is not lost, and leaving the app writes at once.

## Tests
`SectorGeneratorTest` (steps against all at once, 1,000 seeds), `LevelRoomBuilderTest` (staged against at once,
cancel), `WorldStreamerTest` (a step a frame, earlier start), the phone rounds.

## Risks and open questions
1. **One try of a layout may be a step that is too long.** Then it is split inside, which touches the generator's
   core.
2. **The phone may drop frames for other reasons** (drawing took 13.5 ms in a debug build). The notes keep them apart.
