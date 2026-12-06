# ADR3-001: libGDX with gdx-gltf as the base

- Status: Accepted (the developer's choice, 2026-11-29)
- Date: 2026-11-29

## Context
Ember3D must make low-poly games on desktop and Android, and semirealistic shooters on desktop. Ember2D's code is
Java on libGDX. Reusing it needs the same stack.

## Decision
- **Base:** Ember3D is built on libGDX (the same 1.14.x line as Ember2D).
- **Models:** gdx-gltf for glTF 2.0 loading, PBR shading, image-based lighting, shadows and skeletal animation.
- **Rendering:** Ember3D wraps gdx-gltf behind a small API in `ember.render`. Games use entities and asset IDs, not
  `SceneManager` directly.

## Alternatives
1. **LWJGL3 with a custom renderer:** modern OpenGL and Vulkan, but loses Android, and libGDX's asset, audio and
   input layers would be rewritten.
2. **jMonkeyEngine:** a complete 3D engine with its own editor, but little Ember2D code transfers and Ember3D would
   be a layer on another engine.

## Consequences
- **Reuse:** the ten engine-generic Ember2D packages carried over unchanged and pass their 294 tests (`TRANSFER.md`).
- **Desktop GL:** semirealistic features need GL 3.3+ on desktop (gdx-gltf supports it).
- **Android:** phones use OpenGL ES 3.0.
- **Version check:** gdx-gltf's version must match libGDX 1.14; spike S3-01 checks it before it enters the register.
- **Source (S3-01, accepted 2026-12-04):** gdx-gltf 2.3.0 is not on Maven Central. It comes from JitPack, through an
  exclusive repository filter in `settings.gradle` that lets JitPack serve `com.github.mgsx-dev.gdx-gltf` and nothing
  else. Its shaders are vendored as chunks (ADR3-011).

## Risks
- **gdx-gltf is a community library:** if it lags libGDX, Ember3D pins or vendors it, and an ADR records that.
- **Lighting limits:** gdx-gltf's forward lighting limits lights per object; the semirealistic tier may need
  clustered or deferred lighting (S3-06).
