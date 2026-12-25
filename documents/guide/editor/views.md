# Several views

![Four views of one map: perspective, top, front and right](img/views-four.png)

One map seen from several sides at once, what a camera of the game will see, and another map beside the open one.

## Two or four views
1. Put the mouse over the scene and press **Ctrl + Alt + Q**. The scene has four parts: the view you had, and the map
   from the top, the front and the right.
2. Work in any of them. The part under the mouse is the one that all keys and clicks count for; it has a coloured
   frame. Choose something in one part, and it is chosen in all.
3. Press **Ctrl + Alt + Q** again: the part that you used last becomes the only one.

*View > Two views* puts two beside each other, *View > One view* goes back.

Every part has its own camera: look round, zoom and use the number pad as in [the scene view](scene-view.md).
**Home** and **Numpad .** move all parts: each shows the whole map, or the selection, from its own side.

The parts that the mouse is not in are drawn in every fourth frame, in large maps in every eighth, so moving things
looks less smooth there. This keeps the work fast.

## Direction and look
Each part has a small button at its upper left, such as **Top, Lit**. Click it for its menu:

| Entry | Shows |
|---|---|
| **Front**, **Back**, **Right**, **Left**, **Top**, **Bottom** | The map from there, without perspective |
| **Perspective** | With perspective, or without |
| **Lit** | Light and shadow, as in the game |
| **Unlit** | The materials' colours without light and shadow: for finding things in dark places |
| **Wire** | The edges of the triangles: for seeing through walls, and what a model is made of |
| **Cascades** | Semirealistic games: each map of the sun's shadow in a colour, from red (near, sharp) over green and blue to yellow (far, coarse). For choosing the shadows' **distance** |
| **Occlusion** | Semirealistic games: only how dark corners and gaps are, white for not at all. For choosing the **radius** of [dark corners](environment.md#dark-corners). The environment's effects and exposure are still over it |

![The maps of the sun's shadow, in the engine's test scene](img/views-cascades.png)

![The look Occlusion: crates before a wall](img/views-occlusion.png)

With one view the looks are in the *View* menu. **Z** goes to the next look in the part under the mouse.

## What a camera sees
![The picture of the chosen camera at the lower right](img/views-camera.png)

Choose an object that says where a camera stands. Its picture appears at the lower right of the scene and follows
what you change in the **Object** panel. This works for objects with `CameraZone`, `FollowCamera`, `OrbitCamera`,
`TopDownCamera`, `SideCamera`, `FirstPersonCamera` or `StrategyCamera`.

For a camera zone, the picture looks at a player standing below the middle of the zone. What the zone leaves open, such
as its direction, is taken from the game's camera.

*View > Selected camera's picture* switches it off and on.

## Another map beside
![The yard being edited, with the works beside it](img/views-second-map.png)

To compare two maps, or to take something from one into the other:
1. Choose *View > Second map*. A panel opens at the right of the scene with the map you used before.
2. Choose another map in the list at its top, if you want one.
3. Look round in it with the mouse and the number pad as in the scene, also with **Home** and **Z**, and click objects
   to choose them; **Shift** adds more.
4. **Copy selected**, or **Ctrl + C**. Then click into the scene and press **Ctrl + V**.

The second map is only for looking and copying; nothing can be changed there. It shows the map **as it is saved**, and
follows when the file is saved again. To change it, press **Edit this map**: it opens in a tab.

Close the panel with its cross, or with *View > Second map*. It is a second copy of the project in memory, so close it
when you no longer need it.

## If something does not work
| You see | Reason and remedy |
|---|---|
| Ctrl + Alt + Q does nothing | The mouse is not over the scene, or a text field has the keyboard |
| One part is behind the others | It is drawn less often; put the mouse over it |
| A part shows only sky | Its camera is elsewhere: press **Home** |
| No picture of a camera | The object has none of the components above, or it is switched off in the *View* menu |
| My change is not in the second map | It is not saved yet |
| A panel cannot leave the window | Panels stay in the editor's window |

## In your game
Split screen and monitors use the same thing, `renderer.views()`:
```java
RenderViews views = context.renderer().views();
views.main().setScreen(0f, 0f, 0.5f, 1f);                            // the left half
RenderView second = views.add(secondCamera).setScreen(0.5f, 0f, 0.5f, 1f);

RenderView monitor = views.add(guardCamera).setTexture("texture.monitor", 256, 256).setEvery(2);
```
A material or the UI shows `texture.monitor` like any other texture. Every view draws the world again: on a phone, keep
the picture small, draw it in every second frame or less, and call `remove()` when nobody can see it. The shader demo
shows both with key **B**.
