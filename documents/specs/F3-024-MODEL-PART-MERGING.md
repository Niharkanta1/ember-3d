# F3-024 — Model part merging at load time

- Status: Implemented (I3-305, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core` (`dev.ember3d.assets.internal`; no public API)
- Depends on: F3-010 (models), F3-015 (outlines), F3-018 (instancing), F3-021 (level nodes); spike S3-07
- Tasks: I3-305

## Goal
Spike S3-07 found that an artist's character is often split into several mesh parts with one material: the KayKit
dummy has 8. Every part is drawn three times (colour, outline, shadow), so 60 dummies cost about 900 draw calls and
the phone drops to 34 fps. Merging the parts that can be drawn together into one mesh when the model loads makes the
dummy one part (3 draws) with no change to how it looks or animates.

## Scope
- **When:** every glTF model (`.gltf`, `.glb`) loaded through the asset manager, right after gdx-gltf builds it, on
  the render thread (`ModelLoading.loadSync`). Reloads merge again. The empty fallback model is not touched.
- **Groups.** Parts are merged when they share all of:
  1. the same `Material` object (gdx-gltf creates one per glTF material);
  2. triangles (`GL_TRIANGLES`);
  3. the same vertex layout (`VertexAttributes.equals`);
  4. no morph targets (`NodePartPlus.morphTargets == null`);
  5. **either** the same skin (same joint nodes in the same order and equal inverse bind matrices), **or**, for parts
     without a skin, the same node.
- **Rigid parts attached to joints become skinned.** A part without a skin whose node sits under a joint of a skin
  (the nearest joint ancestor, or the node itself) joins that skin's group when:
  - no node from that joint (exclusive) down to the part's node (inclusive) is the target of an animation;
  - its vertex layout is the group's layout without the bone weights (the same attributes by usage, unit, type and
    size);
  - it passes rules 1, 2 and 4.

  Its vertices are moved into the skin's bind space (`inverse(inverseBind[joint]) × path from the joint to the node`;
  positions, normals with the normal matrix, tangents' xyz) and get joint `joint` with weight 1 in the first bone
  weight and 0 in the others. The skin then moves it exactly as the joint moved the node. (KayKit's helmet and back
  target are such parts.)
- **The merged part** takes the place of the group's first part (depth-first node order, parts in order): a new
  `Mesh` (static, 16-bit indices) and a new `MeshPart` named after the first part; the other parts are removed from
  their nodes. Nodes and their animations stay; a node may be left without parts.
- **Limits:** a group stops growing at 65 535 vertices (16-bit indices); the rest starts a new group. Parts that
  share their mesh with another part (gdx-gltf reuses meshes) are copied, not moved, so nothing else changes.
- **Opting out:** a node whose glTF `extras` has `"keepParts": true` (a Blender custom property) keeps its own parts
  and is never merged, nor are the nodes below it. Use it when a game shows or hides one piece (a helmet) per entity.
- **Bookkeeping:** the asset's mesh list and each scene model's `meshes`, `meshParts` and `materials` lists are
  rebuilt from the nodes; meshes no part uses any more are disposed.
- **Log:** one info line per model that changed: `Merged model parts in characters/Dummy.glb: 8 parts -> 1`.

## Non-goals
- Merging across materials (texture atlases), across different nodes without a skin (that is static batching,
  Phase 10), or across models.
- Dropping unused joints or vertices, quantizing, or any other mesh optimisation.
- 32-bit indices: groups are split at 65 535 vertices instead.
- A public switch: merging is always on, and `keepParts` is the only opt-out.

## User-facing behaviour
Nothing changes on screen. The debug overlay's render calls drop: in spike S3-07, the 60 dummies with outlines go from
about 1 020 calls to about 300. Code that hides one part of a model by its node or part must mark that node
`keepParts`.

## API sketch
No public API. Internal, in `dev.ember3d.assets.internal`:

```java
/** Merges the parts of a loaded glTF model that can be drawn together (F3-024). Render thread. */
final class ModelPartMerger {
    /** Merges in place; returns how many parts were removed (0 when nothing changed). */
    static int merge(SceneAsset asset, String fileName);
}
```

`ModelLoading`'s loaders call `ModelPartMerger.merge` after `keepMaterials` (the glTF description is still there for
`keepParts`).

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing to call; models load merged.
- **Names:** part, mesh, skin, joint: glTF's and libGDX's words. `keepParts` reads as what it does.
- **Units and conventions:** none new.
- **Per-frame calls:** none; the cost is at load time.
- **Cost:** linear in vertices and indices of merged parts; the dummy (a few thousand vertices) merges in well under a
  millisecond on desktop.
- **Internal state:** gdx-gltf types stay in `assets.internal`.
- **Misuse:** nothing to misuse; a model that cannot be merged loads as before.

## Data model
- Node `extras.keepParts` (boolean, default false).
- The merged vertex layout is the group's own; bone weights are libGDX's `BoneWeight` attributes (joint index, weight).

## Dependencies
- libGDX (`Mesh`, `MeshPart`, `NodePart`, `Node`, `Animation`) and gdx-gltf (`SceneAsset`, `SceneModel`,
  `NodePartPlus`). No new libraries.

## Lifecycle/resource ownership
- New meshes are added to the asset's mesh list, so the asset disposes them as before. Replaced meshes no part uses
  are disposed during the merge.
- Meshes are static and keep their vertex data, so they survive a GL context loss like gdx-gltf's own meshes.

## Error handling
- Merging is an optimisation: if anything unexpected happens (an exception while reading a mesh), the model is left
  unchanged for that group and a warning is logged with the file name. The model always loads.

## Performance considerations
- Load: one pass over the merged vertices and indices; memory for the new meshes replaces the old.
- Frame: fewer draw calls (the point); the merged mesh draws the same triangles.
- Skinned meshes keep their bone count (the skin's joints), so the 48-bone cap (`WorldPass.MAX_BONES`) is unchanged.

## Worked example
The KayKit dummy (`Dummy.glb`): one material, one skin of 41 joints.
- `ArmLeft`, `ArmRight`, `Body`, `Head`, `LegLeft`, `LegRight` are skinned with skin 0: one group.
- `Dummy_Helmet` and `Dummy_TargetOnHisBack` are rigid nodes under joints, not animated: converted and added.
- Result: one part with the dummy's material and skin 0; 8 parts → 1.

## Acceptance criteria
1. Two skinned parts with the same material and skin become one part whose mesh has both parts' vertices and
   triangles; the bones are the skin's.
2. Parts with different materials, different skins, or (without a skin) different nodes are not merged.
3. A rigid part under a joint is converted: its merged vertices, skinned with the bind pose, land where the rigid
   part was drawn; its bone weight is (joint, 1).
4. A rigid part under a joint is not converted when a node on its path to the joint is animated.
5. `keepParts` on a node keeps that node's parts and those below it unmerged.
6. A group over 65 535 vertices is split.
7. The asset's mesh lists contain exactly the meshes the parts use; replaced meshes are disposed.
8. The KayKit dummy loads as one part, and spike S3-07's render calls drop accordingly on desktop and the phone.
9. Existing model, level, picking, outline and instancing tests pass unchanged.

## Tests
- `ModelPartMergerTest` (headless; models built in code with meshes, nodes, skins): criteria 1-7.
- A test that loads the KayKit dummy from `demos/spike-s3-07`'s assets is not possible in `ember-core`'s tests;
  criterion 8 is checked by running the spike on desktop and the phone, with the numbers in the implementation notes.
- The full build: criterion 9.

## Risks/open questions
1. Proposed: merging is always on with a per-node opt-out, not a per-asset switch in the manifest. Taken as proposed.
2. Proposed: rigid parts under a joint are converted only when nothing on their path is animated. A part whose own
   node is animated (a spinning propeller) stays separate. Taken as proposed.
3. Risk: a game that changed one part's material at run time through libGDX types would now change the whole merged
   part. Ember's API (`Model.material`) already applies to the whole model, so nothing in the engine does this.

## Implementation notes (2026-12-06, I3-305)
- **Code:** `assets.internal.ModelPartMerger`, called from both glTF loaders in `ModelLoading` before the glTF
  description is trimmed. `ModelPartMergerTest` (7 tests) covers criteria 1-7.
- **Measured with spike S3-07** (60 dummies with outlines, 300 projectiles, 100 decals). The log reads
  `Merged model parts in models/dummy.glb: 8 parts -> 1`.

  | Where | Render calls before | after | Frame before | after |
  |---|---|---|---|---|
  | Desktop, RTX 4070, vsync 180 Hz | 1020 | 166 | 5.55 ms (engine 3.2 ms) | 5.55 ms (engine 0.69 ms) |
  | Developer's phone (RMX3461), 2340 x 1080 | 1020 | 166 | 29.2 ms (34 fps) | 16.7 ms (60 fps, vsync; engine 14.7 ms) |

  Screenshots: `F3-024-desktop.png`, `F3-024-phone.png`. The helmet and the back target follow the body as before.
  166 calls is fewer than the 300 the spec expected: the merged dummy is 3 draws (colour, outline, shadow) instead
  of 24.
- **Deviations:** the log line uses `->` rather than an arrow character (the Windows console printed it as `?`).
  The API 23 emulator was not re-measured.
