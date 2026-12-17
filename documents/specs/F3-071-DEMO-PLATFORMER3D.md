# F3-071 — demo-platformer3d

- Status: Ready (2026-12-17), approved by the developer with its proposals; not started. Waits for I3-800
- Phase: 5
- Module / package: `demos/demo-platformer3d` (`core`, `desktop`, `android`), package `dev.ember3d.demo.platformer3d`;
  `demos/platformer-common/core`
- Depends on: F3-070 (hero, screens, shared classes), F3-066 (follow camera)
- Tasks: I3-810

## Goal
The second half of the exit gate: the same hero and abilities in a level that is open in all directions, seen from
behind. It shows that nothing in the character, the platforms or the animation is tied to the side view.

## Scope
- **One level,** about 80 × 80 m: a valley with hills around a small ruin.
  - **The valley** (slopes, mist in the hollows): uneven ground, paths, a brook with stones to jump over.
  - **The ruin** (inside: corridors, a hall with pillars): swinging doors, stairs, crates to push, camera in narrow
    places.
  - **The tower** (outside, upwards): lifts, a wheel, a ferry around it, ledges and a wall-jump corner, wind at the top.
- **Goal:** five crystals in any order open the gate at the top of the tower. Three checkpoints.
- **The follow camera** turned by stick, mouse and touch, with zones in the ruin and around the tower.
- **The round shadow** as the aid for landing.
- **Physics play:** crates, barrels and balls that can be pushed, a hanging bridge, a spring plate.
- **Screens, hearts, saving, dev build** as in F3-070.

## Non-goals
- Enemies, a map or compass, swimming: the brook brings the hero back to its bank.
- Generated levels. Jumps that need a dash. Changing the first demo.

## User-facing behaviour
| | Keyboard and mouse | Gamepad | Touch |
|---|---|---|---|
| Run | W A S D | left stick | stick, left |
| Camera | mouse | right stick | drag, right half |
| Jump | Space | A | button, right |
| Let go, drop through | Ctrl | B | button, shown when hanging |
| Call a lift, open | E | X | button, shown when near |

- **Running** is relative to the camera; on a narrow board the stick's direction is eased towards the board a little.
- **The mouse** is caught while playing and free in menus.
- **Camera settings:** speed, inverted up and down, returning by itself on or off.

## API sketch
No engine API.
```java
final class ValleyScene extends PlatformerBase   // camera, crystals, gate
final class Crystals                             // counts, opens the gate (a PathMover on call)
```

## API review (`CODING_GUIDELINES.md`, "API design")
As F3-070: what needs more code than promised is written down.

## Data model
`maps/valley.map.json` over `level.valley` (ground, ruin and tower from a script in `assets-src/blender`), two
environment files (valley, ruin), all in the shared assets folder (F3-070). Component `Crystal`.

## Dependencies
As F3-070. No downloads.

## Lifecycle/resource ownership
As F3-070.

## Error handling
As F3-070.

## Performance considerations
60 FPS on the phone at 1600 × 900 anywhere in the level, at most 1% of frames above 20 ms, with about 150 bodies, 8
movers and the whole valley in view. Processor at most 9 ms a frame. When the GPU is the limit, `renderScale` (F3-052)
is the first means.

## Worked example
The second half of the guide chapter.

## Acceptance criteria
1. All five crystals and the gate can be reached with each kind of input, in any order, on desktop and phone.
2. The camera never shows the inside of a wall or of the hero, in the ruin's corridors, at pillars, and beside the
   tower.
3. The hero prefab, its state machine, its clip file and its abilities are the same files as in F3-070.
4. Slopes, stairs, crates, doors and platforms work from all directions; the hero does not get caught on the ground's
   triangles in a scripted run over the whole valley.
5. Jumping is fair: in a test run by the developer, landings on the tower's platforms are not missed for want of seeing
   the place. The round shadow is under the hero on all of them.
6. The way up the tower passes the jump check; no place in the level keeps the hero for good.
7. The budgets hold on the phone over a whole run, written down.
8. `gradlew build` passes, the release build included; the API 29 emulator plays the level.
9. The developer has played it and judged the feel.

## Tests
`ValleyLevelTest` (3, 6), `GroundWalkTest` headless over the valley (4), `CameraWalkTest` along a scripted way through
the ruin (2). By hand: 1, 5, 7, 8, 9.

## Risks/open questions
1. **Camera in the ruin** is the largest risk; corridors are 3 m wide and 3.5 m high for its sake, and zones bring it
   closer.
2. **Easing along narrow boards** is an aid that can feel wrong. **Proposed:** it is tried, and left out if the
   developer does not like it.
3. **The whole valley in view on the phone:** culling works by object, so the ground is cut into pieces of 20 m.
4. **After this task** comes G3-5, the guide chapter from both demos, which completes the phase.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Do not start before** I3-800 is done and the developer has played it: what they say about the feel changes the shared
hero, and this demo uses the same files.

**Settled here**
- **`PlatformerBase`** is the part of F3-070's `PlatformerScene` that both demos need; it moves to the shared module
  when this task starts, with F3-070's tests unchanged.
- **Mouse:** `Input.setMouseCaught` and `lookDelta` (F3-066). It is let go in menus and when the window loses the
  focus.
- **Let go, drop through** is the action `drop` (F3-065), on Ctrl and B here.
- **The gate** is a `PathMover` that waits for a call, as the lift in "Works".
- **Easing along narrow boards** is the demo's own code over `Intent`, not a part of the kit.

**Ground made of triangles:** F3-064 measured at most 3 mm of shaking over inner edges of a mesh with half-metre cells.
The ground in pieces of 20 m has outer edges where pieces meet; `GroundWalkTest` crosses them in both directions.

**What is left of the phase afterwards:** G3-5, the guide chapter `05-physics-and-platformers.md`, and the API 29
emulator run of both demos. The emulator `ember-api29` exists; nothing needs a download.
