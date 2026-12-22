# F3-106 — Asset browser and import

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-editor`, `tools/asset-tools`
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
