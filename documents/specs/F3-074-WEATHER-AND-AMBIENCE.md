# F3-074 — Weather and ambient effects

- Status: Implemented 2026-12-17 (I3-796); 600 particles at once miss the phone's processor budget (see the notes)
- Phase: 5
- Module / package: `ember-core` (`ember.particles`, `ember.render`, `ember.assets`)
- Depends on: F3-072 (environment files), F3-031 (particles), F3-013 (lights); Ember2D's F-039 as a reference
- Tasks: I3-796

## Goal
The air is not empty: dust in a hall, leaves in the wind, rain, snow, fireflies at night, torches that flicker and lamps
whose light can be seen. All of it is set in files.

## Scope
- **Particle effects as files,** `*.effect.json`, with hot reload.
- **Surrounding particles:** an effect that fills a box around the camera, for dust, leaves, rain, snow and fireflies.
- **Wind** that moves particles, with gusts.
- **`Flicker`** for point and spot lights. **`LightCone`** for lamps and windows.
- **Weather in environment files,** blended with them.
- **Fewer particles on weaker devices,** by quality tier and a setting.

## Non-goals
- Weather that changes by itself, forecasts, seasons, wet ground, puddles, snow that stays, lightning.
- Wind on plants, cloth and physics bodies. A game can read the wind.
- Particles that hit things, except that surrounding ones can stop at a height. Rain falls through roofs unless a zone
  or another environment takes it away.
- Simulating particles on the GPU.

## User-facing behaviour
```json
effects/rain.effect.json
{ "version": 1, "texture": null, "additive": false, "speed": [9, 11], "lifetime": [1.2, 1.5], "gravity": 0,
  "size": [0.02, 0.02], "colors": ["#c8d8e860", "#c8d8e860"], "stretch": 0.05, "windShare": 0.6 }

in env/storm.env.json
"air":  [ { "effect": "effect.rain", "amount": 600, "box": [16, 10, 16], "direction": [0, -1, 0] } ],
"wind": { "yaw": 120, "speed": 5, "gusts": 0.5 }
```
In a prefab: `"PointLight": { "range": 6 }, "Flicker": { "amount": 0.3, "speed": 7 }` is a torch, and
`"SpotLight": { }, "LightCone": { "length": 4 }` a street lamp.

| Comes with the engine | Looks like |
|---|---|
| `ember.dust` | slow specks in the light |
| `ember.leaves` | turning, carried by the wind |
| `ember.rain`, `ember.snow` | streaks; drifting flakes |
| `ember.fireflies` | dots that glow up and fade, wandering |

## API sketch
```java
// Happy path: nothing in code; the level's environment has the weather. Or by hand:
context.particles().surround("ember.snow", 400);          // replaces the surrounding effect of that name
context.particles().wind().set(3f, 0f, 1f);

public interface Particles {
    void surround(String effect, int amount);             // 0 takes it away over its lifetime
    void surround(String effect, int amount, Vector3 box, Vector3 direction);
    /** Metres per second; environments write it, a game may read or set it. */
    Vector3 wind();
    /** 0 to 1 of the amounts asked for; starts at 0.4 on Android and 1 on desktop. Bursts are not changed. */
    void setDensity(float share);
}
public final class ParticleEffect {                       // new fields
    public float windShare;                               // 0: wind does not move it, 1: fully
    public float wander;                                  // m/s of random drifting
    public float fadeIn;                                  // share of the lifetime
    public float floor = Float.NEGATIVE_INFINITY;         // dies at this height
}
@PublicApi public final class Flicker {
    public float amount = 0.3f, speed = 6f;               // share of the light's intensity, changes per second
    public float move;                                    // metres the light wanders; shadows of small things move
}
@PublicApi public final class LightCone {
    public float length = 4f, angle;                      // angle 0: the spot light's
    public final Color color = new Color(0, 0, 0, 0);     // alpha 0: the light's
    public float strength = 0.25f, softness = 0.6f;
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** words in the environment file. Torches and lamps are components beside their light.
- **Names:** what is seen. `surround` says what happens; the particles go with the camera.
- **Units and conventions:** metres, seconds; `amount` is how many are alive at once at density 1.
- **Per-frame calls:** `wind` gives one reused vector. No garbage.
- **Cost:** particles cost their number; the table below. `surround` with a new effect compiles nothing.
- **Internal state:** `wind` may be written; gusts are added inside.
- **Misuse:** unknown effects are named with those there are; more than the pool holds is logged once with both numbers.

## How it works
- **A box around the camera's focus point.** Particles that leave one side come in at the other, so the number stays the
  same and nothing is made or destroyed. When the camera jumps, the box is filled anew with particles of all ages.
- **The world stays still:** particles keep their place in the world when the camera moves, only their box moves.
- **Near the eye** they fade out, or a flake would cover the picture.
- **One draw call** for each texture and blending, as F3-031; surrounding particles are kept apart from the bursts'
  pool, so rain never takes the sparks' places.
- **Gusts** are smooth noise over time on the wind's speed and a little on its direction.
- **Flicker** is noise on the light's strength as drawn; the component's `intensity` is not changed.
- **A light cone** is a shell drawn additively, brightest where the line of sight goes through its middle, and fading
  along its length and in front of walls where the depth can be read. It is no shadow caster and no light.
- **Environment blends** fade amounts and wind. Two environments with the same effect share it.

## Data model
- Manifest type `effect` for `*.effect.json`; the fields are those of `ParticleEffect`, checked with all problems at
  once. The type `particle`, for libGDX's 2D files, stays as it is.
- Environment files: `air` (a list) and `wind`. Components `Flicker` and `LightCone`.
- `ParticleEmitter.effect` takes an effect file's ID as well as a defined name.

## Dependencies
No new libraries. `ember.render` blends the numbers and hands `air` and `wind` to `ember.particles` through `ember.app`,
as `ember.render` must not use `ember.particles`.

## Lifecycle/resource ownership
Surrounding effects end with the environment or the world. Files belong to their asset group.

## Error handling
Files as F3-072. Components: `LightCone` without a length or on an entity without a light and colour, negative amounts:
logged once with the entity's name.

## Performance considerations
| Phone, release, 1600 × 900 | Budget |
|---|---|
| 600 surrounding particles, processor | 0.4 ms a frame |
| the same, GPU | 0.8 ms |
| 10 flickering lights | 0.05 ms |
| 4 light cones on screen | 0.6 ms GPU |

Desktop draws up to 3000 surrounding particles in 1 ms of processor time.

## Worked example
`demo-viewer`: a key goes through dust, leaves, rain, snow and fireflies; torches and a lamp with a cone in its hall.
The platformer demos take their weather from here.

## Acceptance criteria
1. The five effects that come with the engine look right on desktop and phone, judged by the developer.
2. The number of particles stays at `amount` times density while the camera moves, turns and jumps.
3. Moving the camera does not drag particles along; none pops up in view.
4. Wind and gusts carry leaves more than rain, as their files say.
5. Changing an effect file shows at once; problems are reported as described.
6. Weather fades in and out with environments; the game's bursts are never dropped for it.
7. Flicker looks the same at any frame rate, stops in a paused game, and leaves the component unchanged.
8. Cones show no hard edge at walls on desktop and none at their sides anywhere.
9. Games without any of it draw the same pictures and cost the same as before.
10. The budgets hold. `gradlew build` passes.

## Tests
`SurroundTest` (2, 3, 6), `WindTest` (4), `EffectFileTest` (5), `FlickerTest` (7), an allocation test. By hand: 1, 8,
10.

## Risks/open questions
1. **Rain under roofs** is the most visible limit. **Proposed:** accept it, with a zone that takes weather away (an
   environment for the inside, shown by the game); a height map of the level from above could come later.
2. **Pictures for leaves and flakes** are made by a script. No download.
3. **No sound here:** loops for rain and wind are the game's, through `ember.audio`. **Proposed: yes.**

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Do not start before** I3-792 is done. I3-794 is not needed.

**Where things are**
- `Particles` and `ParticleEffect` in `ember.particles`, the pool and its simulation in `internal/ParticlePool`, the
  quads in `render/internal/BillboardDraw` through `BillboardSource`. The app joins the two in `EmberGame`.
- Ember2D's version: `documents/specs/F-039-DAY-WEATHER-SEASONS.md` in `D:\Coding\AI\ember-2d` (read only).

**Settled here**
- **Keys of an effect file:** pairs stand for two fields of `ParticleEffect`: `lifetime` and `speed` for min and max,
  `size` and `colors` for start and end, `spin` for min and max. All others have the field's name. A key left out has
  the field's default, and `"texture": null` is the soft dot, as today.
- **Names:** a file has the ID `effect.<name>` (a line in `ManifestTool`); the five of the engine are `ember.<name>`
  and always there. `define` with the name of a file or of one of the five is an error.
- **Colours** are used as in `ParticleEffect` today, without a change of space; only environment files turn theirs.
- **`count`** of an effect is for bursts; `surround` uses its `amount`.
- **The box's middle** is where the camera looks, half the box's depth in front of it. A camera jump is a move of more
  than half a box in one frame.
- **Time:** surrounding particles and `Flicker` use scaled time, as `ParticlePool` does, so a paused game stands still.
- **Density** starts at 0.4 on Android and 1 on desktop; `ember.app` sets it, as `ember.particles` does not know the
  platform. A game's setting is the game's to save.
- **`air` and `wind` by way of `ember.app`:** `ember.render` hands them out as plain numbers and names. No type of
  `ember.particles` in `ember.render`; the architecture test checks it.
- **`Flicker.move`** moves the light as drawn, not the entity's `Transform`.

**Budgets** are measured beside a game's load: S3-03 found that this phone slows down in small scenes.

## Implementation notes (I3-796, 2026-12-17)
**What is where**
- `ember.particles`: `Particles.surround`, `wind`, `setGusts`, `setDensity`; `windShare`, `wander`, `fadeIn` and `floor`
  of `ParticleEffect`. In `internal`: `SurroundPool` (the box around the camera), `EffectFile` and `EffectLibrary`
  (`*.effect.json`, the five built-in `ember.*` effects in `ember/effects/`), `Wind`, `QuadWriter`.
- `ember.render`: `Flicker`, `LightCone`. In `internal`: `LightConeDraw` with the shader `ember.light_cone`,
  `SmoothNoise`, `AirSink` (how `air` and `wind` of an environment reach the particles, joined by `EmberGame`).
- `demo-viewer`: W goes through the five effects, the level's lamps flicker, a spot light hangs with its cone; dusk has
  petals (an effect file of the demo's own) and wind, night has fireflies.

**Decided on the way**
- Of one effect, the game's `surround` goes before the environment's. A game's effects end with its scene, also when
  another scene is put on top.
- Particles come up within a second and go over their lifetime. One whose effect does not fade lives on in its place.
- The cone is worked out in the shader: the smallest angle to its axis along the line of sight. It has no fog. Until a
  copy of the depth exists, in the first frame, its near side is used. Its angle is the spot light's, else 30, at most 80.
- Flicker only takes light away, so `intensity` is the most a light gives.
- `setDensity` is 0.4 on Android and 1 on the desktop.
- Particles out of the picture are moved but not written.

**Checked**
- `SurroundTest`, `EffectFileTest`, `FlickerTest`, `EnvironmentFileTest`, `EnvironmentBlendTest`, allocation tests.
- By script before the demo was changed: 16 pictures of six games without the new things are the same as before.
- By pictures on the desktop: the five effects, the cone from outside, from above and from inside, against walls and
  sky, dusk and night with their air; no shader error in the logs.
- Desktop: 3000 surrounding particles 0.09 ms a frame of processor time (budget 1).
- Phone (release, 2408 x 1080 at 0.744, about 1600 x 900 pixels, a still camera, frames filled up with sky so that the
  GPU sets their length):

| | Measured | Budget |
|---|---|---|
| 600 in rain, processor | about 0.6 ms (ten spans of 300 frames: 0.48 to 0.66); 0.87 before the work on it | 0.4 ms, **missed** |
| 240, what a game asking for 600 gets on a phone | about 0.25 ms, worked out from it | 0.4 ms |
| 600 in rain, GPU | 0.1 ms (twice) | 0.8 ms |
| 4 cones | 0.3 ms (twice) | 0.6 ms |
| 10 flickering lights | 0.03 ms at most (one takes 0.0006 to 0.0032 ms) | 0.05 ms |

  The phone ran its processor at 1.36 GHz, about half of what it can, because the frame leaves it idle. The demo held
  60 FPS with the 600.
- **Open:** the 600 in 0.4 ms. The next step would be to let the vertex shader turn the quads.

**Deviations**
- The spec's rain example has no `spread`, and the default of 180 would fly all ways; the engine's rain has 1.5.
- The leaf's picture is made in code, not by a script; snow uses the soft dot.
- `setGusts` and `density` were added to `Particles`.
- The environment panel keeps `air` and `wind` when it writes JSON, but has no controls for them.
