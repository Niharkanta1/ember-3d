# F3-154 — Light and reflections from the surroundings

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
- Phase: 10
- Module / package: `ember.render`, `ember.assets`
- Depends on: S3-06, F3-153, F3-072 (sky)
- Tasks: I3-1610

## Goal
Metal reflects the place it stands in, and shade has the colour of what is around it.

## Scope
- **From the sky:** the environment's sky, drawn or from a picture, is turned into a cube for reflections (blurred by
  roughness) and one for soft light. It is made again when the sky changes by the hour, a face a frame.
- **HDR pictures:** `.hdr` files (Radiance, a simple format that we read ourselves) as sky and as light.
- **`ReflectionProbe`** (map object): a box in which a picture of the room, taken from its middle, gives the
  reflections. Between two boxes they blend over a margin. Box correction keeps the reflection of a wall at the wall.
- **Taken when loading** or by the editor into a file; never while playing, unless the game asks for one.
- **Editor:** probe as an object with a box, a button that takes its picture, a chrome ball to look at; a page
  `guide/editor/reflections.md`.

## Non-goals
Reflections of moving things, screen-space reflections, mirrors, bounced light baked into textures.

## API sketch
```java
@PublicApi public final class ReflectionProbe {          // component, map object
    public final Vector3 size = new Vector3(10f, 4f, 10f);
    public float margin = 1f, intensity = 1f;
    public String picture;                               // baked file, or null: taken when the map is loaded
}
@PublicApi public final class SkyLight {                 // renderer.skyLight()
    public float intensity = 1f, reflections = 1f;
    public void refresh();
}
```

## Performance
In the world pass at most 0.6 ms GPU more. One probe takes at most 30 ms while loading; the sky's cube at most 0.5 ms in
each of the frames in which it is made again. 16 probes: at most 50 MB.

## Fallback
On `LOW_POLY` the two ambient colours of F3-072 stay; probes are ignored without a warning.
F3-167 measures a small cube of the sky on the phone.

## Acceptance criteria
1. Balls of roughness 0 to 1 and metal 0 and 1 agree with a Blender render of the same sky within a set tolerance.
2. A chrome ball carried from a red room into a blue one changes over the margin, without a jump.
3. Skies of the clock (F3-136) change the light from morning to night, and no frame is late by it.
4. A probe taken in the editor is the same after loading.
5. A damaged `.hdr` file is named in the log, and the drawn sky is used.

## Tests
`HdrFileTest` (5), `ProbeBlendTest` (2), picture tests (1, 2), the editor check part `probes` (4), a timed run (3).

## Risks and questions
- gdx-gltf's `IBLBuilder` makes cubes only for its own simple sky. We reuse its shader terms, not its builder.
- **Proposed default:** each object uses the probe that its middle is in, not one for each pixel.
