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

## If something does not work
| You see | Reason and remedy |
|---|---|
| Red text in the panel | The value cannot be used; the last good look stays |
| Few or no values | Some shaders have hardly any: `ember.pbr` takes colours and textures from the model |
| An ID is not in the list | Its group is not loaded now, or it is not in the manifest |
