# Materials

A material is a small file, `materials/....material.json`: a shader and its values. Models and prefabs name it.

![A material on the ball, with its panel](img/materials-panel.png)

## Change one
1. Double click it in the asset browser, or click it in the **Open** panel. It opens in a tab, on a ball.
2. Choose **cube** or a **model** to see it on something else.
3. Change values in the **Material** panel. Everything that has the material shows it at once, in the game too.
4. **Ctrl + S** saves. Without saving, closing the tab brings the old look back. Undo works as everywhere.

| Field | Meaning |
|---|---|
| **shader** | What draws it: `ember.pbr`, `ember.toon`, `ember.unlit`, `ember.emissive`, or one of the game's own |
| The shader's values | Grey ones are the shader's own; right click a changed one to take it back |
| **blend** | `opaque`, or how it mixes with what is behind: `alpha`, `additive`, `multiply` |
| **cull** | Sides that are not drawn. `none` shows both sides, for leaves and cloth |
| **depthTest**, **depthWrite** | Whether nearer things hide it, and whether it hides what is behind. Glass: `depthWrite` off |
| **queue** | Higher is drawn later |
| **occlusion** | Off: no [dark corners](environment.md#dark-corners) on it (semirealistic games) |

With another shader, values it does not know are left out.

## Make a new one
1. In the **Open** panel, press **New material**. While a material is open, the new one is a copy of it.
2. Type a name, such as `rust`, and press **Create**. It is written at once and opens as `material.rust`.
3. Put it on something: in a prefab, `Model` > `material` > `...`.

To make it shine beyond its edges, its environment needs [bloom](environment.md#post-effects).

## Make one of pictures
Walls, metal and cloth of semirealistic games are made of three pictures: **colour**, **normal** (how it faces) and one
for **occlusion, roughness and metal**.

1. Put the pictures into a folder. Their names say what they are for: `brick_Color.png`, `brick_NormalGL.png`,
   `brick_ORM.png`. Other libraries' names work too: `_basecolor`, `_albedo`, `_normal`, `_roughness`, `_metallic`, `_ao`.
2. Drop the folder on the editor's window. The **Import** window says which materials the pictures become.
3. Press **Import**. Notes in the list say what was changed or is missing.
4. Click the material in the list, then double click it in the asset browser. Choose **ball**, **cube** or **cloth**; the
   light is that of the map you had open.

![Three pictures become a material](img/materials-import.png)
![The material on a cloth](img/materials-cloth.png)

| Value | Meaning |
|---|---|
| **repeat** | How often the pictures lie across the model's texture coordinates |
| **triplanar**, **metres** | Lays them by the place in the world, so many metres each: for walls without texture coordinates. Not for things that move |
| **tint** | Multiplies the colour |
| **bump**, **rough**, **metal**, **open** | How much the normals, the roughness, the metal and the dark places count |
| **detail**, **detailRepeat**, **detailBump** | Small normals that are seen from near; not on phones |

`ember.surface_worn` has a second set (`color2`, `normal2`, `orm2`) that comes through where the picture `mask` is
bright; **worn** says how much, **edge** how softly. `gradlew makeSurfaces -Pgame=my-game` writes a dozen surfaces, a
bullet hole, a puddle and three skies into a game.

## If something does not work
| You see | Reason and remedy |
|---|---|
| `... has 100 x 64 points` | Each side of a picture must be 2, 4, 8 ... 4096 points; the message says the nearest |
| A surface looks pressed in, not raised | Its normals are for DirectX. Name the picture `..._NormalDX` and import again |
| A surface shines like metal or is flat | A picture was missing; the notes of the import say which |
| `... was made of an older picture` in the log | You changed a picture outside of the editor: `gradlew packTextures -Pgame=my-game` |
| Red text in the panel | The value cannot be used; the last good look stays |
| Few or no values | Some shaders have hardly any: `ember.pbr` takes colours and textures from the model |
| An ID is not in the list | Its group is not loaded now, or it is not in the manifest |
