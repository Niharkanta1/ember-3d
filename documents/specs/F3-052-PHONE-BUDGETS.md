# F3-052 — Phone budgets

- Status: Outline (2026-12-15); expanded to template depth when I3-590 starts
- Phase: 4
- Module / package: `kit-gameplay` (`kit.procgen`: `WorldStreamer`, `LevelRoomBuilder`), `ember-core` (saves,
  possibly rendering), `games/ember-shooter`; an ADR if any work moves to a background thread
- Depends on: F3-043 (risk 6: the frame drops measured in `demo-world`), F3-039 (streaming), F3-040 (saves), F3-036
  (view culling), the slice's content (F3-048 to F3-051)
- Task: I3-590

## Goal
Make the slice hold its frame rate on the developer's phone: no frame over budget while walking, crossing sectors,
saving or fighting, measured on a release build.

## Proposed scope
- **Measure first, on a release build:** a profiling build type (not debuggable, with the overlay and the walk) so the
  numbers are not inflated by debugging; the slice's walk and a scripted fight on the phone and the emulator.
- **The known spikes** (F3-043 risk 6, debug build): sector generation 3–9 ms in one frame, a room build up to 7 ms
  with "at least one room a frame", a save up to 30 ms. Candidate fixes, chosen by the measurements:
  - spread a room's build over frames (its entities in batches within the budget) and drop the "at least one room"
    rule;
  - generate a sector ahead of need, in slices over frames, or on a background thread (pure Java, no GL; needs an ADR
    against `CODING_GUIDELINES.md`'s thread rule);
  - write saves off the frame: serialise on the frame (small), write the file on a background writer, or save at
    calmer moments.
- **Fill cost** (F3-036's finding: the phone is fill-bound at close views): shadow map size, outline cost, a render
  scale if needed (an engine change with its own spec section).
- **The slice's own cost:** the boss's patterns (projectiles), pickups, the HUD.
- **Recorded:** before and after numbers on the three devices, in the spec.

## Owns / uses
- **Owns:** the budgets' measurements and the fixes in streaming, saving and rendering.
- **Uses:** the overlay, the walk, the dev scripts.
- **Used by:** F3-053 (the slice within budget).

## Non-goals
- Lower-end phones than the developer's and the API 23 emulator.
- New quality tiers beyond what the settings expose (F3-051).

## Open questions
1. A profiling build type (`android` module: `profile`, debuggable false, overlay on) for measuring: proposed.
2. Background generation: worth an ADR, or does slicing over frames suffice? Decided by the release-build numbers.
3. The target: 60 fps with no frame over 33 ms while streaming (proposed), or 60 fps with no frame over 16.7 ms (vsync
   strict, likely needs the fill-cost work too)?
