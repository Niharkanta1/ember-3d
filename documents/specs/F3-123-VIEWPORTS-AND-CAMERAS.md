# F3-123 — Several cameras and viewports

- Status: Approved 2026-12-22; change of 2026-12-22 awaits approval: the playing game beside the scene view (ED-272)
  moved to F3-108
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
