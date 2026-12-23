# S3-06 — The semirealistic pipeline on the desktop

- Time box: 3 days
- Phase: start of Phase 10
- Related spec/ADR: ADR3-001, ADR3-004, ADR3-011, F3-011, F3-013, F3-014, F3-083
- Status: run 2026-12-23 on the reference PC; finding accepted by the developer 2026-12-23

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
**B, clustered forward.** With 68 lamps and everything on it takes 1.6 ms of GPU time, and 2.1 ms with 4x MSAA. It is
as fast as C or faster up to 68 lamps, and keeps the engine's shaders. Decided in ADR3-015.

Measured 2026-12-23: RTX 4070, driver 617.42, 2560 x 1440, no game beside it; 352 things, 1.76 million triangles, 10
skinned figures; a camera run of 300 frames, three rounds in turn, which agree within 0.02 ms.

| Way | GPU median | GPU 99% | Shadow | First pass | Occlusion | Light | Post | CPU median | CPU 99% |
|---|---|---|---|---|---|---|---|---|---|
| A, 8 lamps | 1.41 | 1.66 | 0.50 | 0.11 | 0.31 | 0.39 | 0.11 | 0.30 | 0.51 |
| A, 68 lamps (most are missing) | 1.46 | 1.64 | 0.51 | 0.11 | 0.31 | 0.42 | 0.11 | 0.41 | 0.56 |
| **B, 8 lamps** | 1.43 | 1.60 | 0.50 | 0.11 | 0.31 | 0.40 | 0.11 | 0.27 | 0.39 |
| **B, 68 lamps** | 1.57 | 1.78 | 0.51 | 0.11 | 0.31 | 0.54 | 0.11 | 0.40 | 0.66 |
| B, 256 lamps | 2.06 | 2.24 | 0.51 | 0.11 | 0.31 | 1.02 | 0.11 | 0.75 | 1.10 |
| B with 4x MSAA, 8 lamps | 1.90 | 2.12 | 0.51 | 0.34 | 0.31 | 0.64 | 0.11 | 0.26 | 0.35 |
| **B with 4x MSAA, 68 lamps** | 2.07 | 2.36 | 0.51 | 0.34 | 0.31 | 0.81 | 0.11 | 0.39 | 0.55 |
| C, 8 lamps | 1.51 | 1.62 | 0.51 | 0.41 | 0.31 | 0.20 | 0.11 | 0.24 | 0.31 |
| C, 68 lamps | 1.64 | 1.76 | 0.51 | 0.41 | 0.31 | 0.31 | 0.11 | 0.37 | 0.49 |
| C, 256 lamps | 2.05 | 2.20 | 0.51 | 0.41 | 0.31 | 0.71 | 0.11 | 0.74 | 0.98 |
| Every pixel asks all 68 lamps | 2.17 | 2.46 | 0.51 | 0.11 | 0.31 | 1.15 | 0.11 | 0.42 | 0.55 |

All in ms. Light includes sky, glass and the MSAA resolve.

**Against what was asked**
- 8 ms GPU and 4 ms CPU: 1.6 and 0.4 (B, 68 lamps). 60 lamps more cost 0.14 ms, at most 2 were allowed.
- MSAA 4x costs 0.5 ms. Making the lists takes the CPU 0.15 ms for 68 lamps and 0.51 ms for 256.
- Occlusion with its first pass costs 0.42 ms, but takes 0.26 ms off the light pass, which draws each pixel once.

**What must change in the engine**

| | A | B | C |
|---|---|---|---|
| PBR, toon, terrain | nothing | the loop over lamps in `lights.glsl` | each writes targets; toon steps go to the light pass |
| A game's own shaders | nothing | nothing, if they use that chunk | rewritten: they may no longer decide their colour |
| Skinning, instancing | nothing | nothing | nothing (they only move vertices) |
| Transparent things | nothing | the same shader | a forward way with lists besides |
| MSAA | works | works | every sample would have to be lit |

This table comes from reading the engine's shaders. The spike tried skinning, glass and PBR, not toon or instancing.

**Pictures**
- **B is right:** at five places, with 68 and with 256 lamps, its picture is the same in every pixel as one in which
  each pixel asks every lamp. So no light can jump or be cut off at the edge of a block.
- **A is not enough:** with 8 lamps it is the same as B; with 68 the big floor loses most of its lamps, and 9 to 26% of
  the pixels differ visibly.
- **C looks like B:** on average 0.1 to 0.2 of 255 apart, at most 20, from the rounding of its targets.
- No line is seen where one cascade changes into the next, at the five places.

How it was built: one module, `demos/spike-s3-06`, instead of `core` and `desktop`, without the engine's renderer, so
only the ways of lighting differ. It draws into a hidden target. The small Radeon could not be chosen without changing
a setting of Windows and is not measured.

**What the numbers do not say:** the scene has little hidden behind other things, four materials, and shaders with
nothing else in them. Shadows of lamps, probes, contact shadows and automatic exposure are not in it, nor the engine's
own work per object. So the limits of F3-153 to F3-158 (7.9 ms together) stay as they are, as limits and not as aims.

**For F3-156:** with 256 lamps in one hall a block holds up to 71, more than the 32 the spec allowed. The lists need no
limit for each block, only one for all together; the spec is changed.

## A dark scene (2026-12-23, asked for by the developer)
Can the planned pipeline draw a night with mood, as Unity and Godot do? **Yes, with two things that no spec had: they
are now in F3-166.**
`gradlew :demos:spike-s3-06:run -Pdo=night` draws a ruined temple: moon, 33 lamps, wet stone, fog, 4x MSAA. Every model
and texture is made by script. Bottom right is the same view without fog.

![Night](S3-06-night.jpg)

2560 x 1440, 300 frames of one still view, three rounds: 2.50 ms of GPU time with fog, 1.60 ms without.

| Asked for | Today | Planned |
|---|---|---|
| Sky and sun as a light | Sky of three colours or a picture; the sun lights and casts shadows | F3-153, F3-154 (`.hdr`) |
| Light from around | Two colours, from above and below | F3-154: from the sky and from rooms |
| Reflections | None | F3-154: probes |
| Fog by distance | From a start to an end with an exponent, and fog on the ground | nothing more needed |
| Bloom, grading, vignette | Yes, without values above white | F3-153 |
| Exposure, tone mapping | Exposure only | F3-153 |
| Global and local settings | Yes: environment files and areas (F3-124), which blend | the new values join them |
| Linear light | Yes, in each shader; turned to screen colours at its end, and fog comes after that | F3-153: turned once, after fog and tone mapping |
| **Fog that lamps and moon light up** | **Only cones for lamps (F3-074)** | F3-166 |
| **Moon, stars, clouds** | **Only as a picture** | F3-166 |

- **Lit fog** marches 40 steps along each ray at half size and asks the cascades and the lists of lamps (B). It cost
  0.9 ms. Lamps shine through walls in it, until they cast shadows (F3-155).
- **Wet ground** was made in the shader; F3-160's mask for a second set of textures can do it.
- **What the picture hides:** the probe holds one place, so reflections far from it are off; the camera stood still, so
  crawling fog or sparkle was not looked for.
