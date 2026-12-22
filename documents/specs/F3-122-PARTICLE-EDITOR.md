# F3-122 — The particle editor

- Status: Implemented 2026-12-23
- Phase: 7
- Module / package: `ember-editor`
- Depends on: F3-107, F3-120, F3-121
- Tasks: I3-1243
- Requirements: ED-240 to 244

## Goal
Effects are made by looking, not by writing numbers into files.

## Scope
- **An effect opens as a tab:** the preview in the middle, emitters left, modules right, the time line below.
- **Preview:** play, pause, one step, speed 0.1 to 2, loop, the seed; ground, a wall and a figure for size; light or
  dark surroundings, or the open map. The source can stand, circle, fly past or swing, for trails and blades.
- **Emitters:** add, copy, order, mute, show alone; bars on the time line for delay and length, marks for bursts.
- **Modules:** each switched on with one click, with help on every field (`@FieldHelp`, F3-107); shapes and forces drawn
  in the preview, with handles.
- **Curves and gradients:** points with the mouse, ready shapes, copy and paste. These widgets are shared with other
  panels.
- **Trail and beam files** open in the same tab.
- **Cost:** living particles, trails, draw calls, milliseconds, and a map of overdraw; red when over the phone's limit
  from F3-120.
- **In maps:** an `EffectSource` is placed as an object and plays in the scene view when *Effects* is on.
- **Ready effects** (ED-244), as files to copy from: fire, smoke, sparks, explosion, muzzle flash, magic, dust,
  waterfall, sword swing, bullet trail, lightning. Their pictures are made by a script of ours, as other textures are;
  no download.

## Non-goals
Nodes for particles, painting textures.

## Design sketch
```java
final class EffectDocument extends Document { EffectFile effect(); void set(String path, Object v); }  // "flames.size"
final class CurveWidget { boolean draw(String label, CurveValue value); }
```
The preview runs the game's own `Particles` in a world of its own, so it shows what the game shows.

## Acceptance criteria
1. A campfire is made from an empty effect without touching a file, saved, placed in a map and played.
2. A change is seen at once without starting the effect again, where the module allows it.
3. Undo works for every field, curve point and emitter; a dragged point is one step.
4. The eleven ready effects run within the phone's limits, or say that they are for desktop.
5. Hot reload in a running game takes the saved effect over.

## Tests
`EffectDocumentTest` (round trip over all fields), `CurveWidgetMathTest`, `ReadyEffectsTest` (load, limits),
`OverdrawEstimateTest`, a scripted run with pictures.

## Risks and open questions
The PC's milliseconds say little about the phone. *Proposed:* the limit counts particles and overdraw, with the phone's
measured cost for each.

## Implementation notes (I3-1243, 2026-12-23)
- **Core:** `EffectPreview` (`Particles.preview()`) shows content that no file has, sets the pace, goes on by hand,
  gives the corners of all quads and the cost. The editor uses the game's own reader for problems; the last good
  content goes on playing.
- **Files that change:** an effect whose file gets another number of emitters now begins again in its place, with its
  handle. Before, an `EffectSource` lost it.
- `EffectFields` is the table of all keys, with kind, limits and help; the panel is drawn from it. `EffectDocumentTest`
  writes every field in every form and has the game's reader read it, so table and reader cannot drift apart.
- `EffectStage` plays the open file: ground, wall, figure or map; the source's way; its own time. Going to a time starts
  again with the seed and takes up to 300 steps.
- `CurveMath` and `CurveWidget` are free of effects, for the shader graph and others.
- `ReadyEffects`: eleven files in `ember-devtools/src/main/resources/ember/editor/effects`, their three pictures made by
  `tools/dev-scripts/make_effect_pictures.py`. A new effect copies the pictures it names into the game.
- Effects are placed in maps as objects with `"set": { "EffectSource.effect": id }`. The scenes of `demo-tiles` got an
  `EffectSourceSystem`.

**Deviations:** help comes from the table and not from `@FieldHelp`, since effects are files and not components. The
preview runs in the editor's world, not in one of its own. The wall is only hit by emitters that name a collider, as
in a game. `CurveWidget` takes and returns the file's lists instead of a `CurveValue`.

**Measured on the phone (RMX3461):** 48 layers over the whole screen stay at 60 fps, 96 take 28 ms a frame, so a layer
costs at most 0.3 ms. The estimate counts 0.001 ms a particle, 0.026 ms a trail and 0.3 ms a layer; over 4 ms it is red.

**Checked:** `runChecks -Ppart=effects`: a campfire from an empty effect, each change one step, undo and redo, a mistake
that is told, saved, placed in a map with a click, seen there and in the played map; an explosion, a blade and lightning
from ready ones. **Not checked:** panels by hand, dragging of the dots, curves and bars with a real mouse (their
arithmetic is tested), the ready effects on the phone.
Full tests 2939, 0 failed, 6 skipped; the pictures of `demo-shaders` are as before.
