# F3-159 — Large scenes: simpler models far away, and nothing drawn behind walls

- Status: Implemented 2026-12-25, approved by the developer 2026-12-23 with the proposed defaults; the result is not
  reviewed by the developer yet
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

## Implementation notes (I3-1660, 2026-12-25)
**Made.** In `ember.render.internal`: `DetailFades` and `DetailPose` (levels, their passing and their pose),
`HiddenThings` (what is asked of the graphics card), `FixedBatches` (joined models), the shader part
`detail_fade.glsl`. `EngineConfig.drawIfSeen` is how the desktop gives the engine `glBeginConditionalRender`, which
libGDX does not have. In `tools/asset-tools` `DetailMaker`, `make_detail.py` and the task `makeDetail`; in `ember-editor`
`DetailPanel`, opened from the asset browser. The debug overlay counts *hidden* and *joined*.

**Deviations**
1. Hidden things are still sent to the graphics card, under the condition that their box was seen in the same frame. So
   nothing can come late (criterion 2), but the number of draw calls stays; only the graphics card saves work.
2. There are no rooms by name. Hidden things within 16 m are asked about with one box, until it is seen; then each by
   itself for 30 frames.
3. A simpler model of an animated entity takes the pose of the whole one, node by node, so it needs no clips.
4. The shadow of a model that is not instanced is that of the level that is drawn.
5. `detail` makes models count as that much larger: with 2 they change at half the size.
6. Not joined: models with `DetailLevels`, `MaterialParams`, `Outline`, a tint or an animation, instanced ones, and
   materials that move vertices, blend or read the depth. On `LOW_POLY` a joined mesh gets its lamps as a whole.
7. A joined model that moves is cut out of its mesh and stays out until the scene is left.
8. The editor joins nothing while it edits (`Renderer.setJoinFixed`), and sets `Model.fixed` on models placed straight in
   a map of a `SEMIREALISTIC` game, not on prefabs, which may move.

**Checked** (`gradlew :demos:demo-shaders:desktop:runLargeChecks`; also with `-Psize=LOW_POLY`; all passed)
| Criterion | Result |
|---|---|
| 1, 2 | 150 pictures of a walk with quick turns, round corners and through a leap, with 1 and 4 samples: none differs whether hidden things are left out or drawn at the same point of the frame. Up to 393 of 3000 hidden. Against pictures without any question, at most 4 of 921,600 points differ, where edges of two walls meet and the one drawn first wins. With a wrong query on purpose 32 pictures differed, so the check finds faults |
| 3 | No hole in any picture while a level passes into the next, single and instanced; an animated model and its simpler one in the same pose. A film of 8 s for the developer to judge, five urns that change at 10 to 11 m: `-Psize=film` writes its pictures. **Not judged yet** |
| 4 | `BatchTest`: members stay entities of their own. The editor joins nothing |
| 5 | `BatchTest`: warned once and taken out; the picture check moves some and finds them where they are |

`DetailChoiceTest`, `DetailMakerTest` (with Blender) and the editor's part `detail` check the rest.
The nine pictures of `demo-shaders` on `LOW_POLY` are the same files, byte by byte. The checks for lights, shadows, HDR,
surroundings, fog, occlusion and the lens and the editor's part `environment` passed. Full build with the Android apps
and the check for old Android versions: 3,407 tests, none failed, 6 skipped. In the run before, a time limit in
`ember-nav` failed under load; it passed alone. The long run of all editor checks was not done.

**Time** (`-Psize=2560x1440`, RTX 4070, 3000 things of which 600 are urns, 5 million triangles, median)
| What | Processor | Graphics card | Draw calls |
|---|---|---|---|
| Nothing of it | 6.8 ms | 6.9 ms | 1887 |
| Walls | 7.6 ms | 7.8 ms | 1887 |
| Joined | 2.1 ms | 3.5 ms | 478 |
| Joined, levels | 2.3 ms | 2.9 ms | 577 |
| Joined, levels, walls | 2.3 ms | 3.1 ms | 577 |
| The same, five of six urns instanced | 1.3 ms | 2.3 ms | 190 |

Joining takes 14 to 69 ms (budget 300). The processor stays below 2.5 ms. **400 draw calls are kept only when things of
which there are many are instanced;** the guide says so.

**Open**
- In this level the questions about walls cost 0.2 ms more than they save, since its things are cheap to draw. They pay
  where what is hidden is expensive. `demo-tps` (I3-1710) will show whether they should be on from the start.
- Not measured on a phone; there `fixed` models are joined too, and nothing is asked about walls.
