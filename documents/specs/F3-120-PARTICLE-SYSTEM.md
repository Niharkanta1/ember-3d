# F3-120 — The particle system

- Status: Implemented 2026-12-23
- Phase: 7
- Module / package: `ember-core` (`ember.particles`), `ember-physics`
- Depends on: F3-031, F3-074
- Tasks: I3-1241; needs nothing of the editor
- Requirements: ED-220 to 225, 229 to 235

## Goal
Fire with smoke, sparks that bounce and light up, explosions in several waves: whole effects described in one file and
played with one call.

## Scope
- **An effect has emitters.** Each has a delay, length, loop, a rate and bursts, a limit of particles, and modules. An
  emitter plays in the world or moves with its source.
- **Shapes:** point, ball, half ball, cone, box, ring, line, surface of a model; from the edge or the whole.
- **Over a particle's life:** size, speed, turn, colour, alpha, by curves and gradients; start values between two
  limits.
- **Forces:** gravity, drag, wind (today's), turbulence, swirl round an axis, pull to a point.
- **Collision:** with a plane, the ground's height, `ember.collision`, or physics by rays; bounce, slide, stick or die.
  Rays are spread over frames, with a limit for all effects together.
- **Events:** at birth, hit and death an emitter starts another one of the effect, a decal, or a sound.
- **Drawing:** facing the camera, stretched along the way, flat, upright, or a small model as instances; pictures from a
  sheet, played over life or at random; additive or alpha; soft edges through the scene's depth where the tier has it;
  sorting from far to near for alpha emitters that ask for it; the scene's fog, and its light if asked for.
- **Lights:** an emitter may light its place with one point light, within the light limit.
- **Limits:** the effect's priority, a distance beyond which it stops, less for lower tiers; unseen effects age without
  being drawn. When the pool is full the least important ends first.
- **What exists stays:** `burst`, `emit`, `define`, `surround`, `ParticleEmitter` and version 1 files work as they do. A
  version 1 file is an effect with one emitter.

## Non-goals
Fluids, particles that push bodies, particles on the GPU (ED-234: could, only after measuring on desktop).

## API sketch
```java
int fire = context.particles().play("effect.campfire", x, y, z);           // a handle, 0 if it was not started
context.particles().play("effect.blast", position, direction);
context.particles().move(fire, x, y, z);
context.particles().stop(fire);                                            // no new particles; the living ones end
boolean alive = context.particles().isPlaying(fire);

@PublicApi public final class EffectSource {                               // component; follows its entity
    public String effect; public boolean playing = true; public float speed = 1f; public float scale = 1f;
    public final Vector3 offset = new Vector3();
}
```
```json
{ "version": 2, "priority": 1, "maxDistance": 40, "emitters": [
  { "name": "flames", "rate": 30, "shape": { "type": "cone", "radius": 0.3, "angle": 10 }, "lifetime": [0.5, 0.9],
    "speed": [1, 2], "size": { "curve": [[0, 0.2], [0.3, 0.5], [1, 0]] },
    "color": { "gradient": [[0, "#fff2b0"], [0.4, "#ff8a2a"], [1, "#40201000"]] }, "blend": "additive", "soft": 0.3 },
  { "name": "sparks", "bursts": [[0, 12]], "gravity": 9.8, "collide": { "with": "ground", "bounce": 0.4 },
    "onHit": { "decal": "scorch" } } ] }
```

## API review
- **Happy path:** one call with an asset's ID and a place, or a component on an entity.
- **Names:** effect, emitter, burst, rate: as in F3-031, Unity and Godot. `ParticleEffect` stays the name of the old
  single emitter.
- **Units:** metres, seconds, degrees; curves over 0 to 1 of a life.
- **Per-frame calls:** `play`, `move`, `stop`; none allocates. Handles are numbers with a generation, so an old one is
  harmless.
- **Cost:** collision with physics is said to cost a ray.
- **Misuse:** an unknown effect is a warning once and handle 0; a circle of emitters starting each other is refused when
  the file is read.

## Performance
Particles are arrays of floats on the CPU, moved in one pass an emitter; curves are read from tables of 32 steps.
Limits: 2 000 particles within 1.5 ms on the phone, 20 000 within 2 ms on desktop; at most 64 rays a frame on the
phone. This task measures first (F3-074 found 600 weather particles over its budget on the phone) and writes the true
limits here.

## Acceptance criteria
1. Every old effect and demo looks and behaves as before (pictures and golden numbers).
2. A campfire, a blast in three waves with bouncing sparks and scorch marks, a portal with swirl, and falling leaves,
   all from files, in `demo-shaders`.
3. Smoke does not cut hard into the ground on tiers with soft edges.
4. The same seed gives the same particles; pausing holds them.
5. A step with 2 000 particles and events makes no garbage.
6. The measured budgets.

## Tests
`EffectFileV2Test`, `EmitterShapeTest`, `CurveTableTest`, `ForceTest`, `ParticleCollisionTest`, `ParticleEventTest`,
`EffectHandleTest`, `ParticlePriorityTest`, allocation test and benchmark.

## Risks and open questions
Overdraw, not counting, is what slows phones: large smoke clouds. The editor's preview shows it (F3-122).

## Implementation notes (2026-12-23)
**Built**
- `Particles` got `play`, `move`, `follow`, `stop`, `remove`, `isPlaying`, `effects`, `effectParticles` and
  `collideWith`; new are `EffectSource`, `EffectSourceSystem` and `ParticleCollider`. Inside, `EffectPool` runs the
  effects beside the old pool, which is as it was; `EffectReader` reads version 2.
- `ParticleWalls` (`ember.scene3d`) and `ParticlePhysics` (`ember-physics`) are what particles may hit.
- `GraphicsSettings` has `particles`, `particleShare`, `particleRays` and `softParticles`. Soft edges have a shader of
  their own (`ember.particle`); lights and copies of models come to the renderer through `EffectSink`.
- `demo-shaders`, key E: campfire, blast, portal and leaves, all from files. Guide: `guide/02`, section 12.

**Deviations**
- The keys follow the sample, with more of them; the guide lists all. `onHit.decal` names a texture, or an object with
  its size, lifetime and colour.
- Without a terrain the ground is flat at the height where the effect was played.
- An emitter that others start makes its bursts at each event and does not start by itself.
- `lit` gives a cloud one tint from the sky and the sun, not from lamps near it.
- Effects under another scene, such as a pause menu, wait for it to go; the old particles are cleared as before.
- Lights and copies of models are one frame behind the particles.

**Measured**
- Desktop: 20 000 particles take 0.4 ms to move and write.
- **Phone (RMX3461): 2 000 particles take 2.0 ms (0.8 to move, 1.3 to write), not the 1.5 ms of the goal.** The demo
  held 60 frames a second with 2 000 particles, and with all four effects. The limit stays at 2 000.
- Sixteen rays a frame are enough for 200 particles at a wall without one getting through (`ParticleCollisionTest`).

**Checked:** criterion 1 by all pictures of `demo-shaders` (the same as of the commit before, to the pixel) and the old
tests; 2 and 3 by pictures on desktop, 2 on the phone too; 4 by `ForceTest`; 5 by `EffectsAllocationTest`; 6 above.
