# F3-124 — Environment, lights and post effects as data

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-core` (`ember.render`, `ember.scene3d`), `ember-editor`
- Depends on: F3-014, F3-072, F3-073, F3-107
- Tasks: I3-1155
- Requirements: ED-250 to 258

## Goal
The mood of a map, from fog to bloom, is made in the editor and kept in a file, without Java.

## Scope
- **Environment files, version 2:** a `"post"` list is added to sky, sun, ambient, fog and shadows. Version 1 loads as
  it is. Showing an environment sets its effects; blending two fades those they do not share by their strength.
- **Bloom** is today's `ember.glow` (threshold, softness, intensity, radius), shown in the editor as "Bloom". What
  glows by itself is a material's emissive colour above the threshold.
- **Own effects:** every shader asset with the feature `post` appears in *Add effect*, with its parameters, whether
  written by hand or by a graph (F3-119).
- **Java** can still add effects. They run after the environment's list and are not touched by it.
- **Tiers:** each entry may name the lowest tier or graphics level it runs at. `GraphicsSettings` stays above it.
- **Environment panel:** all values with live preview; the sun turned by dragging in the view; the list of effects with
  order, switches and milliseconds on this PC.
- **Lights** as map objects: point, spot and directional, with range and cone drawn and dragged; flicker; how many
  lights reach the object that is lit by most.
- **Areas:** a box or ball in a map with an environment and a blend distance. An `EnvironmentAreaSystem` blends by the
  camera's or the player's place; the higher priority wins.
- **Day and night (could):** an environment file with a time line of others.

## Non-goals
HDR, tone mapping, SSAO, depth of field, motion blur, light probes: Phase 10.

## API sketch
```java
renderer.environment().show("env.cave", 2f);                 // as today; now with its post effects
@PublicApi public final class EnvironmentArea {              // component
    public String environment;
    public final Vector3 halfSize = new Vector3(5, 5, 5);
    public float blend = 3f; public int priority;
}
new EnvironmentAreaSystem(world, renderer.environment(), camera);
```
```json
"post": [ { "shader": "ember.glow", "threshold": 0.8, "intensity": 0.7 },
          { "shader": "shader.heat-haze", "strength": 0.3, "from": "HIGH" } ]
```

## API review
- **Happy path:** a map names an environment; nothing else. **Per-frame calls:** the area system, no allocation.
- **Misuse:** an unknown shader or parameter names file and entry; the rest of the list runs. A game that calls
  `postEffects().clear()` clears only its own.

## Performance
On the phone bloom, grading and vignette together stay within today's cost for the same effects. Blending costs no more
than 0.05 ms.

## Acceptance criteria
1. Fog, sun and bloom changed in the panel show at once, and the same in the played game after saving.
2. An own scanlines effect is added, moved before bloom, and saved, without Java.
3. Walking into a cave area blends fog and grading within its distance, and back.
4. Existing environments, and games that add effects in Java, look the same as before.
5. The panel shows which effects the phone leaves out.

## Tests
`EnvironmentFileV2Test`, `PostListBlendTest`, `EnvironmentAreaSystemTest`, `TierFilterTest`, allocation test, pictures
in
`demo-shaders`.

## Risks and open questions
Two environments with the same effects in another order cannot be blended smoothly. *Proposed:* the new order is taken
at once, the strengths fade.
