# F3-114 — Sculpting terrain

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`
- Depends on: F3-107, F3-113
- Tasks: I3-1220
- Requirements: ED-160 to 163

## Goal
From a flat square to a valley between mountains in ten minutes.

## Scope
- **New terrain:** size (64 to 512 m), spacing, height range, a first height or noise. Changing the size later keeps
  what fits.
- **Brushes:** raise and lower (Ctrl turns round), smooth (Shift), flatten to the height under the first click, set a
  height, noise, ramp between two points, erase to the first height. Size F, strength Shift + F, as in Blender; edge
  soft to hard; round or square.
- **Stamps:** mountain, hill, ridge, crater, valley, plateau: made by formulas with size, height, turn, seed and
  roughness, previewed before the click; added, or taking the higher or lower of both. Own stamps from greyscale
  pictures.
- **Erosion (should):** rain over a chosen area or all, with rounds and strength; it runs on a thread with a bar, and is
  one undo step.
- **Heights from and to a file:** 16-bit PNG or RAW, with the lowest and highest height.
- **Seen while working:** the brush's outline on the ground, height and slope under the pointer, lines of equal height,
  and too steep places coloured for a chosen character.
- Objects on the ground follow it when *Keep on ground* is ticked, in the same undo step.

## Non-goals
Free 3D sculpting, layers of heights that stay apart.

## Design sketch
```java
interface HeightBrush { void apply(HeightField field, float x, float z, float size, float strength, float seconds); }
final class HeightBlockEdit implements Edit { int x, z, width, depth; short[] before, after; } // only the touched block
```
Brushes and stamps are pure functions on heights, tested without a window. Chunks touched by a stroke are uploaded again
each frame; collision and navmesh follow when the button is let go.

## Performance
A brush of 20 m is seen within 33 ms, one of 100 m within 60 ms (EQ-02). Undo of a stroke within 50 ms. 200 strokes keep
within 256 MB.

## Acceptance criteria
1. Each brush and stamp gives the same heights for the same strokes (golden numbers), and undo gives the first back.
2. No edge or step where strokes cross chunks.
3. A mountain of 80 m on 512 m, smoothed and eroded, is walked up in play mode by its ramp.
4. Heights written to PNG and read again agree within one step.

## Tests
`HeightBrushTest`, `StampTest`, `ErosionTest` (mass is kept, same for a seed), `HeightPictureTest`,
`HeightBlockEditTest`, a scripted run with times.

## Risks and open questions
PNG with 16 bits is not read by libGDX's `Pixmap`. *Proposed:* the Java desktop's own `ImageIO`, which the editor may
use; no new library.

## Implementation notes (2026-12-23)
**Built**
- `TerrainState` (samples in blocks of 32 that states share), `TerrainDocument` (two files as one document; `Document`
  has `parts()` for further files and `whole()` for copies), `HeightField` with `HeightBrush` (raise, roughen, smooth,
  level, ramp, hole), `TerrainStamp`, `Erosion`, `HeightPicture`, `TerrainEditor`.
- `Terrain.guides` draws lines of equal height and steep places in the terrain's shaders, on computers only.
- *Keep objects on the ground* is one step in the terrain and the map (`EditHistory.runTogether`).
- A brush for holes, which the spec did not list but F3-113 needs. The map's fog is off while a terrain is open.
- **Guide:** `guide/editor/terrain.md`.

**Deviations**
- `HeightBrush` is one record with a method for each brush, not an interface. An edit holds the two states, which share
  all blocks but the changed ones, as tile maps do; there is no `HeightBlockEdit` to test.
- `SculptTest` holds the brush, stamp, erosion, picture and size tests, `TerrainDocumentTest` those of the files.
- After a crash the restored terrain cannot be undone to what was on disk: the copy has no heights but its own.
- Tile maps do not follow the ground: a house on a slope would have to be levelled, not lifted.

**Measured** (desktop, 512 x 512 m): a dab of 20 m shows after 3 ms, one of 100 m after 3 ms (limits 33 and 60 ms),
undone after 1 ms (50 ms). 200 strokes of 20 m hold less than 16 MB. Four rounds of rain on all of it take about 3 s, on
a thread.

**Checked**
1. `SculptTest`: the same strokes, stamps and rain give the same heights; undo gives the first state back.
2. `SculptTest` over a corner of four chunks, and pictures.
3. `runChecks -Ppart=terrain`: a terrain made for a map, a mountain of 80 m, crater, valley, rain on 512 m, an even
  ramp, the map's object risen with the ground, saved and played. Walking up a slope in a game is `HillsTest` of F3-113;
  the ramp of this run was not walked by a player.
4. `SculptTest`: PNG and RAW within one step.

The window that chooses files was not tried by hand.
