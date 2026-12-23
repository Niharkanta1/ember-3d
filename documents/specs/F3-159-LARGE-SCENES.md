# F3-159 — Large scenes: simpler models far away, and nothing drawn behind walls

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `ember.render`, `ember.scene3d`, `tools/asset-tools`
- Depends on: F3-036 (culling), F3-143 (detail levels), F3-157
- Tasks: I3-1660

## Goal
A level with 3000 objects and 5 million triangles draws only what counts for the picture.

## Scope
- **`DetailLevels` for every model,** not only instanced ones, skinned ones included, with a soft change (dithered over
  0.2 s) instead of a jump.
- **Simpler models by script:** `gradlew makeDetail` has Blender write `-middle` and `-far` beside a model and enters
  them in the manifest. The editor calls it from the asset browser.
- **Things behind walls:** occlusion queries of GL 3.3 on boxes, asked in one frame and read in a later one, for objects
  and whole rooms. What comes into view is drawn at once, never a frame late.
- **Static batching:** objects of a map that never move and share a material become one mesh per cell of 16 m when the
  map is loaded. Picking and the editor still see single objects.
- The debug overlay counts drawn, hidden and batched; editor page `guide/editor/prefabs.md`.

## Non-goals
Streaming of terrain or textures, portals drawn by hand, meshlets.

## API sketch
```java
// DetailLevels, new
public float blend = 0.2f;                               // seconds; 0 jumps
// Model, new
public boolean fixed;                                    // never moves: may be batched; the editor sets it for a map
// GraphicsSettings, new
public float detail = 1f;                                // multiplies the sizes at which levels change
public boolean occlusionQueries = true;
```

## Performance
The test level: CPU of the world pass at most 2.5 ms, and at most 400 draw calls, against about 3000 without. Batching
adds at most 300 ms to loading.

## Acceptance criteria
1. A camera run through the test level gives the same pictures with and without occlusion queries, except for shadows
   that nobody can see.
2. No thing pops in when one looks round a corner quickly.
3. A change of level is not noticed at 10 m at normal size; judged on a film by the developer.
4. Batched objects are hit, picked and taken apart in the editor as before.
5. Moving a `fixed` object in a running game warns once and takes it out of its batch.

## Tests
`BatchTest` (4, 5), `DetailChoiceTest`, a run that compares pictures (1, 2), a timed run.

## Risks and questions
- Queries can cost more than they save in open country. **Proposed default:** they switch themselves off while less
  than a tenth is hidden.
- `LOW_POLY` gets levels and batching too, but no queries on phones.
