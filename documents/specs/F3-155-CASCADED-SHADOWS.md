# F3-155 — Shadows near and far, and shadows of lamps

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-013, F3-073
- Tasks: I3-1620

## Goal
Shadows are sharp at one's feet and still there at 150 m, and a torch in a dark hall casts them too.

## Scope
- **Cascades for the sun:** 2 to 4 maps, split by distance, fixed to texels so that edges do not swim, with a soft
  change from one to the next. The far ones are drawn every second frame when the sun stands still.
- **Spot lights with shadows:** `castsShadows` on `SpotLight`; an atlas of 4096 with up to 8 places, given to the lights
  that matter most on the screen.
- **Point lights with shadows:** up to 2, six places each, at `HIGH` only.
- **Softness by distance:** sharp where the thing touches the ground, softer away from it.
- **Contact shadows:** a short search in the depth picture for the last 20 cm, which maps miss.
- Settings per `GraphicsLevel`; the editor draws the cascades in colours on request; `guide/editor/environment.md`.

## Non-goals
Shadows of transparent things in colour, shadow volumes, ray tracing.

## API sketch
```java
// new in Lighting
public int cascades;                                     // 0: by graphics level
public float cascadeSplit = 0.7f;                        // 0 even, 1 mostly near
public float contactShadows = 0.2f;                      // metres, 0 is off
// new in SpotLight and PointLight
public boolean castsShadows;
public float shadowImportance = 1f;
```

## Performance
Four cascades of 2048 and 8 spots: at most 1.8 ms GPU and 1.2 ms CPU with 300 casters. Things outside a cascade are not
drawn into it.

## Fallback
`LOW_POLY` keeps the one map of F3-013. `castsShadows` on lamps does nothing there; F3-167
measures the shadow of one lamp on the phone.

## Acceptance criteria
1. A walk and a slow turn show no swimming edges; judged on a difference of pictures with the camera moved by one texel.
2. At the border of two cascades no line can be seen, on flat ground and on a wall.
3. The gap between a thing and its shadow is at most 1 cm at 3 m, for boxes, people and walls (as in F3-077).
4. With 20 lamps that want shadows, the 8 that matter most get them, and none flickers between having one and not.
5. Skinned, instanced and cut-out models cast the right shadow in all of them.

## Tests
`CascadeTest` (splits, fixed to texels), `ShadowPlacesTest` (4), picture tests (2, 3, 5), a run (1).

## Risks and questions
- The engine's bias was tuned for one map (F3-073). Each cascade needs its own, by the size of its texels.
- **Proposed default:** gdx-gltf's `numCSM` shader part is replaced by ours, as it has no soft change and no bias of
  its own.
