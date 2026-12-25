# F3-160 — Materials with textures, and where they come from

- Status: Implemented 2026-12-25, approved by the developer 2026-12-23 with the proposed defaults; the result is not
  reviewed by the developer yet
- Phase: 10
- Module / package: `tools/asset-tools`, `ember.assets`, `ember.render`, editor
- Depends on: F3-011, F3-107 (material editor), F3-154
- Tasks: I3-1670

## Goal
Walls, metal and cloth look like what they are, and a new material is made in a minute without a line of code.

## Scope
- **Texture sets:** colour, normal, and one picture for occlusion, roughness and metal (glTF's order). `material.json`
  names a folder, and the importer finds the files by the endings that are common (`_Color`, `_NormalGL`, `_ORM`, ...).
- **Import checks:** size a power of two, at most 4096; colour textures read as sRGB and the others not; a DirectX
  normal map is found by its ending and turned; missing tangents are made.
- **Compressed on the graphics card:** the importer writes BC7 and BC5 with small copies into a KTX file, which the
  engine reads itself. The pictures stay in the project as the source.
- **Detail and wear:** `ember.pbr` gets a second, small normal map, a mask that blends in a second set (rust, dirt), and
  laying textures by world place (triplanar) for walls without texture coordinates.
- **PBR decals:** decals that change roughness and normal, for bullet holes and puddles.
- **Editor:** a folder of pictures dropped on the asset browser becomes a material; its panel shows ball, cube and
  cloth in the open map's light. Page `guide/editor/materials.md`.

## Where the content comes from
| For | Proposed | Without a download? |
|---|---|---|
| Surfaces (about 12) | Baked by a Blender script from procedural materials, as the demos' models are made by script today | Yes |
| Skies (3, `.hdr`) | Rendered by Blender's own sky | Yes |
| Level parts, props, weapons | By script in Blender, with rounded edges and baked normals | Yes |
| **People** | **Open, see below** | Not in good quality |

## Non-goals
Skin, hair and eye shading, displacement, streaming of textures.

## Performance
A texture set of 2048 takes at most 12 MB on the graphics card. Loading 12 sets: at most 1 s. The extra features cost
nothing for materials that do not use them.

## Fallback
On `LOW_POLY` and on phones the pictures are read as they are, at half size, and only the colour, normal and
occlusion-roughness-metal textures count.

## Acceptance criteria
1. A folder with three pictures becomes a material in the editor and looks as in Blender under the same sky.
2. A wrong size, a DirectX normal map and a missing file are each named with what to do.
3. Compressed and source pictures differ by less than a set error, for colour and for normals.
4. The dozen surfaces and three skies are made again by one command and give the same files.
5. The Android demos still load and look the same.

## Tests
`TextureSetTest` (2), `KtxTest` (3), picture tests (1), the editor check part `materials` (1), the Android builds (5).

## Risks and questions
- **Question 1, people:** what do the soldiers look like? The KayKit figures are low-poly and would look out of place.
  (a) **Proposed:** armoured figures with helmet and mask, built by script on the dummy's skeleton. No download, no
  faces, and all clips fit. (b) A free human model made with a tool such as MakeHuman; it has to be downloaded, and its
  licence and size are put before the developer first. (c) The Synty pack: it must never be committed, so the public
  repository could not build the demo.
- **Question 2:** compressing to BC7 needs an encoder. **Proposed:** a small one of our own for the simplest mode, in
  the tools; a library would need an ADR.

## Implementation notes (I3-1670, 2026-12-25)
**Made.** In the engine: `KtxFile`, `SurfaceData` and `TextureSets` (`ember.assets.internal`), the shaders `ember.surface`
and `ember.surface_worn` (`surface.glsl`), `DecalStyle.material`. In `tools/asset-tools`: `TextureSet` (finding and
checking), `TextureBlocks` (BC7 mode 6 and BC5), `TexturePacker`, `SurfaceMaker` with `make_surfaces.py`, and the tasks
`packTextures` and `makeSurfaces`. In the editor: a dropped folder becomes a material; the material's panel has a cloth.

**Deviations**
1. `ember.pbr` got nothing new. The pictures belong to two shaders of their own, so that every other material costs what
   it did: `ember.surface` (one set, small normals, laying by place) and `ember.surface_worn` (a second set by a mask;
   it reads eight pictures, and `LOW_POLY` draws it as `ember.surface`).
2. The material names its pictures one by one; no folder is named in it. The importer writes them.
3. Tangents are not made on import: without them the shader finds the axes from the texture coordinates.
4. Of a set of 2048 the picture for occlusion, roughness and metal is packed at half the size. So a set takes 12.0 MB
   with all smaller copies.
5. The packed files are not in the repository (`.gitignore`): `gradlew packTextures -Pgame=...` makes them from the
   pictures, as the import does. Without them the pictures are read. They are left out of Android apps.
6. The surfaces are not baked from Blender's materials, whose noise does not repeat without a seam. The script computes
   them with Blender's numpy as reliefs, from which normals and occlusion are read.
7. The pictures are 1024 x 1024: 24 MB for twelve surfaces, two marks and three skies. They are in `demos/demo-tps`.
8. Level parts, props, weapons and people are made with the demos that need them (I3-1700, I3-1710).
9. A decal is a lit, half transparent surface over the wall; the wall's own roughness is not changed under it.

**Checked** (`gradlew :demos:demo-shaders:desktop:runSurfaceChecks`, also with `-Ptier=LOW_POLY`; all passed)
| Criterion | Result |
|---|---|
| 1 | Balls of brick, steel, tiles and rust against Blender's picture under the same sky: 3.8, 5.4, 2.8 and 2.2 of 255 off on the mean. In the editor the part `materials` drops three pictures and opens the material on ball, cube and cloth |
| 2 | `TextureSetTest`: size, too large, DirectX (turned, and said so), missing colour, missing others |
| 3 | `KtxTest`: colours 1.6 of 255 off (limit 3), normals 0.8 (limit 1.5). On the screen packed and unpacked pictures differ by 0.15 of 255 |
| 4 | `gradlew makeSurfaces` run twice: every file the same, byte by byte. It takes 31 s |
| 5 | The nine pictures of `demo-shaders` on `LOW_POLY` are the same files. The Android apps are built; **not looked at on a phone** |

By place and by texture coordinates a wall looks the same on all six sides (0.00 of 255).

**Time.** With the 14 sets of `demo-tps` a game is on the screen after 625 ms, without any assets after 527 ms; so
they take about 0.1 s (budget 1 s). Read from the unpacked pictures it is 1339 ms.
