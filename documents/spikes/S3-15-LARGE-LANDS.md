# S3-15 — Can a land of 1 to 2 km be streamed on the phone?

- Status: planned and approved 2026-12-28; not run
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
- Answer:
- Evidence (screenshots, numbers, snippets):
- Surprises:

## Consequences
ADR3-016 (lands of map pieces), F3-183 brought up to date, or part C dropped.
