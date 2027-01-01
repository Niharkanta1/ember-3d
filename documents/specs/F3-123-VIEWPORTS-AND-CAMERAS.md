# F3-123 — Several cameras and viewports

- Status: Implemented 2026-12-22 (I3-1152); approved 2026-12-22; changed the same day: the
  playing game beside the scene view (ED-272) moved to
  F3-108
- Phase: 7
- Module / package: `ember-core` (`ember.render`), `ember-editor`
- Depends on: F3-107, F3-108
- Tasks: I3-1152
- Requirements: ED-270, 271, 273 to 275

## Goal
The renderer draws a world through more than one camera: for the editor's views, split screen, and pictures inside the
game.

## Scope
- **`RenderViews`:** the main camera, as today, plus views a game adds. Each has a camera, a target (a part of the
  screen or a texture), a clear colour, a mask of render layers and its own post effects or none.
- **Shared once a frame:** animation, shadow maps of the sun (fitted to the main view; other views reuse them), light
  lists. **For each view:** culling, sorting, drawing.
- **Texture views** are a texture with an ID of the game's, used by materials and the UI. They can be drawn every n-th
  frame.
- **Editor:** one, two or four views, each with a camera, direction and look (lit, unlit, wire); a small view for a
  selected camera; two maps side by side; panels in windows of their own if ImGui's viewports work with
  libGDX (tried first, dropped if not).
- **Pointer and picking** take a view: `picking().ray(view, x, y)`.

## Non-goals
Mirrors that reflect as mirrors (a camera placed by the game only), VR, a view on another world, portals.

## API sketch
```java
RenderViews views = renderer.views();
RenderView left = views.add(cameraOne).setScreen(0f, 0f, 0.5f, 1f);   // shares of the screen, from the lower left
RenderView monitor = views.add(guardCamera).setTexture("texture.monitor", 256, 256).setEvery(2);
views.main().setEnabled(false);                                              // split screen: only the added ones
monitor.remove();
```

## API review
- **Happy path:** games that never call `views()` are unchanged. **Units:** shares of the screen 0 to 1; pixels for
  textures. **Per-frame calls:** none are needed; drawing allocates nothing. **Cost:** each view draws the world again,
  said in the Javadoc of `add`.
- **Misuse:** a material that shows the texture being drawn into: that object is left out of that view, one warning.

## Performance
One extra view of 256 × 256 every second frame costs the phone at most 2 ms a frame; two views of half the screen at
most 1.3 times one full view on desktop. In the editor only the view under the pointer runs at full speed.

## Acceptance criteria
1. Without added views every picture of the shader demo is the same as before.
2. Split screen shows both players' surroundings, each with its UI scaled to its part.
3. A monitor in the world shows another room, on desktop and the phone, and after the app was paused.
4. Four editor views of 5 000 objects run at 60 frames a second.

## Tests
`RenderViewsTest` (order, limits, removal), picking in a view, an allocation test, picture checks in `demo-shaders`.

## Risks and open questions
1. Shadows fitted to the main view are coarse or missing in a far view. *Proposed:* a texture view may switch them off.
2. The post chain keeps its buffers by size; two sizes in turn must not make new ones each frame.

## Implementation notes: I3-1152 (2026-12-22)
- **Engine:** `RenderViews`, `RenderView`, `RenderLook` (`ember.render`), `Model.layer`, `picking().ray(view, …)`.
  The main view (or the first enabled one on the screen) keeps the old path; the others are drawn at the end of the
  frame. A view with a texture, or on a part of the screen, always has a scene target of its own, so it has no
  multisampling.
- A texture shows in the world one frame after it was drawn. A paused app's textures are drawn anew.
- **Editor:** `SceneViews` (parts), `CameraPicture` (what a camera sees), `SecondMap` (a second copy of the project that
  only looks). The part under the pointer is the main view; the others are textures, drawn in every 4th frame, and in
  every 8th with more than 2 000 entities.
- **Order of drawing:** `WorldPass.Sorter` works out what an object is sorted by once a frame. Before, every comparison
  hashed all attributes, nearly half of a frame with 5 000 objects. The order is the same.

**Deviations**
- More API than sketched: `setLook`, `setShadows` (risk 1), `sharePostEffects`, `setDebugShapes`, `getScreen`;
  `EngineConfig.wireframe`, since OpenGL ES has no wires (desktop only).
- **ED-275 dropped** (panels in windows of their own): tried with imgui-java's viewports. Windows are made, but ImGui's
  coordinates become those of the whole desktop, while the editor and libGDX count from the window: the main window
  stayed empty and the pointer was in the wrong place. Every panel's use of coordinates would have to change.
- The second map is for looking and copying only. Editing two maps at once would need two of everything at the sides.

**Measured**

| What | Limit | Result |
|---|---|---|
| Shader demo without added views, five pictures | the same | no pixel differs (identity hashes fixed for the comparison, since equal depths are ordered by them) |
| Split screen against one full view, desktop | 1.3 times | 1.03 to 1.12 times |
| 256 × 256 view in every 2nd frame, phone (RMX3461, release build) | 2 ms a frame | 1.8 to 2.1 ms of CPU time, 1.9 on average (3.5 to 4.2 ms when it is drawn), and about 0.7 ms on the GPU |
| 5 000 objects in the editor, one and four views | 16.7 ms | 10.6 and 12.5 ms; in two full scripted runs 12.2 and 16.6 ms, 9.7 and 12.7 ms |

- The phone's result has **no room to spare**. The demo's view draws 83 things; 60 % of the time is their draw calls, a
  quarter outlines. Smaller scenes, `Model.layer` or every 3rd frame bring it down. Debug builds cost several times as
  much. Measuring with `glFinish` gave up to twice the time, since the phone lowers its clock while it waits.
- On the phone the monitor and split screen show, and the monitor also after the app was paused.

**Checked:** `RenderViewsTest` (with picking and allocation), `SceneViewsTest`, `ShadersDemoTest`; `runPictures`
(`demo-shaders`, desktop); `runChecks` (`-Ppart=views` for this part alone): four parts, looks, a click in a part, the
camera's picture, the second map with its keys, following the file, copy and undo.

**Mended on the way:** clicks in a part that is not as high as the window missed; a shader made for shadows went on
reading the last shadow map when a view had none (`SunShadow`).

**Not checked:** the menu of a part's button and *Edit this map*, by hand.
