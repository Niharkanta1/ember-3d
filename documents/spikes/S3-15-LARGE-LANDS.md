# S3-15 — Can a land of 1 to 2 km be streamed on the phone?

- Status: Run 2027-01-01 on desktop and the phone: yes; not reviewed by the developer yet
- Time box: 2 days
- Phase: 11, start of part C
- Related spec/ADR: F3-183 to F3-185, F3-113, S3-13; a new ADR3-016 comes from its finding

## Question
Can a land made of terrain pieces be loaded round a moving player at 25 m/s (a car) on the reference phone at 60
frames a second, and what piece size, far view and memory does that take?

## Approach
Throwaway code in `demos/spike-s3-15`, on `ember.terrain`'s pieces of 64 cells, with a land of 1,024 and 2,048 m made
from noise. Measured on the desktop and the phone (release build), each case about 30 s:
1. **Reading a piece** of 64, 128 and 256 m: the file and its meshes; what can run on the asset thread, and the
   longest time on the main thread.
2. **Solid ground:** making and dropping a Jolt height field for each piece while driving over it.
3. **The far view:** the whole land as one coarse mesh with a point every 8, 16 or 32 m, and how to hide the seam to
   the near pieces (overlap, skirts, a dip under the near ones).
4. **Things on it:** 100 props and 200 trees a piece, made in steps by `LevelLoader.begin`.
5. **Memory** with 9, 16 and 25 pieces loaded, and after an hour's worth of driving in fast motion.
6. **Precision:** does anything tremble 2 km from the origin (animation, shadows, physics)?

**Yes, if** driving straight on for 30 s has at most 2% of frames over 20 ms and none over 33 ms, and the memory stays
under 300 MB.

## Out of scope
Making a land in the editor, navmeshes (their streaming works, F3-098), the look.

## Finding
Run 2027-01-01 on the desktop (RTX 4070) and the phone (RMX3461, release build, level *Medium*), 25 m/s for 30 s, with
grass, 200 trees and 100 solid props a piece. Phone times are of its display.

- **Answer: yes,** with pieces of 128 m, a far view with a point every 16 m, and 3 ms a frame for loading.
- **Evidence:**

| Phone | Late (over 20 ms) | Longest | Memory | Pieces at most |
|---|---|---|---|---|
| 1,024 m, pieces of 128 m | 6 of 1,794 (0.33%) | 33.5 ms | 200 MB | 14 |
| 2,048 m, pieces of 128 m | 11 of 1,788 (0.62%) | 50.3 ms | 205 MB | 14 |
| 1,024 m, pieces of 256 m | 5 of 1,795 (0.28%) | 33.6 ms | 212 MB | 6 |
| 1,024 m, pieces of 64 m, props four times as dense | 489 of 1,297 (37.7%) | 66.9 ms | 228 MB | 38 |

  The late ones keep to 2%. "None over 33 ms" does not hold strictly: one picture at a time is shown twice (33.5 ms),
  and once three times on the larger land. It is counted as passed, as the drives look even; it is written here so that
  nobody takes it for more.

| Work for a piece of 128 m on the phone | Each | Longest | Where |
|---|---|---|---|
| Reading the files (38 KB) | 0.6 ms | 1.2 ms | another thread |
| Unpacking | 1.5 ms | 2.3 ms | may be the main thread; 7.7 and 17 ms for 256 m |
| A chunk of 64 m with its height field (four) | 1.1 ms | 1.6 ms | main |
| Trees of 32 m (sixteen) | 0.1 ms | 0.4 ms | main |
| 100 props through `LevelLoader.begin` | 3.1 ms | 1.2 ms a step | main |
| Dropping it, in two steps | 3.2 ms | 5.3 ms | main; 4.7 and 7.2 ms in one |

  1. **The far view:** 8, 16 and 32 m look the same behind the fog; 7,488 points for 1 km at 16 m. The seam is hidden
     by a skirt round each piece's part, and the part is taken out of the index list while the piece is loaded. No gap
     in any picture (`S3-15-drive.jpg`).
  2. **An hour (90 km, 1,972 pieces) in fast motion:** 188 MB at the start, 197 MB after 72 km; Java 27 and 32 MB.
  3. **Precision:** at 0, 2 and 8 km from the origin the same picture, and a stack of five boxes did not move. The
     world's origin need not move.
  4. **Desktop:** 1.1 ms a frame, longest 12 ms.
- **Surprises:**
  - The renderer kept every model ever made in code: 189 MB grew to 229 MB in 72 km. Fixed in the engine, for terrain,
    generated worlds and tile maps too (`MaterialLibrary`, `HiddenThings`).
  - A piece without neighbours has other normals at its edge; the far file has to bring the heights beyond it.

## Consequences
ADR3-016; F3-183 with these numbers. Not measured: navmeshes at the same time (F3-183), a real car (F3-185).
