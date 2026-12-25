# Assets: finding, placing and importing

The **Asset browser** shows what the game has, with pictures. It is beside the log; if it is closed, open it with
**Window > Asset browser**.

![A barrel is dragged from the asset browser into the map](img/assets-drag.png)

## Find one
- **Folders** are on the left. A folder shows what is in it and below it.
- **Search** looks in names and paths of all folders. The list beside it keeps one type, such as models.
- **Size** makes the pictures larger or smaller.
- Hold the mouse over a picture for its file, its size and how often it is used.

Pictures are made in the background and kept in `build/editor/thumbs/`, so a large folder fills up over some seconds the
first time. Types without a look of their own, such as sounds, show the type's name.

## Use one
| Do | What happens |
|---|---|
| Drag it into a map | It stands on the surface under the pointer: ground, a table, a slope. Let go to place it; one undo step |
| Drag it onto a field of a component | Sets the field, if the type fits: a model on the `asset` of `Model` |
| Double click it | Opens a map, prefab or model in a tab, a picture or text file in its own program |
| Right click it | **Open**, **Where it is used...**, **Rename...**, **Delete...**, **Open in code editor**, **Copy its ID**, **Show its folder** |

*Where it is used...* lists the files and the code in the panel [Uses](code.md).

Only maps take a drag in the scene. In a prefab, use **Add prefab** or drag onto a field.

## Import
A folder with the pictures of a surface becomes a material: see [Materials](materials.md#make-one-of-pictures).

1. Drop files or a folder from Windows on the editor's window, or press **Import...**.
2. Check the settings, then press **Import**. You can go on working meanwhile.
3. Read the report: size in metres, triangles, bones, animation clips and notes. What failed comes first, with its
   reason; the others are imported all the same.
4. The new assets have IDs and can be used at once.

![The import window](img/assets-import.png)

| Setting | Meaning |
|---|---|
| **folder** | A folder for all of this, for example a pack's name. Without one, files go to `models/`, `textures/` and `sfx/` |
| **scale** | FBX and OBJ: 0.01 for a file in centimetres that does not say so |
| **origin in the middle of the base** | FBX and OBJ: moves the origin there. Without it, it stays where the file has it, which building pieces need |
| **replace files that are there** | Without it, a file that is there already is not touched and is listed as failed |
| **sounds are music** | They go to `music/` |
| **prefabs with colliders** | Makes a prefab with a fixed body of each model with a collision mesh: one of the same name in a folder `Collision`, or with `_collision` at the end. Only in games with physics |
| **dark corners** | Works out where little light gets to and puts it into the model: see [Dark corners for phones](#dark-corners-for-phones) |

Files: glTF and GLB, FBX, OBJ, PNG, JPG, OGG and WAV.

**FBX and OBJ need Blender.** The editor finds an installed one, also Steam's. If not, the import window says so; press
**Choose...** and pick `blender.exe`. The editor remembers it. Everything else imports without Blender.

**Common notes in the report**
- *Size:* a door of 200 m was made in centimetres. Import it again with scale 0.01 and **replace**.
- *Bones:* the engine draws 48 at most. Bones at the ends that move nothing are removed when there are more.
- *Missing textures:* put the picture beside the model, or in a folder `Textures` near it, and import again with
  **replace**.

The same from the command line:
```powershell
./gradlew importModels -Pgame=demo-physics -Pfrom="D:\packs\walls" -Pinto=walls
```

## Simpler models
Models with many triangles need simpler ones for far away. Blender makes them; it must be installed.
1. Right click a model and choose **Make simpler models...**.
2. Set how many of the triangles the **middle** and the **far** model keep. 30% and 8% suit most.
3. Press **Make them**. The window then says how many triangles each has.
4. Choose both in the `DetailLevels` of the prefab ([Prefabs](prefabs.md)).

![Simpler models](img/assets-simpler-models.png)

They are files beside the model, `rock-middle.glb` and `rock-far.glb`, with the IDs `model.rock.middle` and
`model.rock.far`. Materials, bones and the animation clips named under `"bake"` are kept; an animated model that is not
instanced gives its pose to the simpler ones, so they need no clips. Made again, the files are written over. Look at the
far one in its tab: if a thin part is gone, keep more.

The same from the command line; `-Preplace=true` writes over the files:
```powershell
./gradlew makeDetail -Pgame=demo-physics -Pmodel=model.dummy -Pmiddle=0.3 -Pfar=0.08
```

## Dark corners for phones
A phone cannot work out dark corners while the game runs. The importer can put them into the model beforehand, which
costs the phone nothing.
1. Tick **dark corners** in the import window. Or do it for models that are in the project already:
```powershell
./gradlew bakeCorners -Pgame=demo-physics -Pmodel=model.wall
```
   Without `-Pmodel` it does all models of the game.
2. Ask for them in a low poly game: `config.features.add(RenderFeature.DARK_CORNERS)`
   ([what a phone shows](environment.md#what-a-low-poly-game-and-a-phone-show)).

![Above without, below with dark corners in the model](img/assets-dark-corners.png)

- They are kept at the corners of the triangles, so they are only as fine as the model. A floor of two triangles gets
  none; cut it into squares of about half a metre.
- Only the model's own parts make each other dark, not things that are placed beside it.
- Left out: figures with bones, materials that one sees through, and those with an occlusion picture of their own.
- Baking a model again works them out anew.

## Rename
**Rename...** changes the file's name and ID, and every map, prefab and other data file that names it. The game is then
loaded again.

- If one of those files has unsaved changes, the editor asks first whether to save them.
- **Undo rename** in the browser takes the last one back, until the editor is closed. Tabs that were open are read
  again, so their own undo steps are gone.
- **Java code and Blender files are not changed.** The window lists the lines. If the code still uses the old name, the
  game may stop with an error until you change it, or undo the rename.

## Delete
**Delete...** shows first where the asset is used, then moves its files to the Windows recycle bin. To get it back,
restore the files there and run
`./gradlew assetManifest -Pgame=demo-physics` with your game's name.

## Private assets
Some packs may be used in a game but not be shared as files. Put such a pack in a folder of its own and list the folder
in `.gitignore`. The browser marks its assets *private*, and warns in yellow (*private in use*) when a file that is in
git names one: whoever gets the project from git would miss it. Private assets are optional in the manifest, so the game
still starts without them.
