# F3-121 — Trails and beams

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-core` (`ember.particles`)
- Depends on: F3-120
- Tasks: I3-1242; needs nothing of the editor
- Requirements: ED-226 to 228

## Goal
Bullets that streak, swords that leave an arc, tyres that mark the road, lightning between two poles.

## Scope
- **One ribbon drawer** for all of them: a strip of points with width and colour along it, facing the camera or lying in
  a fixed plane; joined corners; a texture stretched over the length or repeated by metres.
- **`Trail` component:** a ribbon behind an entity, or a bone of its model. New points by distance and by time; the tail
  fades by age. When the entity goes, the trail stays until it has faded.
- **`BladeTrail` component:** a surface between two points of an entity or bones, base and tip, while `active`. The
  swing is smoothed between steps, so a fast swing is a curve and not corners.
- **Particle trails:** an emitter's `trail` module gives each particle a ribbon with its own colour, width and length.
- **Beams:** from a point to a point or to an entity; straight or jagged, with branches, a new shape several times a
  second, a flowing texture. `particles().beam(...)` for one moment, `Beam` for one that lasts.
- **Flat trails** on the ground (tyres, slime): lifted a little over it and fading by distance. Long-lasting marks stay
  decals.
- **Tiers:** fewer points and no smoothing on the phone's low level.

## Non-goals
Ropes and cloth, trails that hurt (the game's hit boxes do that), tubes with a round section.

## API sketch
```java
@PublicApi public final class Trail {                       // component
    public String style = "ember.trail";                    // a trail asset, or an inline one from code
    public String bone; public final Vector3 offset = new Vector3(); public boolean active = true;
}
@PublicApi public final class BladeTrail {
    public String style; public String bone; public final Vector3 base = new Vector3(), tip = new Vector3(0, 0, 1);
    public boolean active;                                  // set by the attack's animation event
}
context.particles().beam("trail.lightning", from, to, 0.15f);
new TrailSystem(world, context.particles());
```
```json
{ "version": 1, "seconds": 0.4, "pointEvery": 0.1, "width": { "curve": [[0, 0.1], [1, 0]] },
  "color": { "gradient": [[0, "#ffd080"], [1, "#ff400000"]] }, "blend": "additive", "texture": null }
```
Files are `trails/<name>.trail.json`, IDs `trail.<name>`.

## API review
- **Happy path:** a `Trail` in a prefab. **Names:** as in Unity and Godot. **Units:** metres, seconds.
- **Per-frame calls:** the system and `beam`; no garbage: points come from one pool.
- **Cost:** by points; said for beams with branches. **Misuse:** a missing bone names model and bone; an entity moved
  by a jump (`Transform` without interpolation) starts a new trail instead of a line across the room.

## Performance
30 trails of 16 points and 8 blade trails: 0.5 ms and at most 4 draw calls on the phone; 200 trails within 0.5 ms on
desktop.

## Acceptance criteria
1. A bullet at 60 m/s has an even trail at 30, 60 and 144 frames a second.
2. A sword swing of 120 degrees in 0.15 s is a smooth arc.
3. A trail stays and fades when its bullet is gone; the pool returns to empty.
4. An entity moved by a jump leaves no line.
5. Lightning between two poles, and rockets with smoke whose sparks have trails, in `demo-shaders` on desktop and phone.
6. No garbage with 30 trails.

## Tests
`RibbonGeometryTest` (corners, facing, texture), `TrailPointsTest` (time and distance), `BladeSmoothingTest`,
`TrailLifeTest`, `BeamShapeTest` (same seed, same shape), allocation test.

## Risks and open questions
Alpha trails that cross themselves blend wrong. *Proposed:* additive by default; the guide says so.

## Implementation notes (I3-1242, 2026-12-23)
- `RibbonPool` writes each part of a ribbon as a quad that shares its sides with the next, so `BillboardDraw` draws
  ribbons as it draws particles. It is a third billboard source beside bursts and effects.
- **Bones:** `ember.particles` may not use `ember.animation`, so the world pass offers `BoneLookup` to billboard
  sources. A bone is where the model was last posed, one frame ago.
- `TrailSystem` runs in `RENDER` and reads render matrices, so trails begin exactly at the drawn thing.
  `EffectSourceSystem` was moved from `LATE` to `RENDER` for the same reason.
- Points of a trail lie at even distances on the way of the frame. A blade gets one point a frame, since points between
  two frames would lie on a straight line; the curve (Catmull-Rom, six parts) is made when it is written.
- `Beam.target` is an `EntityRef`, which maps and prefabs cannot hold; there a beam uses `end`.

**Deviations:** the tests are in one class, `RibbonTest`, instead of five. "New shape several times a second" is the key
`shapes`. The built-in lightning is `ember.lightning`; the spec's example named a file `trail.lightning`.

**Measured:** desktop: 170 trails and 30 blades 0.49 to 0.67 ms a frame, update and write together (goal 0.5 ms), no
garbage. Phone (RMX3461), CPU of the render thread for a whole frame: none 8.1 ms, one trail 11.1, 30 trails and 8
blades 12.0, 190 trails 13.4 to 13.9; 60 fps throughout. So 38 trails cost about 1 ms (goal 0.5 ms, missed), and the
first thing drawn as a billboard costs about 3 ms whatever it is. Where those 3 ms go is not known yet.

**Checked:** full tests 2925, 0 failed; the pictures of `demo-shaders` are the same as before; the new scene (key E
twice, or `-Dtrails=true`) looked at on desktop and phone.
