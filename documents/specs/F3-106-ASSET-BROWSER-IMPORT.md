# F3-106 — Asset browser and import

- Status: Implemented 2026-12-22
- Phase: 7
- Module / package: `ember-editor`, `ember-devtools`, `tools/asset-tools`
- Depends on: F3-118
- Tasks: I3-1140
- Requirements: ED-060 to 063, 066, 067

## Goal
Find an asset by its look, use it by dragging, and bring in new ones, FBX included, without the command line.

## Scope
- **Browser:** folders on the left, thumbnails on the right, search by name and type, sizes to choose.
- **Thumbnails** of models, prefabs, textures, materials, maps and effects: 128 × 128, one made a frame, kept in
  `build/editor/thumbs/` by the file's hash.
- **Dragging:** into the view places an object on the surface under the pointer; onto a field sets it, if the type fits.
- **Import:** files dropped on the window, or *Import*. glTF, PNG, JPG, OGG and WAV are copied to the folder of their
  type, checked, and given an ID in the manifest.
- **FBX and OBJ** go through the user's Blender in the background: a script imports, puts scale, axes and pivots right,
  joins textures, and exports glTF. One file or a folder, with a list of what was made and what failed. Blender's path
  is found or asked for once.
- **Import report:** size in metres, triangles, materials, bones, clips, missing textures; a warning over the phone's
  limits.
- **Uses:** which maps, prefabs, materials and tile sets name an asset. Rename changes them all; delete shows them first
  and moves the file to the recycle bin.
- **Private assets:** a folder listed in `.gitignore` gets a mark, and a warning when a file inside git uses it.

## Non-goals
Editing models or pictures, asset stores, downloads.

## Design sketch
```java
final class AssetIndex { List<AssetInfo> find(String text, String type); List<Use> usesOf(String id); }
interface Importer { boolean accepts(String extension); ImportResult run(List<Path> files, ImportSettings settings); }
```
`tools/asset-tools` keeps the manifest and gains `importModels`, so the same import runs from Gradle.

## The Synty pack
`assests/prototype-synty`: the folder of FBX files is imported with its textures (`MaterialList_*.txt` names them) into
`demos/demo-editor/core/assets/synty/`, which git ignores (ADR3-014). Collision meshes (`FBX/Collision`) become the
pieces' colliders. Tasks before F3-117 import only the pieces they need.

## Errors
Blender missing: the reason and where to set its path; glTF import still works. A file that fails names the reason and
does not stop the others.

## Performance
1 000 assets: search within 50 ms; browsing at 60 frames a second while thumbnails are made; a model imported through
Blender in about 3 s, a folder in one Blender run.

## Acceptance criteria
1. A model found by its thumbnail is placed by one drag.
2. The pack's `SM_Buildings_Wall_*` pieces come in at the right size (a wall is 3 m high), standing on their base, with
   their texture.
3. A renamed prefab is renamed in every map that uses it, in one undo step.
4. Import puts IDs in the manifest that the asset tool agrees with.

## Tests
`AssetIndexTest`, `RenameUsesTest`, `ImportReportTest`, `ManifestAgreementTest`; the Blender script with a small FBX
made by Blender itself, skipped without Blender as the add-on's tests are.

## Risks and open questions
1. Is one Synty unit one metre? The files come in several scales; the first import measures it.
2. Which Blender is installed, and where? The developer is asked at the task's start.

## Implementation notes (2026-12-22)
**Delivered:** in `tools/asset-tools` `Importer`, `import_models.py` (runs in Blender), `GltfFile`, `ModelReport`,
`MaterialLists`, `BlenderFinder`, `PrivateFiles` and the Gradle task `importModels`. In `ember-editor` `AssetBrowser`,
`AssetIndex`, `AssetFiles` (rename, delete), `ImportPanel`, `Thumbnails` with `ThumbnailMaker` and `ThumbnailPainter`.
In `ember-devtools` `SurfacePick`, and dragging in `MapEditor` and the fields. Guide: `guide/editor/assets.md`.

**How it works**
- Thumbnails are drawn in plain Java on a thread of low priority, so the game's renderer is not used; one is uploaded a
  frame. The hash covers every file in the picture.
- A dragged asset stands on the nearest triangle under the pointer, not on a model's box.
- New assets reach the running game by hot reload. After a rename or delete the game is loaded again.
- Models are written as `.gltf` with one `textures/` folder for all, so a pack's models share its texture.
- Private files get `"optional": true` in the manifest: a checkout without them still starts.

**The questions:** 1. One unit of the pack's FBX files is one metre; its OBJ files are in centimetres. 2. Blender 5.3.1
from Steam, found through the registry.

**Checked**
- Criterion 1: `runChecks` imports a barrel and drags it into a map with the mouse, one step; `SurfacePickTest`. It also
  drags a model onto a field. 2: `SM_Buildings_Wall_1x3_01` is 1.00 x 3.00 x 0.10 m with its texture, also from
  Gradle. 3: `RenameUsesTest`, and `runChecks` renames a model and takes it back, file for file.
  4: `ImporterTest.theAssetToolFindsNothingMoreToDo`.
- The pack's whole FBX folder, outside the repository: 539 files, none failed, 34 s in one Blender run.
- 1 000 assets searched in 0.24 ms; 96 thumbnails in 2.6 s.

**Deviations**
- A rename is one step of its own, *Undo rename* in the browser, not Ctrl + Z. The game is loaded again, so open tabs
  are read anew and lose their steps. It lasts until the editor closes.
- Names in Java code and Blender files are listed, not changed. A game whose code uses the old name may not run.
- Delete has no undo but the recycle bin.
- Dragging into the scene works in maps only. Models made in code have no picture.
- `ManifestAgreementTest` is a test in `ImporterTest`.
- The pack is not in `demos/demo-editor` yet; that demo comes with F3-117. Its folders are in `.gitignore`.
- The first import into a game may rewrite its whole manifest in the asset tool's spacing, as `assetManifest` always
  did.
- Also fixed: a project opened with the editor on could open the editor again after it was closed.

**Not checked:** by hand: the file window, dropping files from Explorer, the recycle bin. The frame rate while
thumbnails are made was not measured apart; the longest frame, 80 ms, includes opening the map.
