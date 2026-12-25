# F3-165 — `demo-fps-hd`: the Depot again, semirealistic

- Status: Implemented 2026-12-25 (approved 2026-12-23); not played or reviewed by the developer yet
- Phase: 10
- Module / package: `demos/demo-fps-hd`
- Depends on: F3-131 (demo-fps), F3-153 to F3-160, F3-163
- Tasks: I3-1720

## Goal
The second half of the exit gate: the same game as `demo-fps` with the new look, to show what the tier changes and what
it does not.

## Scope
- **The same rules and soldiers:** `demo-fps`'s core is split into what plays and what is seen; both demos share the
  first. `demo-fps` itself does not change for the player.
- **The Depot, rebuilt** with walls of textures instead of tiles, probes for hall and office, lamps with shadows.
- **The three weapons of F3-163,** with sights to choose at the start.
- **High frame rates:** 120 frames a second are the aim, up to the screen's rate; the time from a click to the picture
  is measured.
- **Range** with targets at 10 to 200 m for the scope.
- **Scripted runs** `range`, `fight`, `walk` as before, with GPU times.

## Non-goals
New rules, more levels, a phone version.

## Budgets
Reference PC, 2560 x 1440, `HIGH`: `walk` and `fight` with a median of at most 8.3 ms and 99% within 16.7 ms; while
looking through the scope 99% within 16.7 ms. From click to picture at most 3 frames.

## Acceptance criteria
1. `DepotTest` and `DepotFightTest` pass for both demos with the same code.
2. `demo-fps` on the phone keeps its frame times and its pictures.
3. The map opens in the editor without problems, and F5 plays it.
4. Pictures of both demos from the same five places are in the guide, side by side.
5. The budgets, or the misses written down.
6. The developer has played it once, and what they say is in the notes.

## Tests
`DepotTest`, `DepotFightTest` (1), the phone runs of `demo-fps` (2), the editor check part `fps-hd` (3), the runs (5).

## Risks and questions
- `ARCHITECTURE.md`, rule 9: nothing depends on a demo, with one exception for the platformers. Sharing the core needs a
  second one. **Proposed default:** `demos/fps-common`, as `platformer-common` is; its approval comes with this spec.

## Implementation notes (I3-1720, 2026-12-25)
**Made.** `demos/demo-fps-hd` with the Depot made anew by `make_depot.py` (505 objects) on the same ground plan. Rules,
soldiers and the scripted player moved from `demo-fps` to `demos/fps-common`; `demo-fps` keeps its look, its weapons
and its phone build. `demo-fps` has a new run `look:` for pictures only.

**Deviations**
1. The weapons are pistol, rifle and marksman's rifle, those of F3-163. `demo-fps`'s launcher has no counterpart here.
2. The sight belongs to the rifle and is chosen in the menu before the start: post, dot or scope. Pistol and marksman's
   rifle each have one kind.
3. From click to picture is counted in the engine's frames, plus one for the swap. The screen's own delay is not in it.
4. Before the start a few frames are drawn behind a black curtain with all weapons and the scope. Without them the first
   look through the scope took 118 ms.

**Found on the way.** The editor wrote "unknown key body" for each object when it read a map for the navmesh, though
nothing was wrong; `NavFiles` no longer does.

**Checked**
| Criterion | Result |
|---|---|
| 1 | `DepotTest` and `DepotFightTest` of both demos run the same class of `fps-common` |
| 2 | Tests pass; **times and pictures on the phone are open: the developer** |
| 3 | Editor check part `fps-hd` |
| 4 | [Side by side](F3-165-side-by-side.jpg), in guide chapter 10 |
| 5 | Below; all kept |
| 6 | Open: the developer |

RTX 4070, 2560 x 1440, `HIGH`, in ms:
| Run | Median | 99% | Longest | GPU median |
|---|---|---|---|---|
| `range` | 3.1 | 4.1 | 6.0 | 3.1 |
| `range`, through the scope | 3.5 | 4.4 | 4.9 | — |
| `fight` | 3.2 | 4.4 | 6.3 | 3.1 |
| `walk` | 2.8 | 4.0 | 18.9 | 2.7 |

From click to picture: at most 3 frames (`gradlew :demos:demo-fps-hd:desktop:runFpsHdChecks`). Loading about 4 s. On the
range the marksman's rifle hits the target at 200 m.
