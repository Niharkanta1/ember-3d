# F3-160 — Materials with textures, and where they come from

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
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
