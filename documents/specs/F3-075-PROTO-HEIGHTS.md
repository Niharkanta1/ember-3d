# F3-075 — Prototype: aiming and jumping from above

- Status: Implemented 2026-12-18 (I3-820). Open: the developer plays it and decides the aim mode and helpers (criterion 7)
- Phase: 5b
- Module / package: `demos/proto-heights` (`core`, `desktop`, `android`), package `dev.ember3d.proto.heights`
- Depends on: F3-028 (twin-stick control), F3-064 (capsule character), F3-065 (jumps), F3-062 (physics in maps),
  F3-073 (ground shadow), F3-058 (map editor); GD3-002
- Tasks: I3-820

## Goal
Decide GD3-002's risk 2 before the game is built: can a player seen from above read heights, aim at enemies above
and below them, and land jumps onto ledges and over pits? The prototype is one small hand-made area that the
developer plays and judges. Its result is a short finding, written in this spec's implementation notes, which sets
what I3-880 (shooter movement, shots and hits on physics) builds into the kit.

## Scope
- **One area of about 40 × 40 m,** made in the map editor from prototype pieces: a low floor, two ramps up to a
  terrace 2 m high, a ledge 3.5 m high reached only by a jump from a crate, a pit 3 m wide with a fall of 4 m, a
  1 m step down and a slope of 25°. Each place holds one or two targets.
- **The player:** the capsule character of F3-064 with Phase 5's jumps (coyote time, buffering, variable height; no
  double jump), steered by `TwinStickControl` under the top-down camera (pitch 55°, distance 14 m).
- **Targets:** standing dummies that take hits and fall over, on every height. No enemy behaviour.
- **Shots:** points that move and are checked by rays each step, as GD3-002 says; they hit the dummies and the
  ground.
- **Three ways to aim, switched with Tab or Back,** so they can be compared in one run:
  1. **Today's aim:** the pointer aims on the plane 1 m above the player; sticks aim level.
  2. **Aim at what is under the pointer:** a ray from the camera through the pointer finds the ground or a target;
     shots fly from the gun towards that point, so they rise and fall. Sticks aim level from the player's height.
  3. **As 2, with snapping over heights:** sticks snap to targets within 30° and 12 m on other heights as well, and
     the shot then flies towards the target's chest.
- **What helps to read heights, each switched on and off with keys 1 to 4:**
  1. the round ground shadow under the player (F3-073), which shows where they will land;
  2. ledge colours: the top edge of every step higher than 0.5 m drawn in a light colour, in the map;
  3. a landing marker during a jump: a ring on the ground where the jump ends, from `JumpReach`;
  4. a camera that rises with the ground: the camera's height follows the ground under the player, smoothed, so a
     terrace does not bring the camera closer.
- **On the screen:** the aim mode and helpers that are on, hits and misses, falls.
- **Falling into the pit** costs nothing yet; the player comes back at the pit's edge within a second.
- **Desktop with mouse and keyboard or a gamepad, and the phone with touch** (the twin-stick touch layout of Ember
  Shooter).

## Non-goals
- Generated ground, grass, trees, water, props that tumble, explosions, ragdolls: their own tasks.
- New engine or kit API. What the prototype shows is needed goes into I3-880's spec.
- Enemy behaviour, health, menus, saving, sounds beyond a shot and a hit.
- Phone budgets. The prototype must only run smoothly enough to judge the feel.

## User-facing behaviour
| | Keyboard and mouse | Gamepad | Touch |
|---|---|---|---|
| Move | W A S D | left stick | stick, left |
| Aim | pointer | right stick | stick, right |
| Fire | left button | right trigger | right stick pushed |
| Jump | Space | A | button, right |
| Aim mode | Tab | Back | button, top |
| Helpers 1 to 4 | keys 1 to 4 | — | buttons, top |

- **Aiming with the pointer** shows a small cross where the shot will go: on the plane (mode 1) or on the ground or
  target under the pointer (modes 2 and 3).
- **Stick aiming** shows a line from the gun, level (modes 1 and 2) or bent towards a snapped target (mode 3).
- **A target that is hit** falls over and stands up again after 3 s.

## API sketch
No engine API. The prototype's own code, kept small:
```java
public final class ProtoHeights extends EmberGame          // the game; loads the map, starts the scene
final class HeightsScene extends Scene                      // player, camera, systems, screen text
final class AimModes                                        // switches mode 1-3 on TwinStickControl and the shot system
final class PointerAim                                      // mode 2-3: camera ray through the pointer into the physics
final class HeightSnap                                      // mode 3: snaps stick aim to targets on any height
final class ShotSystem extends EntitySystem                 // moving points checked by rays; hits targets and ground
final class Target                                          // component: a dummy that falls over when hit
final class HeightHelpers                                   // the four helpers and their switches
final class GroundFollowCamera                              // helper 4: lifts the top-down camera with the ground
```
`PointerAim` and `HeightSnap` are written so they could move into `kit-physics` unchanged if the developer likes them;
whether and how they do is decided in F3-084.

## API review (`CODING_GUIDELINES.md`, "API design")
Not an API. Every place where the kit made the prototype harder than it should be is written down in the
implementation notes and taken into F3-084.

## Data model
- `maps/heights.map.json` with the floor, ramps, terrace, ledge, pit, step and slope as prefabs from the prototype
  pieces, physics shapes from F3-062, spawn points for the player and the targets, and a `LedgeEdge` mark on step edges
  for helper 2.
- Components `Target` (down time) and `LedgeEdge`, both the prototype's own. No save file.

## Dependencies
`ember-core`, `ember-physics`, `kit-gameplay`, `kit-physics`. Models: the KayKit prototype pieces and dummy already
in the repository. **No downloads.** Android minSdk 29, as for every game that uses `ember-physics`.

## Lifecycle/resource ownership
As the other demos: the scene frees its world; the physics go with their system. The prototype stays in `demos/`
until the developer says it may be deleted, as the spikes do.

## Error handling
The map loads strictly (dev build). A missing spawn point is said on the screen.

## Performance considerations
Smooth on desktop and on the phone (about 60 FPS on the phone; not measured three times, as no budget is decided
here). Rays: one camera ray and at most 8 shot rays a step.

## Worked example
The developer plays the area in each aim mode, with the helpers on and off, and says which mode and which helpers the
game gets. Example of a finding: "Mode 3 with helpers 1, 3 and 4; ledge colours not needed; the pit's jump is too
hard to judge without the landing marker."

## Acceptance criteria
1. The area can be crossed on desktop with mouse and keyboard and with a gamepad, and on the phone with touch: the
   terrace by a ramp, the ledge by a jump from the crate, the pit by a jump.
2. In each aim mode, every target can be hit from at least one place on a different height; mode 1 shows where it
   fails.
3. Each of the four helpers switches on and off while playing, and does what the scope says.
4. Shots never pass through a wall or the ground at any speed (rays each step).
5. The map holds the whole area: nothing is placed in code.
6. `gradlew build` passes, the Android release build included.
7. The developer has played it and written down, or told, which aim mode and which helpers the game gets. That
   finding is written in the implementation notes and decides F3-084.

## Tests
`MapTest` (5: the map loads strictly; every target and the spawn exist), `PointerAimTest` (a ray through a known
pointer place hits a known point on a ramp and on a target), `HeightSnapTest` (a target above within the cone is
chosen, one behind a wall is not), `ShotSystemTest` (4: a fast shot stops at a thin wall). By hand: 1, 2, 3, 7.

## Risks/open questions
1. **A prototype in `demos/` rather than in the game.** **Proposed: yes.** It is judged before the game exists, and the
   game's own task decides its setting and name.
2. **The touch layout** of Ember Shooter has no jump button. **Proposed:** a jump button on the right above the aim
   stick, as in the platformer demos.
3. **Helper 4 (camera rising with the ground)** may feel like the camera bobs on small steps. **Proposed:** it follows
   the ground's height smoothed over about half a second and ignores steps under 0.5 m.
4. **Shots that rise and fall** (mode 2) may hit the ground just before a target on a lower terrace. If so, the
   finding says whether shots should aim at the chest of what is under the pointer instead of the point itself.

## Implementation notes (2026-12-18)
**How it is built**
- `demos/proto-heights` (`core`, `desktop`, `android`), package `dev.ember3d.proto.heights`, in five sub-packages:
  - `component`: `Target`, `Shot`, `LedgeEdge`.
  - `aim`: `AimMode` (the three modes), `PlayerAim` (where the gun points this frame), `PlayerAimSystem` (`INPUT`;
    reads Ember's `TwinStick` and writes `PlayerAim` by mode), `PointerAim` and `HeightSnap`.
  - `combat`: `GunSystem` (fires along `PlayerAim`), `ShotSystem` (rays each step), `TargetSystem` (stands targets up
    again), `ShotListener`.
  - `helper`: `HeightHelper` (the four helpers and their actions), `HeightHelpers` (switches),
    `LandingMarkerSystem`, `GroundFollowCamera`.
  - `scene`: `HeightsScene` and `HeightsHud`.
- `ProtoHeights` holds the configuration and `HeightsComponents` the component registry, as in the other demos.
- `make_area.py` makes the blocks, markers, shot, the two sounds and the map's first version. It uses the platformer
  demos' `gltf_writer.py` where it is. The hero model and its clips are copied from `platformer-common` (3.6 MB), so
  the prototype depends on no other demo.
- **The area:** floor; a terrace 2 m high with two ramps of 18°; a ledge 3.5 m high beside a wooden block 1.8 m high; a
  pit 3 m wide and 4 m deep (7 m wide since the developer played it, see below); a step of 1 m; a slope of 25° to a
  lookout 2 m high. Eight targets on every height,
  21 light strips on the edges of steps, walls around. Everything is in `maps/heights.map.json`.
- The player: the KayKit dummy with a capsule, jump height 2 m, no double jump, no wall moves, no ledge grab. The
  top-down camera at 55° and 14 m. Shots fly at 30 m/s, one every 0.15 s, and count as a miss after 1.5 s.

**Deviations from the spec**
1. **A target under the pointer is aimed at its chest,** not at the point the pointer's ray meets (modes 2 and 3).
   From above, that ray meets a target on the top of its head, and a line from the lower gun to that point only grazes
   the capsule: in the first desktop run every shot passed over the target. Ground under the pointer is still aimed
   at directly. This answers risk 4 for targets; the developer may still judge it for ground.
2. **The landing marker follows the flight** with the character's speed and gravity (stronger on the way down) until a
   ray meets ground, instead of `JumpReach`, which knows only heights for a standing jump. It shows falls as well as
   jumps.
3. **The crate is a fixed wooden block** 1.8 m high, not a crate that can be pushed; with a jump of 2 m the ledge of
   3.5 m is reached only from it.
4. **More classes than the API sketch** (`AimMode`, `PlayerAim`, `PlayerAimSystem`, `GunSystem`, `TargetSystem`,
   `ShotListener`, `HeightHelper`, `LandingMarkerSystem`, `HeightsHud`, `HeightsComponents`), in sub-packages, so each
   does one thing; `ProtoHeights` is a setup class as in the other demos, not a subclass of `EmberGame`. `AimModes` of
   the sketch is `AimMode.next()` and the scene.
5. **The text** names the touch button as well ("Aim button") and is drawn at 0.7 of its size, so on the phone it
   covers less of the view.

**Checked**
- Tests (`gradlew :demos:proto-heights:core:test`, 21, all pass):
  - `MapTest` (4): strict loading; one spawn point and eight targets with bodies; every height of the scope measured
    by rays (terrace 2, ledge 3.5, block 1.8, pit −4, step 1, lookout 2, ramp, slope of 25°); every target on ground;
    21 edge strips for drops above 0.5 m.
  - `PointerAimTest` (3): the terrace at its height; the target on it over its edge; nothing in the sky.
  - `HeightSnapTest` (4): the target on the lookout chosen from 11 m below; not chosen from 6 m, where the lookout's lip
    hides its chest; not outside the cone; not when it lies down.
  - `ShotSystemTest` (4): a shot at 300 m/s stops at the side of the block; a shot that meets a target brings it down
    for 3 s; a fallen target is a miss; a shot into the sky is a miss after 1.5 s.
  - `ArchitectureTest` (6): the Android-safety rules.
- **Desktop, by a script in a hidden window** (keys and pointer given to that window only), with pictures:
  - Mode 1: six shots at the target on the lookout, all on the lookout's side (shots fly at gun height): 0 hits.
  - Mode 2: the same target is hidden by the lookout's lip from where the player stood: 0 hits; the target on the
    floor beside the player: hit.
  - Mode 3: from 11 m below the lookout the stick's line bends up to the target there, and it is hit.
  - A jump shows the ring where it ends; a walk into the pit shows the ring on the pit's floor, the camera stays at the
    floor's height, and the player is back at the pit's edge after half a second, with one fall counted.
  - Keys 1 to 4 switch all four helpers off; shadow, edges, ring and camera behave as without them.
- **Phone** (release build): starts and shows the area with both sticks, the jump button and the five buttons on top
  (`F3-075-phone.png`). Not played by hand: criteria 1, 2 and 3 on the phone and 7 are the developer's.

**Seen on the way, for the developer's finding**
- **A target standing back from a ledge cannot be hit from below** in any mode, because the ledge's lip hides it. The
  game's places need targets near their edges, or ramps up to them; or the snap could aim at the head when the chest
  is hidden.
- **The camera shows little ahead:** at 55° and 14 m, a target 7 m ahead and 2 m up is at the top edge of the screen
  (on desktop at 16:9, under the text). The game may want a look-ahead towards the aim.
- **The text panel** sits where a pointer aiming far up-left would be; the game's own screen will be laid out anew.

**After the developer played it (2026-12-18)** — two problems, both fixed:
1. *"Can't shoot from below to above or from above to below."* Shots flew level at gun height in mode 1, and only
   mode 3's stick looked for targets on other heights. Now, **in every mode**, while aiming or firing, a standing
   target in sight within 12° of the aim and 20 m is aimed at on its own height, up or down; the pointer on a target
   aims at it in every mode too. "In sight" means a ray from the gun meets the target before anything else, tried at
   its chest, head, hips and knees in turn, so a target whose chest is behind a lip is hit in the head. The gun moved
   up from 1.0 to 1.2 m (the shoulder). Where no part of a target can be seen from the gun (4 m in front of the
   lookout, whose target stands 3 m back from the edge), the shot still meets the edge: that is the line of sight.
2. *"Can't jump or drop to a floor below; the player dies."* The pit counted any fall below 1.5 m under the floor as a
   fall out of the area and put the player back. The pit is now a lower floor: 7 m wide, so the camera sees its floor
   over the south lip (at 3 m it was hidden), with a ramp of 22° up at its east end; only feet below −8 m count as
   leaving the area. Drops from the terrace, the ledge and the block were already landing; they were not the problem.
- New test `UpAndDownTest` (3): a target on the floor is hit from the terrace; a target on the terrace is hit from the
  floor below over the lip (in the head); the player drops into the pit, lands at −4 m, and walks up the ramp to the
  floor. 24 tests in all, all pass. On desktop, by the script: mode 1 now turns to a target under the pointer; the
  player drops into the pit, is seen there, and walks out; no fall is counted. Phone: the release build starts.

