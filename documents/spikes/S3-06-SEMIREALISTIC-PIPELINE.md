# S3-06 — The semirealistic pipeline on the desktop

- Time box: 3 days
- Phase: start of Phase 10
- Related spec/ADR: ADR3-001, ADR3-004, ADR3-011, F3-011, F3-013, F3-014, F3-083
- Status: planned 2026-12-23; not reviewed by the developer yet

## Question
Which way of lighting do we take on the desktop, and does all of it fit into 8 ms of GPU time at 2560 x 1440 on the
reference PC? One answer, with numbers.

## Why it is open
- Today's shaders have fixed slots: 4 directional, 8 point and 4 spot lights per object on `SEMIREALISTIC`. A hall with
  60 lamps does not fit, and a large floor gets only the nearest ones.
- gdx-gltf 2.3.0 brings `CascadeShadowMap` and `IBLBuilder`. The engine has never used them with its own shaders.
- The scene target is RGBA8, so nothing can be brighter than white.
- Ambient occlusion needs depth and normals before the light is known. Today there is no pass for them.

## Approach
A throwaway module, `demos/spike-s3-06` (`core`, `desktop`), without changes to the engine's modules and without a
download. The scene: a hall with a yard, 300 objects, 1.5 million triangles, 10 skinned characters, 60 point and 8 spot
lights that move, one sun. Materials with normal, roughness and metal textures come from a script.

| Way | What it is |
|---|---|
| A Forward, as today | Fixed slots per object, 8 point lights; the base to compare with |
| B Clustered forward | The view is cut into blocks (16 x 9 x 24). The CPU lists each block's lights in textures, and one shader reads them |
| C Deferred | Colour, normal and roughness go to targets first, then the light is worked out for each pixel |

Each with a cascaded shadow map (4 maps of 2048), ambient occlusion at half size, light from a sky cube, an `RGBA16F`
target, bloom and tone mapping. B also with 4x MSAA, which C cannot use cheaply.

**Where:** the reference PC (RTX 4070, Ryzen 7 7800X3D, 2560 x 1440). The processor's own small Radeon at 1280 x 720
stands for weak computers; its numbers are only written down. No other program that uses the graphics card may run, and
times come from GPU timers, as frame rates say nothing on this card.

**Success**
- One way draws the scene with everything on in at most 8 ms of GPU time and 4 ms of CPU time (median; 99% below 1.5
  times that).
- 60 lights cost at most 2 ms more than 8.
- Toon, custom shaders (F3-011), skinning, instancing and transparent things still have a way to be drawn. For each
  way it is written down what of this would have to change.
- Pictures side by side show no light that jumps at the edges of blocks or cascades.

## What it decides
- F3-156: which way is built. **Expected: B.** It keeps the engine's shaders and materials, transparent things and MSAA.
- The share of the 8 ms that each of F3-153 to F3-158 gets.
- An ADR (ADR3-015) with the choice, as it changes `ARCHITECTURE.md`, section Frame.

## Out of scope
Ray tracing, global illumination, Vulkan, compute shaders (GL 3.3 has none), the phone.

## Finding
Not run yet.
