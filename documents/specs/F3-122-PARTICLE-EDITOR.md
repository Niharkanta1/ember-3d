# F3-122 — The particle editor

- Status: Approved 2026-12-22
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
