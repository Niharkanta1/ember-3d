# F3-184 — Lands in the editor

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers and requirements ED-310 to 315
- Phase: 11, part C
- Module / package: `ember-editor`, `ember-devtools`, `tools/asset-tools`
- Depends on: F3-183, F3-114 to F3-116 (sculpting, layers, plants), F3-117 (baking)
- Tasks: I3-1890

## Goal
A land is made and changed in the editor, without seams and without having to open all of it.

## Requirements (go into `EDITOR_REQUIREMENTS.md` once approved)
| ID | Requirement | |
|---|---|---|
| ED-310 | A new land is made from a size, or from a height picture that is cut into pieces | Must |
| ED-311 | An overview shows all pieces from above; a click opens one | Must |
| ED-312 | The neighbours of the open piece are seen in the scene view | Must |
| ED-313 | Brushes work over the edge into neighbours, and one undo takes all of it back | Must |
| ED-314 | One button makes the far view and the navmeshes of what has changed | Must |
| ED-315 | Checking finds edges that do not meet and things that reach over an edge | Must |

## Scope
The requirements, and:
- **Up to 3 × 3 pieces are open** at once: the middle one with its objects to be changed, the others with terrain that
  brushes reach and objects that are only shown.
- **Play** starts the game's land at the camera's place, as F5 does in a map.
- **Moving an object over the edge** gives it to the neighbour piece, after asking.
- **Guide page** `guide/editor/lands.md` with pictures, and lines in `terrain.md` and `navigation.md`.

## Non-goals
Rivers and roads over many pieces in one stroke (they end at the open 3 × 3), several people editing one land, land
for the generator, changing the size of pieces later.

## User-facing behaviour
*File > New > Land*, a size and a picture; the *Land* panel shows a map of squares, those with changes marked. A
double click opens a square, and its neighbours stand round it.

## API sketch
No public API. New in the editor: `LandDocument` (the open pieces and one undo list over them), `LandPanel`,
`LandBake`. The asset tools get a command:
```powershell
.\gradlew.bat :demos:demo-wilds:core:bakeLand
```

## API review
Not needed: nothing is public. The command names each file it writes, and writes only what changed.

## Data model
The files of F3-183. Unsaved work and recovery hold every changed piece (F3-103).

## Dependencies
None new.

## Lifecycle/resource ownership
`LandDocument` owns its pieces and frees those that leave the 3 × 3; changed ones are asked about first.

## Error handling
A piece missing on the disk is an empty square that can be made anew. Saving several files: all are written beside the
old ones first, then changed over, so a fault leaves the old land whole.

## Performance considerations
Opening a piece with its neighbours: 3 s. A brush over an edge: 60 frames a second at a 20 m brush. Baking one changed
piece with its neighbours: 10 s; a land of 1 km: 5 minutes.

## Worked example
The guide page makes a small land of 4 × 4 pieces with a hill over the point where four of them meet.

## Acceptance criteria
1. The hill of the example has no seam in the game, and one undo takes it away in all four pieces.
2. After any brush the samples at shared edges are equal (checked after each stroke in tests).
3. Baking twice without a change writes nothing.
4. All of `demo-wilds` is made with it.

## Tests
`LandDocumentTest` (edges, undo, saving with a fault in the middle), `LandBakeTest`, `LandCheckTest`, an editor check
part `lands`.

## Risks and open questions
1. **The largest task of the phase.** If it does not fit one session it is cut into: opening and seeing; brushes over
   edges; baking and checking.
2. **Question: is a height picture enough to begin with?** *Proposed:* yes, 16 bit PNG as F3-114 reads, and hills by
   noise.
