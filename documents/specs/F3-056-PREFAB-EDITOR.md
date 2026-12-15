# F3-056 — The prefab editor

- Status: Implemented 2026-12-15 (approved by the developer the same day, with both suggestions of risk 4)
- Phase: 4b (ADR3-013)
- Module / package: `ember-devtools` (`devtools.internal.editor`); additions to `ember-core` (`ember.data`,
  `ember.assets.internal`, `ember.app`)
- Depends on: ADR3-013, F3-055 (editor base), F3-003 (prefabs, component schema), F3-006 (hot reload),
  F3-023 (colliders)
- Task: I3-620

## Goal
Make and change prefabs in the editor and save them: new or open, add and remove components, change every field with
undo, pick assets from a list, see the real model and collider, save to the game's `prefabs/` folder and manifest, and
use the result in the waiting game without a restart.

## Scope
- **Open** a prefab from the Open panel, as today. Its components can now be changed.
- **New prefab** (Open panel): a name, and either empty or a copy of the open prefab. Nothing is written until Save.
- **Components panel,** in place of the read-only inspector while a prefab is open:
  - every component of the prefab with every field data can set, with an editor for its kind;
  - a field that is in the file is shown bright, a field at its default greyed; right click: "Reset to default";
  - "Add component" with a filter, listing the registered components the prefab does not have; a cross on each
    component removes it;
  - `MaterialParams` shows its keys, with add and remove, because any key is allowed there.
- **Asset fields:** a button next to a text field opens a filtered list of the manifest's IDs. The list starts with the
  kind that fits (models for `Model.asset`, sounds for a name with "sound", prefabs for "prefab" or "projectile") and
  can show all. `Animator.clip` lists the clips of the prefab's model. Any text can still be typed.
- **Preview:** the prefab at the origin, made by the game's own prefab code from what is being edited, so it shows what
  a spawn would give. Its collider is drawn at its bottom and top height; C switches that.
- **Handles:** rotate and scale change the prefab's `Transform`. Move is off, because a prefab has no position.
- **Undo and redo** for every change above. One drag of a number, or one typed value, is one step.
- **Save** (Ctrl + S or the toolbar): writes the prefab file, and for a new prefab a manifest entry. Leaving or opening
  something else with unsaved changes asks: Save, Lose them, Keep editing.
- **Use it at once:** the waiting game spawns the saved version from then on. A new prefab also becomes available while
  the game runs, for which hot reload learns new manifest entries.

## Non-goals
- Prefabs made of several objects, or prefabs inside prefabs. The format has one entity per prefab (F3-003); changing
  that needs an ADR. Objects are put together in maps (F3-058).
- Renaming or deleting a prefab: other files name its ID, and nothing checks those references yet.
- Playing animations, particles or behaviour in the preview. The editor's world stays still (F3-055).
- Changing entities that the game has already spawned. They keep their values.
- Editing models, materials, sounds or the game's other JSON files. Saving rooms and levels (F3-057 to F3-059).
- Removing or changing manifest entries while the game runs; that still needs a restart.

## User-facing behaviour
1. In an Ember Shooter run, press F2 and open `prefab.crate`. The crate appears with its collider.
2. New prefab: name `crate-heavy`, "Copy of prefab.crate". The panel shows the ID `prefab.crate-heavy`.
3. Set `Health.max` to 8, pick `model.block` for `Model.asset`, press R and scale it up. Ctrl + Z works at each step.
4. Ctrl + S. The toolbar says "Saved prefabs/crate-heavy.json". The manifest has one new line.
5. Name `prefab.crate-heavy` in a data file or spawn it from code; no restart is needed for the prefab itself.

## API sketch
Games call nothing new. The additions to `ember-core` are small and additive:

```java
// PrefabLibrary
/** The version prefab files should have now. */
public int version();

/** A copy of a prefab's data, migrated to the current version, for tools. Works for a prefab with invalid fields too. */
public JsonValue data(String prefab);

/**
 * Spawns from data that is not an asset (yet), with the checks, messages and steps of spawn. Not cached.
 * @param name used in messages
 * @throws PrefabException if the data is invalid (no entity is created)
 */
public int spawnData(World world, String name, JsonValue data, float x, float y, float z);
```

```java
// GdxAssets (internal)
/**
 * Hot reload: takes over entries that only the newer manifest has, and loads those whose group is loaded. Entries that
 * changed or are gone stay as they were. Returns the new entries that were added.
 */
List<AssetManifest.Entry> addEntries(AssetManifest newer, Consumer<AssetReloadFailed> failures);
```

In `devtools.internal.editor`, all internal:

```java
/** The open prefab as JSON: the one truth the panel, the preview and Save use. No ImGui, GL or files. */
final class PrefabDocument {
    JsonValue json();                                    // what the preview is spawned from
    JsonValue value(String component, String field);     // null when the file does not set it
    Edit set(String component, String field, JsonValue value);   // the default removes the key
    Edit reset(String component, String field);
    Edit add(String component);
    Edit remove(String component);
    String text();                                       // what Save writes
}

/** Components, fields, kinds, defaults and enum values, read once from ComponentSchema.json(registry). */
final class Schema { ... }

/** Writes a prefab and, for a new one, its manifest line. Plain java.nio, tested on a temporary folder. */
final class PrefabFiles {
    void save(Path assetsDir, String path, String text);
    void addToManifest(Path assetsDir, String id, String path);
}

// EditHistory
void markSaved();
boolean unsaved();        // replaces changesSinceOpen() == 0; undoing past a save counts as unsaved
```

**Why edit the JSON and not the component:** a component read back loses what the inspector cannot show (a list of
numbers such as `Collider.points`, a map of strings) and cannot tell "set to 1" from "left at 1". Edits change only
the touched keys, and the preview is spawned again from the same JSON that Save writes.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** open, change, Ctrl + S. No set-up in the game.
- **Names:** `data` and `spawnData` beside `spawn`; `version` beside `setVersion`.
- **Units and conventions:** as in prefab files: metres, degrees as `[yaw, pitch, roll]`, colours as `#RRGGBBAA`.
- **Per-frame calls:** none added to a running game. The panel runs only while the editor is open; the preview is
  spawned again only when the JSON changes.
- **Misuse:** `spawnData` with invalid data throws `PrefabException` with every problem; null arguments throw, naming
  the argument.

## Data model
- **Prefab file:** the format of F3-003, unchanged. `version` is the game's current prefab version. Keys keep their
  order and new ones go last. A value set back to its default is removed; a default value that was already written in
  the file stays until it is touched. `Transform.position` is never written.
- **Layout of the file:** one component per line when it fits in 120 characters, otherwise its fields are wrapped, as
  in Ember Shooter's files. The first save of a file laid out differently reflows it. Line endings are kept.
- **Numbers** are written as the shortest text that reads back as the same float (`0.53`, not `0.5299999713897705`).
- **File name and ID:** `prefabs/<name>.json`. The ID is `prefab.<name>`, or only `<name>` when the manifest's prefabs
  have no such prefix (the asset tool's convention). Letters, digits, `-`, `_` and `.` are allowed; an ID or a file
  that exists is refused.
- **Manifest entry:** type `prefab`, group `global`, added as one line after the last entry. The rest of the file keeps
  its text.

## Dependencies
None new, no download.

## Lifecycle/resource ownership
- `PrefabDocument` lives while the prefab is open. The preview entity belongs to the editor's world and is replaced
  after each change; the selection follows it.
- Assets added by hot reload belong to their group like the others, and are released with it.

## Error handling
- **A change that makes the prefab invalid:** the panel lists the problems, the last good preview stays, and Save is
  off until it is fixed or undone. The field editors should not allow such values; typed colours and rectangles can.
- **A prefab file that is already invalid** opens with its problems listed and can be repaired. JSON that cannot be
  read at all never loads, as today.
- **An ID that is not in the manifest, or not loaded:** a yellow note at the field. It is not an error, because the
  game may load it later. A missing model is not drawn (and logged), as in the game.
- **The file changed on disk since it was opened:** Save asks "Overwrite it?". The editor's own save does not show as a
  change on disk.
- **Saving fails** (read-only file, no folder): the message is shown, and the changes stay unsaved and undoable.
- **No assets folder** (`EngineConfig.assetsDir` is not set): prefabs can be changed and looked at; Save is greyed out
  with the reason.
- **Manifest:** before writing, the new text is read back and must be the old entries plus one; otherwise nothing is
  written. When the prefab is written but the manifest is not, the message says so, and Save tries again.
- **Hot reload of the manifest:** an invalid one is logged and the old one stays. Changed or removed entries log the
  "restart the game" message of today.

## Performance considerations
- Desktop dev builds only. Spawning the preview again should take under 2 ms for Ember Shooter's `prefab.player`
  (18 components, the most of any prefab today), so dragging a number stays smooth.
- `addEntries` loads new assets in one frame, as hot reload does.

## Worked example
```java
PrefabDocument crate = new PrefabDocument("prefab.crate-heavy", prefabs.data("prefab.crate"), schema);
history.run(crate.set("Health", "max", new JsonValue(8)));
int preview = prefabs.spawnData(world, "prefab.crate-heavy", crate.json(), 0f, 0f, 0f);
assertThat(world.get(preview, Health.class).max).isEqualTo(8);
history.undo();
assertThat(history.unsaved()).isFalse();
```

## Acceptance criteria
1. Every prefab of Ember Shooter and the demos opens, and saving it without a change gives a file that spawns the same
   entity (every field equal).
2. Every kind of field the schema knows can be changed, reset and undone; undoing everything gives the first JSON back.
3. Components can be added and removed, with undo.
4. The preview shows the edited model, outline, rotation, scale and collider.
5. A new prefab can be made, saved and spawned in the same run without a restart; after a restart it still works.
6. Saving a changed prefab: the next spawn in the waiting run uses it, and existing entities are unchanged.
7. Saving changes only the prefab's file and, for a new one, one line of the manifest.
8. Leaving or opening another asset with unsaved changes asks; after saving it does not.
9. Saving over a file changed on disk asks first.
10. Nothing outside the game's assets folder is written. Release and Android builds contain none of it
    (`verifyReleaseClasspath`).

## Tests
- **Headless, `ember-core`:** `PrefabLibraryTest` (`data` is a migrated copy; `spawnData` gives the same entity as
  `spawn`, lists problems, creates nothing when invalid); `HotReloadAssetsTest` and `HotReloadTest` (`addEntries`: new,
  loaded group, group not loaded, missing file, changed and removed entries, invalid manifest).
- **Headless, `ember-devtools`:** `PrefabDocumentTest` (set, reset, add, remove, defaults, order, undo),
  `PrefabFilesTest` (layout, numbers, line endings, manifest line, refused names, a failed write),
  `SchemaTest`, `EditHistoryTest` (saved mark).
- **Round trip over real files:** every prefab of Ember Shooter is loaded, written with the editor's layout code and
  spawned again, and the entities are compared. Only the game's desktop dev source set may see `ember-devtools`, so this
  runs in a desktop dev run, not in the core module's tests; the demos' prefabs are checked the same way.
- **By running it on desktop:** criteria 4 to 6, 8 and 9, on a temporary copy of the assets folder, with screenshots.
- **Commands:** `gradlew -q check`, `gradlew -q :games:ember-shooter:android:assembleDebug`,
  `gradlew -q verifyReleaseClasspath`.

## Risks/open questions
1. **Learning new manifest entries touches the asset system** that release builds also use. `addEntries` is only called
   by hot reload, which exists only in dev builds.
2. **Runtime fields show up too** (`Health.current`, `Animator.time`), because data may set them. They are greyed at
   their default. Marking them in the code as "not for data" would be a later change to the registry.
3. **The first save reflows hand-made files,** so their first diff is larger than the change.
4. **Decided by the developer (2026-12-15):**
   - One object per prefab is enough for now. A lamp with its post and light in one prefab, or a table with things on
     it, would need child objects in the format first, with an ADR.
   - New prefabs are `prefab.<name>` where the manifest has none yet, because the Blender add-on lists `prefab.*`. The
     asset tool uses only `<name>`.

## Implementation notes (2026-12-15)
All the acceptance criteria are met. As for F3-055, a throwaway launcher outside the repository fed mouse and keyboard
input to the real dev builds, here on copies of the assets folders; nobody has used the editor by hand yet. Screenshots:
`F3-056-components.png`, `F3-056-clip-picker.png`.

**Checked by running it**
- **Round trip (1):** all 69 prefabs (Ember Shooter 35, `demo-world` 17, `demo-arena` 6, `spike-s3-08` 6, `demo-viewer`
  3, `demo-empty` 2) give the same entity, field by field, after the editor's layout. For 63 of them the text is the
  same too; the other 6 are only laid out differently.
- **Fields (2, 3, 4):** a number dragged and typed, a whole number, a checkbox, a list of numbers (a wrong one is
  refused), a shader parameter, the model picked from the list, the clip list opened; reset; components added and
  removed; turned and scaled with the handles. A dragged and a scaled value were undone; the other undos are covered by
  `PrefabDocumentTest`. The preview and the collider follow. Colours, vectors,
  enums, rectangles, maps and `long` were not changed by hand; `PrefabDocumentTest` sets and resets every field's
  default.
- **New prefab (5, 7):** `prefab.crate-heavy`, a copy of `prefab.crate`, was saved and spawned in the waiting run, and
  again after a restart. Only its file was added, and one line in `manifest.json`.
- **Saving (6, 7):** Ctrl + S while typing 0.8 in `Collider.radius` of `prefab.barrel` changed one line of one file. The
  next barrel had 0.8; the 83 in the run kept 0.45.
- **Questions (8, 9):** F2 with changes asks Save, Lose them or Keep editing; a save over a file changed on disk asks
  first. Lose them and Overwrite were pressed; Save in the question and Reopen were not.
- **A broken file** (`"shape": "BALL"`) opened with its problem listed and Save off, and was repaired with a reset.
- **Speed:** spawning the preview took 0.2 ms at most (goal: under 2 ms).

**Found and fixed while running it**
- **The preview was not selected after a broken prefab was repaired,** so it had no handles.
- **The New prefab popup ran off the screen.** The ID and the path have their own lines now.

**Deviations**
- **`PrefabDocument` has no `text()`:** the layout is `PrefabFiles.text(json)`, and `PrefabFiles.save` takes the JSON.
- **`Schema` is tested in `PrefabDocumentTest`,** not in a `SchemaTest`.
- **Handles round to 0.001,** so that float noise does not get into files.
- **A prefab's handles start with Rotate,** because Move is off.
- **Text fields that are not known to name an asset** have the picker too, with all asset IDs.
- **`ember-devtools` uses gdx-gltf directly** (a registered dependency it already had through `ember-core`), for the
  clip names.

**Risks**
1. **Which text fields name an asset is told by their names** (`...Sound`, `...Prefab`, `projectile`, ...). A game's
   field with another name gets no yellow note and lists all IDs.
2. **A prefab changed to one with mistakes outside the editor** is reloaded as before; the game's next spawn of it fails.
3. **Frame rate was not measured:** another program was using the graphics card during the runs.
