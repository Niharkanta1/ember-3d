# F3-076 — Height-field and cylinder shapes

- Status: Implemented 2026-12-18 (I3-830); the phone makes the ground within 1.5 ms except once in each first ten
  (about 3 ms), accepted by the developer 2026-12-18; see the implementation notes
- Phase: 5b
- Module / package: `ember-physics` (`ember.physics`, `physics.internal`)
- Depends on: F3-060 (rigid bodies), F3-061 (queries), F3-064 (capsules); spikes S3-09 and S3-10
- Tasks: I3-830

## Goal
Give `ember-physics` the two shapes the physics shooter needs that it lacks today: **ground as a height field**, made
for a whole area in about a millisecond on the phone (S3-10: 0.7 ms, where four quarter meshes took 9–19 ms each), and
**a cylinder** for barrels and logs (S3-10: capsules stood on a round end and rolled away; the spike used an eight-sided
hull instead).

## Scope
- **`RigidBody.Shape.HEIGHT_FIELD`:** a static body from a square grid of heights and a cell size.
  - Samples are given row by row, x fastest, from the corner at the entity's position towards +X and +Z; a height is
    in metres above the entity's position.
  - Any sample count from 2 per side; the engine pads the grid to the size Jolt needs (a multiple of its block size)
    by repeating the last row and column, so the caller never sees the rule.
  - Friction, bounce and layers as for any body; the collision layer is `STATIC` by default.
  - Static only: `DYNAMIC` and `KINEMATIC` are refused with a clear message.
  - Rays, casts, overlaps, capsule characters (F3-064), zones and hits (F3-061) work on it as on a mesh.
  - **What is under the surface counts as inside**: a body pushed up to `HEIGHT_FIELD_DEPTH` (1 m) below the surface is
    pushed back up instead of falling through. S3-09 saw a ragdoll's head pushed 0.63 m into a mesh with no inside. How
    this is done is decided by test in the task (see risk 1).
- **`RigidBody.Shape.CYLINDER`:** upright along the entity's Y, of `radius` and `height` (the whole height), round
  edges of 2 cm; any body type. Scaled like the other shapes (the larger of X and Z scales the radius).
- **Prefabs and maps:** `"shape": "CYLINDER"` reads like the other shapes (`ShapeReader`). Height fields are made in
  code only (an area's ground, F3-078); a map cannot hold one.
- **Debug drawing:** a height field is drawn as its grid (every cell up to 64 per side, then every second one), a
  cylinder as two rings and four lines (`BodyDrawing`).
- **demo-physics** gets a station with a height field of 65 × 65 samples, a capsule walking on it, barrels as cylinders
  rolling down it, and its build time on screen; that is where the phone is measured.

## Non-goals
- Changing a height field's heights while playing. A changed area is removed and made again.
- Holes in a height field (Jolt's "no collision" samples). Pits in the generated ground are part of its heights.
- Dynamic or kinematic height fields; compound shapes; cones.
- Making ground: F3-078.

## User-facing behaviour
Nothing new on screen except in demo-physics and the physics debug view. A game makes ground as a body, and barrels
stand on their ends, lie on their sides and roll straight.

## API sketch
```java
@PublicApi
public final class RigidBody {
    public enum Shape { BOX, SPHERE, CAPSULE, HULL, HULLS, MESH,
        /** Static ground from {@link #heights}: a square grid of {@link #heightSamples} per side, {@link #cellSize} apart. */
        HEIGHT_FIELD,
        /** A cylinder along Y of {@link #radius} and {@link #height}. */
        CYLINDER }

    /** {@code HEIGHT_FIELD}: heights in metres, row by row from the corner at the entity's position, x fastest. */
    public float[] heights;
    /** {@code HEIGHT_FIELD}: samples per side; {@code heights.length} must be its square. */
    public int heightSamples;
    /** {@code HEIGHT_FIELD}: metres between samples. */
    public float cellSize = 0.5f;

    /** Sets up this body as static ground; returns this. Keeps {@code heights}; do not change it afterwards. */
    public RigidBody heightField(float[] heights, int samplesPerSide, float cellSize);
}
```
Happy path, making an area's ground:
```java
int ground = world.create();
world.add(ground, new Transform()).position.set(area.minX, 0f, area.minZ);
world.add(ground, new RigidBody().heightField(area.heights, 65, 0.5f));   // made at the next physics step
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one call, `heightField(heights, samples, cellSize)`; friction and layers are optional as before.
- **Names:** "height field" and "cylinder" as in Jolt, Unity and Godot; the builder-style setter follows
  `RigidBody`'s fields.
- **Units and conventions:** metres; Y up; the grid's first sample is the corner at the entity's position.
- **Per-frame calls:** none; the shape is made once when the body is created.
- **Cost:** making a height field is linear in its samples (about 4,200 for an area): named in the Javadoc, measured
  on the phone (performance below).
- **Internal state:** the engine copies the heights into Jolt; the caller's array may be reused once the body exists
  (documented).
- **Misuse:** `heights.length != samples²` → `IllegalArgumentException("height field: 4000 heights is not 65 × 65")`;
  a dynamic or kinematic height field → `IllegalArgumentException("height field: only STATIC bodies")`; a cylinder with
  `height < 2 × 0.02` or `radius <= 0` → the same kind of message naming the field.

## Data model
`RigidBody` gains `heights`, `heightSamples` and `cellSize` (serialised in prefabs only for `cellSize`; `heights` is
transient). `ShapeData` (internal) learns the two shapes; Jolt's settings objects are made and disposed inside
`physics.internal.Shapes`.

## Dependencies
xJolt 5.3.0.2 (`HeightFieldShapeSettings`, `CylinderShapeSettings`), already in the register. No new dependency.

## Lifecycle/resource ownership
The shape belongs to its body and is released when the body's entity is destroyed or its `RigidBody` removed, as
today. Height-field shapes are not shared between bodies (each area has its own heights).

## Error handling
Wrong sizes and types throw when the body is made (at the next physics step), naming the entity and the field, as
`RigidBody`'s other checks do. NaN or infinite heights are refused the same way.

## Performance considerations
- **Phone (release):** a height field of 65 × 65 made in at most 1.5 ms at worst over 10 makes (S3-10: 0.72 ms median,
  1.45 worst). Desktop under 0.5 ms.
- A capsule character walking on it costs no more than on a mesh of the same ground (compared in demo-physics).
- No allocation per frame; making one allocates Jolt's arrays only.

## Worked example
A barrel prefab:
```json
{ "components": { "RigidBody": { "type": "DYNAMIC", "shape": "CYLINDER", "radius": 0.35, "height": 0.9,
                                 "density": 300, "friction": 0.7 } } }
```

## Acceptance criteria
1. A ray straight down onto a height field gives the height of the triangle under it within 1 mm, at sample points and
   between them; casts and overlaps meet it.
2. The capsule character walks up 30° and 45° slopes made as a height field and is stopped by 60°, as on a mesh.
3. A ball and a box dropped from 5 m come to rest on it and fall asleep within 3 s.
4. A sphere of 0.1 m placed 0.3 m under the surface is back above it after one step (the inside, risk 1).
5. A cylinder stands on its end on flat ground; laid on its side on a 10° slope it rolls straight down and does not
   wobble off course by more than 0.2 m over 5 m.
6. The errors above are thrown with those messages.
7. A height field of 65 × 65 is made in at most 1.5 ms on the phone (release, three rounds of 10).
8. No xJolt type appears in `ember-physics`'s public API (architecture test).

## Tests
`HeightFieldTest` (rays, casts, rest, inside, errors, padding of odd sizes), `CylinderTest` (rest on end, rolling,
scale), the capsule slope cases added to `CapsuleCharacterTest`, `ShapeReaderTest` for `CYLINDER`. demo-physics's new
station for the phone numbers.

## Risks/open questions
1. **The inside.** Jolt's height field is a surface; whether it pushes a body below it back up depends on how deep it
   is and on back-face handling. If the test of criterion 4 fails, the task proposes either Jolt's `fast` (linear cast)
   for small parts, which ragdoll heads get anyway (F3-089), or a check after the step that lifts dynamic bodies found
   below the ground's height. The developer chooses if neither is clean.
2. **Padding to the block size** repeats the last row and column, so the collision reaches a few cells past the
   area's edge, flat, and overlaps the neighbour's ground there. Where the neighbour is loaded, a body could meet the
   flat strip instead of the neighbour's slope. The task either pads by marking the extra samples as "no collision"
   (Jolt has such a value) or picks samples per side that need no padding (F3-078's areas: 64 cells + 1); tested at an
   edge.

## Implementation notes (I3-830, 2026-12-18)
**What is where**
- `ember.physics`: `RigidBody.Shape.HEIGHT_FIELD` and `CYLINDER`; the fields `heights`, `heightSamples` and
  `cellSize`, and `RigidBody heightField(float[] heights, int samplesPerSide, float cellSize)`, which also makes the
  body static. `ShapeReader` checks both shapes; `BodyDrawing` draws the cylinder as two rings and four sides and the
  height field as its grid, at most 32 lines a side (every second, third … sample past that, the edges always).
- `physics.internal`: `ShapeData.Kind` has both shapes; `Shapes` makes the cylinder with a round edge of 2 cm (less
  for very small ones) and the height field with Jolt's block size 2; `GroundLift` gives height fields an inside;
  `PhysicsScene` skips the volume check for height fields and calls the lift after each step.
- `demo-physics`: a fourth scene, "Hills" (after Works, before Heap): `HillsScene`, `HillGround` (the heights, and the
  same ground as a mesh to compare), `CircleWalkerSystem` (three capsules walking round), `prefab.rolling-barrel` (the
  barrel model as a `CYLINDER`) and `model.hills`, drawn by `make_yard.py` from the same function.

**Decided on the way**
- **Padding (risk 2):** the samples beyond the given ones are Jolt's "no collision" value, so the ground ends at its
  last sample. Tested with 31 samples a side.
- **Block size 2, not Jolt's 4:** Jolt keeps heights in 8 bits within each block, and with blocks of 4 a ray met a
  sample 1.1 mm off on the test waves, past the 1 mm of criterion 1. Blocks of 2 keep it within 1 mm; they cost a
  little more memory. An odd count such as 65 is padded to 66.
- **The inside (risk 1):** Jolt's height field has no inside: a ball of 0.1 m placed 0.3 m under it fell away. The
  second proposal is built: after each step, `GroundLift` puts an awake dynamic body whose middle lies up to 1 m under
  a height field back on top of it (bottom of its bounds 5 mm above the surface) and takes away its downward speed. It
  keeps a copy of the heights, only for height fields that are not turned, and costs nothing without one. Capsules and
  kinematic bodies are left alone.
- A height field may also come from a prefab (its fields are public like `vertices`), though code is the usual way.
- A height field is refused for a trigger, with a mirrored scale, a cell size of 0 or less, fewer than 2 samples a
  side, a non-finite height (named by its index) and a size that does not match: "height field: 4000 heights is not
  65 x 65". A cylinder of 4 cm or less is refused.

**Checked**
- `HeightFieldTest` (7): rays at samples and inside cells within 1 mm of a triangle; sphere cast and overlap; crate,
  barrel hull, lying cylinder and flat box asleep within 3 s; a capsule walks up 30° and 45° and is stopped by 60°;
  the ball under the surface comes back up; an odd size ends at its last sample; the errors.
- `CylinderTest` (4): stands on its end at 0.45 m and sleeps; rolls 5 m down 10° and stays within 0.2 m of its line;
  scale; made from prefab data. `BodyDrawingTest`: the lines of both shapes, a large field thinned out.
  `PhysicsDataTest`: the new fields. The architecture test: no xJolt type in the public API.
- The whole `ember-physics` (140 tests) and `demo-physics` (15) pass.
- Desktop: Hills shown, barrels roll down the slope into the bumps, the walkers go round; making the ground 0.23 to
  0.45 ms median; 20 capsules a step 0.23 ms on it and 0.21 ms on the same ground as a mesh.
- Phone (release, Measure pressed three times; each makes the ground 3 × 10 times in a world of its own):

| | Measured | Budget |
|---|---|---|
| Median of 10, by round | 1.18, 0.98, 0.79 / 1.52, 0.92, 0.73 / 1.21, 0.91, 0.72 ms | — |
| Worst of 10, rounds 2 and 3 | 0.73 to 1.47 ms | 1.5 ms |
| Worst of 10, round 1 of each press | 3.21, 2.96, 3.43 ms; the scene's very first make 3.16 ms | 1.5 ms, **missed** |
| 20 capsules walking, a step | 0.55 to 0.59 ms on the height field, 0.48 to 0.55 on a mesh | no more than on a mesh, **5 to 8 % more** |

**Not met, for the developer**
- Criterion 7 is met by the later rounds only: one make in the first ten of each press takes about 3 ms. Most of a
  make is copying 66 × 66 heights into Jolt one native call at a time (xJolt has no bulk copy of floats); the slow
  first round repeats on every press, so it looks like the processor speeding up rather than code being loaded.
  F3-078 makes ground in steps of at most 2 ms while playing, and could fill the heights over two frames; that is
  where it would be fixed.
- Capsules cost 5 to 8 % more on the height field than on the same mesh (0.04 ms a step for 20).
- The developer accepted the 3 ms first make on 2026-12-18 and asked to go on.
