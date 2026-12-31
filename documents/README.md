# Ember3D documents

Ember3D is a 3D game framework in Java on libGDX and gdx-gltf, for desktop and Android, grown from Ember2D's engine
core. It grows around a first game, an original top-down roguelike shooter with a cartoon look and a persistent,
procedurally generated world (ADR3-009), and then aims at:
- 2.5D and 3D platformers;
- low-poly FPS;
- RPGs;
- racing;
- simulation and strategy;
- semirealistic third-person shooters and FPS.

Levels and rooms are authored in Blender with an Ember add-on; an in-game editor makes prefabs, maps and rooms
(Phase 4b; since Phase 7 in the editor program).

These documents are the source of truth. Read them in this order before working on a task:
1. `README.md` (this file)
2. `VISION.md`: what Ember3D is for, the genres, the quality tiers
3. `ARCHITECTURE.md`: modules, packages, dependency rules, the frame, the content pipeline
4. `TECHNICAL_DECISIONS.md` and `adr/`: decisions and the dependency register
5. `ROADMAP.md`: phases, exit gates, guide chapters
6. `IMPLEMENTATION_PLAN.md`: spikes and tasks, in order
7. `SPEC_DRIVEN_WORKFLOW.md`: how a task is done
8. `CODING_GUIDELINES.md`
9. `TEST_PLAN.md`
10. The spec for the current task in `specs/`

Also: `PROJECT_STRUCTURE.md` (where things go), `TRANSFER.md` (what came from Ember2D and why) and
`EDITOR_REQUIREMENTS.md` (Phase 7's requirements).

## Status (2026-11-30)
- **The engine-generic part of Ember2D is in** (`ember-core`), with its 294 carried-over tests passing (run 2026-11-29).
- **Accepted by the developer:** ADR3-001 to ADR3-010 (ADR3-003 with amendment 1), the roadmap, the Phase 0 plan,
  the architecture, the API design rules and the test plan (2026-11-29 and 2026-11-30).
- **Approved downloads:** gdx-gltf 2.3.0 from JitPack for spike S3-01 (2026-12-03). Any other new library still needs
  approval.
- **Done:** I3-010 (3D `Transform`, F3-001) and I3-020 (pointer rays, F3-002), both 2026-11-30; I3-030 (data layer,
  F3-003), I3-040 (composition root, F3-004), I3-050 (launchers, F3-005), I3-060 (dev tools, F3-006), I3-070 (API check and asset tool,
  F3-007), I3-080 (`kit-gameplay` with `kit.common`, F3-008) and I3-090 (empty 3D scene `demo-empty`, F3-009) and I3-095 (`new-game`, the rest of F3-007), all
  2026-12-03; 555 tests pass. The empty scene runs on desktop and on the API 23 emulator (started with
  `-gpu host -feature GLESDynamicVersion`, see F3-009).
- **Phase 0 is complete** (2026-12-03): the empty scene runs on desktop and the API 23 emulator, all tests and checks
  pass, and guide chapter `guide/00-getting-started.md` is approved.
- **Spike S3-01 has run** (2026-12-03/04): gdx-gltf 2.3.0 (from JitPack, approved) works on libGDX 1.14.2 with
  cartoon bands, outlines, a shadow map and skinning on desktop, the emulators and the developer's phone (60 fps,
  2026-12-04). The spike is kept as `demos/spike-s3-01`. The finding
  (`spikes/S3-01-GDX-GLTF-TOON.md`) is accepted.
- **Shader system requirement** (the developer, 2026-12-04): any game shader (cartoon, pixelation, water, emission,
  glow, custom). ADR3-011, the Phase 1 task list and the S3-01 finding were accepted by the developer 2026-12-04;
  gdx-gltf 2.3.0 is in the register.
- **Done:** I3-100 (glTF models and the world pass, F3-010), 2026-12-04; `demo-shaders` runs on desktop and the
  developer's phone.
- **Done:** I3-110 and I3-120 (shaders and materials, F3-011), 2026-12-04: built-in `ember.pbr`, `ember.toon`,
  `ember.unlit` and `ember.emissive`, game-written shaders from GLSL files with `#include`, material assets and
  per-entity `MaterialParams`. Checked on desktop and the developer's phone (60 fps).
- **Done:** I3-130 (lights, shadow map and fog, F3-013), 2026-12-04: light components, a per-model light budget,
  one shadow map following the camera, fog; desktop and phone (60 fps).
- **Done:** I3-140 (frame passes and post effects, F3-014), 2026-12-04: `renderer.postEffects()` with built-in
  glow, pixelate, grade, vignette and fade, and game-written post shaders; render targets only while an effect is on.
  Checked on desktop and the phone (60 fps).
- **Done:** I3-150 (outlines, F3-015), 2026-12-04: the `Outline` component (inverted hulls with averaged normals,
  skinning supported) and the `ember.edges` post effect. Checked on desktop and the phone (60 fps).
- **Done:** I3-160 (effects library, F3-016), 2026-12-04: built-in `ember.water`, `ember.dissolve`, `ember.scroll`,
  `ember.rim` and `ember.hologram`; scene depth for materials (`sceneDepth`); `Model.flash`, written by the kit's
  `HitFlashSystem`. Checked on desktop and the phone (57-60 fps; 52-56 with glow over the water, see the spec).
- **Done:** I3-170 (demo-shaders, F3-017), 2026-12-04: a test checks that the demo shows every built-in shader and
  post effect plus its own two; a caption names the post preset; measured on desktop, the API 23 emulator (56-57 fps)
  and the phone (52-58 fps).
- **Done:** I3-180 (decals and instancing, F3-018), 2026-12-04: `renderer.decals()` and `Model.instanced`; 300
  instanced bolts draw in one call (123 draw calls against 422). Checked on desktop, the emulator and the phone (at most 1.2 ms more per
  frame on the phone with the bolts and decals).
- **Done:** I3-190 (cameras, F3-019), 2026-12-06: `ember.camera` with the top-down and orbit rigs and shake as
  components and `LATE` systems, and `Input.scrolled()`; `demo-shaders` switches rigs with C and shakes with X.
  Checked on desktop, the API 23 emulator and the phone.
- **Done:** I3-200 (picking, debug drawing, render panels, F3-020), 2026-12-06: `renderer.picking()` against model
  boxes, 3D lines, boxes, spheres, axes and rays in the F3 overlay, and Camera, Lighting and Shaders panels with
  Ctrl + click selection in the dev tools; `demo-shaders` has a pick mode (P). Checked on desktop, the API 23
  emulator and the phone.
- **Done:** I3-210 (level loading, F3-021), 2026-12-06: `ember.scene3d` with `LevelLoader`, `Level`, `LevelNode`
  and `SpawnPoint`; glTF mesh nodes are drawn with the new `Model.node`, `prefab` and `spawn` properties and punctual
  lights become entities. `demo-empty` loads a test room. Checked on desktop and the phone.
- **Done:** I3-220 (demo-viewer, F3-022), 2026-12-06: the Phase 1 exit demo, a glTF room with the cartoon look,
  outlines, a shadow, decals and the top-down camera. Desktop 5.5 ms, API 23 emulator 17.5 ms, phone 60 fps.
- **Phase 1 is complete** (2026-12-14): G3-1, the guide chapter `guide/01-rendering-and-cameras.md` (written
  2026-12-06), is approved by the developer, which meets the Phase 1 exit gate.
- **Phase 2 started** 2026-12-06 under the developer's standing approval: spike S3-07 (combat budget), the Phase 2
  task list, the draft GD3-001.
- **Done:** I3-300 (planar collision, F3-023), 2026-12-06: `ember.collision` with circle, box and polygon colliders,
  height ranges, layers, sliding moves, rays, circle casts, overlaps and triggers; level `collider` nodes; collider
  drawing in the dev tools.
- **Done:** I3-305 (model part merging, F3-024), 2026-12-06: glTF parts with one material and skin load as one
  mesh; the KayKit dummy goes from 8 parts to 1, and spike S3-07 drops from 1020 to 166 render calls (phone 34 to
  60 fps).
- **Done:** I3-310 (grid navigation, F3-025), 2026-12-06: `ember.navgrid` with walk grids built from colliders,
  A\* paths with smoothing and weighted flow fields (0.12 ms per 64 x 64 rebuild on desktop).
- **Done:** I3-320 (skeletal animation playback, F3-026), 2026-12-06: `Animator` with clips by name, cross-fades,
  speed, looping and end events; the shader warm-up now works at scene enter. 61 running dummies hold 60 fps on the
  phone.
- **Done:** I3-330 (twin-stick controls, F3-027), 2026-12-06: `TwinStick` turns the move and aim axes into world
  directions under the camera's yaw, aims with whichever device was used last (mouse on the ground, pad stick, touch
  aim stick) and snaps stick aim towards targets. Spike S3-07 is playable on desktop and the phone.
- **Done:** I3-340 (`kit.character`, F3-028), 2026-12-06: `CharacterMotor` walks, turns, dodges (with
  invulnerability) and takes knockback through planar collision; `TwinStickControl` steers it from `TwinStick` with
  aim snapping towards other teams.
- **Done:** I3-350 (`kit.combat`, F3-029), 2026-12-06: weapons with rates, bursts, rings and spirals; pooled
  projectiles that hurt other teams, stop at walls and leave decals (300 cost 0.04 ms a step); hit boxes, hurt boxes
  and trigger zones in `kit.common` on planar colliders.
- **Done:** I3-360 (`kit.ai`, F3-030), 2026-12-06: enemies see other teams within range, view and line of sight
  and remember them; small state machines switch behaviours; swarms pour around walls on a shared flow field and keep
  apart (60 cost 0.08 ms a step). `kit.common.Intent` hands moves, aim and firing to the motor and the weapon.
- **Done:** I3-370 (3D particles, F3-031), 2026-12-06: effects defined once, bursts by name, emitters on
  entities; camera-facing quads (round or stretched along their motion), additive or alpha blended, one draw call per
  texture and blend; weapons burst muzzle and impact effects. 2 048 particles cost 0.03 ms a frame on desktop.
- **Done:** I3-380 (positional sound, F3-032), 2026-12-06: sounds played and looped at world positions, louder
  when near and panned by side, heard from a listener that follows the camera (the ground point it looks at);
  `SoundEmitter` loops on entities stop by themselves when the entity or its scene goes; weapons play fire and impact
  sounds. 96 loops cost 0.006 ms a frame on desktop.
- **Done:** I3-390 (demo-arena, F3-033), 2026-12-06: the Phase 2 exit demo. A hand-made KayKit arena where the
  player fights endless waves of chasers, shooters and spreaders with twin-stick controls, on desktop and Android
  (`run-desktop.bat demo-arena`). A full wave of 24 enemies is 91 render calls on the phone and the API 23 emulator
  (S3-07's budget: 250). The demo found and fixed a flow-field bug: a target pressed against cover stopped every
  enemy.
- **Phase 2 is complete** (2026-12-14): G3-2, the guide chapter `guide/02-collision-combat-and-ai.md` (written
  2026-12-06 from the delivered code and `demo-arena`), is approved by the developer, which meets the Phase 2 exit
  gate.
- **Phase 3 started** 2026-12-14 on the developer's go-ahead: spike S3-08 (generation and persistence) has run on
  desktop, the API 23 emulator and the phone, and the proposed Phase 3 task list is in `IMPLEMENTATION_PLAN.md`.
- **Approved** 2026-12-14: S3-08's finding and the Phase 3 task list.
- **I3-400 room modules** (F3-035) done 2026-12-14.
- **I3-405 view culling** (F3-036) done 2026-12-14: with the game camera over a loaded sector the phone draws 161
  render calls instead of 534.
- **Phase 3 is complete** (2026-12-15): G3-3, the guide chapter `guide/03-procedural-worlds.md` (written 2026-12-14
  from the delivered code and `demo-world`), is approved by the developer, which meets the Phase 3 exit gate.
- **Approved** 2026-12-15 at the developer's request: Phase 4b, the map and prefab editor, before
  Phase 5 (ADR3-013; task list in `IMPLEMENTATION_PLAN.md`), and its first spec, F3-055 (the editor base).
  I3-610 (the editor base) done 2026-12-15: F2 opens rooms, models and prefabs with move, rotate and scale handles and
  undo. I3-620 (the prefab editor, F3-056) done 2026-12-15: prefabs are made, changed and saved in the running game.
  I3-630 (map files, F3-057) done 2026-12-15: `LevelLoader` loads JSON maps of placed objects over a glTF base.
  I3-640 (the map editor, F3-058) done 2026-12-16: maps are made from prefabs, models and spawn points, saved, and
  played with F5. I3-650 (rooms in the editor, F3-059) done 2026-12-16: a map is a room module with a size, a role and
  door sockets, and the generator uses it beside glTF rooms. Guide chapter `guide/04b-map-and-prefab-editor.md` approved
  2026-12-16. The exit gate's room was played in a generated
  sector on desktop and on the phone (F3-059). **Phase 4b accepted as complete by the developer
  2026-12-16.**
- **Phase 5 (physics and platformers) started 2026-12-16:** spike S3-02 tried Jolt through xJolt 5.3.0.2 on 2026-12-16
  (`spikes/S3-02-PHYSICS.md`): fast and right from Android API 29, but it does not load on API 23. The developer chose
  it the same day, with minSdk 29 for games that use physics (ADR3-005, ADR3-004), and asked for another shooter game,
  with physics (draft `specs/GD3-002-PHYSICS-SHOOTER.md`, proposed as Phase 5b). Spike S3-03 (animation,
  `spikes/S3-03-ANIMATION.md`) ran on 2026-12-16: blending, layers, root motion and events work with our own pose
  blender. The task list (I3-700 to I3-810) is approved by the developer (2026-12-16). I3-700 (the physics
  base, F3-060) done 2026-12-16: the module `ember-physics` and `demos/demo-physics`, on desktop and on the phone.
  It also ran on an Android 10 emulator (`ember-api29`). I3-710 (rays, casts, overlaps, zones and hits, F3-061) done
  2026-12-16, on desktop and on the phone. I3-720 (physics in levels and maps, F3-062) done 2026-12-16: the word `body`
  in levels, maps, the editor and the Blender add-on, shapes in the debug drawing, and a second scene in the demo. I3-730 (joints and moving platforms, F3-063), done 2026-12-16, on desktop and on the
  phone. I3-740 (the capsule character, F3-064) done 2026-12-17, on desktop and on the phone: `kit.character` walks on
  uneven ground through the new module `kits/kit-physics`. I3-750 (platformer abilities, F3-065) done 2026-12-17:
  jumps, wall moves, ledges and one-way boards. I3-760 (follow and side-view cameras, F3-066), I3-770 (the
  engine's own pose blender, F3-067), I3-780 (layers, root motion and events, F3-068) and I3-790 (the animation state
  machine, F3-069) done 2026-12-17. I3-792 (sky and environment files, F3-072), I3-794 (fog and
  shadows, F3-073) and I3-796 (weather and ambient effects, F3-074) implemented 2026-12-17; on the phone soft shadows
  and 600 particles at once are over their budgets, see the specs. I3-800 (the side-view platformer
  `demo-platformer25d`, F3-070) implemented 2026-12-17: playable from start to flag, waits for the developer's
  judgement. I3-810 (the third-person platformer `demo-platformer3d`, F3-071) implemented 2026-12-17: 60 FPS on the
  phone, waits for the same. The guide chapter `guide/05-physics-and-platformers.md` (G3-5) was approved on 2026-12-18: **Phase 5 is complete.**
- **Phase 5b (the physics shooter) started 2026-12-18:** GD3-002 approved by the developer with every proposal.
  First the spikes S3-09 (ragdolls) and S3-10 (generated ground). S3-09 run 2026-12-18: our own ragdolls drive the
  skinned models; 3 at once fit the phone's budget, 6 do not (finding accepted 2026-12-18). S3-10 run 2026-12-18:
  the heights are the same on every device and props fall asleep, but collision must become a height field to be made
  while playing on the phone (finding accepted 2026-12-18).
  S3-11 (grass, jungle trees and water, asked for by the developer) run 2026-12-18: all of it works with a see-through
  window around the player, but the phone needs a cheaper way to draw and make grass (finding accepted
  2026-12-18). The Phase 5b task list (I3-820 to I3-980 and G3-5b) was approved by the developer
  2026-12-18. I3-820, the prototype for aiming and jumping from above (`demos/proto-heights`), was
  built 2026-12-18; the developer played it, and its two problems (shooting up and down, dropping to a lower floor)
  were fixed the same day. All other Phase 5b specs (F3-076 to F3-094) were written 2026-12-18 at template depth for
  the developer to review at once, and approved by the developer 2026-12-18 with every proposal as written
  (among them the setting and name *Tumble Valley*). I3-830 (height-field and cylinder shapes) was built 2026-12-18;
  on the phone one make of a ground in each first ten takes about 3 ms against 1.5, which the developer accepted.
  Android app names no longer start with "Ember3D" (2026-12-18). I3-835 (grey textures read in colour, material
  state changes reaching instanced models) was built 2026-12-18. I3-840 (generated ground, `demos/demo-ground`) was
  built 2026-12-18; on the phone some steps take up to 5.5 ms against 2 with no rise in frame time, which the developer
  accepted. I3-850 (scattering and the checks) was built 2026-12-18; on the phone one bare-ground check step took
  2.2 ms against 2 in three rounds, which the developer accepted 2026-12-19. I3-860 (grass and trees) was built
  2026-12-19; its phone run is still to be made. I3-865 (see-through window) was built 2026-12-19; behind a tree that
  fills half the screen it costs the phone 0.5 to 0.7 ms against 0.3, at 60 fps, which the
  developer accepted. I3-870 (water areas) was built 2026-12-19, within its budgets. I3-875 (graphics levels,
  `ember.ground`) was built 2026-12-19: 60 fps on the phone at every level. I3-880 (shots, hits,
  aiming and falls on physics) was built 2026-12-19; 200 shots are at their budget on the phone.
  I3-890 (enemies that see, hear and follow over heights) was built 2026-12-19, within its budget.
  I3-900 (paths over heights) was built 2026-12-19; a search that finds no way goes over its budget. I3-910
  (breakable props), I3-920 (explosions) and I3-930 (ragdolls) were built 2026-12-19; their phone runs are still
  to be made. I3-940 (hand-made places) was built 2026-12-20; the phone's hash of the heights is still to be made.
  I3-950 (the physics shooter's module and first areas) was built 2026-12-20 as *Tumble Valley*
  (`games/tumble-valley`): a valley of 10 to 14 areas in three themes with five hand-made places, walked to the
  boss's arena by script; its phone run is still to be made. I3-960 (enemies and the boss) was built 2026-12-20:
  Scuttlers, Lobbers and Bruisers fight by area behind closed gates, and the Foreman is beaten with its own barrels
  and the arena's lifts; 24 enemies cost 0.70 ms a frame on desktop, the phone run is still to be made. I3-970
  (weapons, items, menus and saving) was built 2026-12-20: the Blaster, Scatter, Lobber and Rail found area by area,
  15 kinds of props, 8 items, upgrades at the safe place, the settings, and a save that keeps broken props and taken
  items; the phone run is still to be made. I3-980 (phone budgets) is under way: the four scripted runs (walk,
  fights, boss, still), their meter and `games/tumble-valley/dev/phone-budgets.sh` were built 2026-12-20, and the
  desktop misses (a GL mesh made while playing, the loading counted as a frame, a barrier at a NaN height, a shader
  compiled at the first break) fixed; the phone rounds are made (2026-12-21), with frame times, the worst frame and
  the `place` step missing their budgets; fixes made the same day and measured on desktop, the phone to be measured
  again. G3-5b (guide chapter
  `guide/05b-physics-shooter.md`) written and approved by the developer 2026-12-20; **Phase 5b is complete**
  since 2026-12-25, when I3-980's phone rounds were in. On 2026-12-20 the developer set the order after Phase 5b: navmeshes (6), the editor with
  tile, dungeon and terrain builders (7), the low-poly FPS (7b), the RPG (7c), then Phases 8 to 10 (`ROADMAP.md`).
  Open with the developer: whether `demos/spike-s3-02` is deleted.
- **Phase 6 (navmeshes) started 2026-12-21:** spike S3-04 (recast4j) planned in
  `spikes/S3-04-RECAST4J.md`, and the task list I3-1000 to I3-1060 and G3-6 with Draft specs F3-095 to F3-101 at
  template depth (the `ember-nav` module and building, path queries, crowds, changes and streaming, inputs from levels
  and ground, the `kit-nav` bridge, `demo-navmesh`). The grid navigation stays unchanged beside them. The
  developer approved the specs and the task list 2026-12-21, every proposal as written (the nav worker thread
  included), and the download of recast4j for S3-04.
  I3-1000 done 2026-12-21: `ember-nav` builds navmeshes solo or in tiles, saves them as bytes, builds tiles on the nav
  worker thread and draws them for debugging (F3-095; Android minSdk 24 for games that use it).
  I3-1010 done 2026-12-21: path queries (F3-096): ways with area costs and off-mesh links, nearest and random points,
  straight walks, steps along the surface, and searches spread over frames; measured on desktop only.
  I3-1020 done 2026-12-21: crowds (F3-097): `CrowdAgent`s that keep off each other, moved by the crowd or by a wanted
  velocity, over off-mesh links, with events and drawing; measured on desktop only.
  I3-1030 done 2026-12-21: changes and streaming (F3-098): doors switched without building, obstacles that have their
  tiles rebuilt on the nav worker (not the tile cache S3-04 proposed), tiles streamed around a point, and agents that
  find their way anew; measured on desktop only.
  I3-1040 done 2026-12-21: inputs (F3-099): navmeshes from levels and maps by the words `nav` and `navLink`, baked by
  `bakeNavMeshes`, and from generated ground by the new bridge `kit-nav`; measured on desktop only.
  I3-1050 done 2026-12-21: walkers (F3-100): the same brains patrol, wander and hunt on a grid or a navmesh, alone or in
  a crowd, over jumps, drops and links of the game's; two faults of `ember-nav` mended (links lost by rounding, crowd
  agents standing in each other).
  I3-1060 done 2026-12-21: `demo-navmesh` (F3-101): the Tower, the Crowd and generated Ground with grid and navmesh
  hunters side by side, budget runs and a phone script. Desktop meets every budget; in one round on the phone the crowd
  step takes 2.6 ms for 24 agents and 4.8 ms for 50 against 1 and 2 ms, which the developer accepted
  2026-12-21. The guide chapter `06-navmeshes.md` (G3-6) was
  approved by the developer 2026-12-22; the phase closes with the developer's phone rounds.
  S3-04 run 2026-12-21 on desktop and the API 23 and 24 emulators (`demos/spike-s3-04`): recast4j 1.5.12 works from
  API 24 (its path search needs an API 24 constructor), every mesh is the same everywhere, the tile cache handles
  obstacles in under 2 ms, and crowds make 20 to 60 MB of garbage a second. The phone rounds
  (`demos/spike-s3-04/phone-rounds.sh`) are the developer's; the finding is proposed.
- **Phase 7 (the editor) approved 2026-12-22:** the requirements (`EDITOR_REQUIREMENTS.md`) and ADR3-014, with the
  developer's answers: a program of the engine that opens games and demos, a shader graph, and the Synty pack for the
  sample levels (kept out of git). Spike S3-12: one program loads, reloads and changes between games in docked panels,
  with no change to the engine; accepted. All specs of the phase, F3-102 to F3-124, and the plan of spike S3-13 approved
  2026-12-22; every editor task also keeps its pages in `guide/editor/`. **I3-1100 done:** `gradlew editor` opens all 13
  games and demos, takes over changed code with Ctrl + R and survives their errors.
  **I3-1105 done:** the layout, open files and keys are remembered; tabs, menus, a search (F3) and a log with links.
  **I3-1110 done:** undo steps hold only what changed, files are written whole, and unsaved work comes back after a
  crash. **I3-1120 done:** map objects can have parents (map version 3), with a hierarchy panel, groups, and copy
  between maps. **I3-1130 done:** prefabs can have children, also in pools; the editor
  builds them, makes them from objects of a map, applies changes to them and unpacks them.
  **I3-1140 done:** an asset browser with pictures, dragging into maps and fields, import of glTF, FBX and OBJ (through
  Blender), pictures and sounds, renaming everywhere. **I3-1150 done:** Blender's keys in the
  scene view, picking by real shapes, hiding and locking, values of many objects at once, materials.
  **I3-1151 done:** files to open in groups, projects open in the scene with their start map.
  **I3-1160 done:** the game runs in its own panel beside the scene, with unsaved maps; F2 is out of the games.
  **I3-1162 done:** one click builds, installs and starts the open map on a phone or emulator, with its log in the
  editor. **I3-1165 done:** exits from map to map (`kit.travel`), made and checked in the editor; the Physics demo's
  yard and works are linked. **I3-1152 done:** several cameras (`renderer.views()`): split screen and pictures in the
  world; two or four views, a camera's picture and a second map in the editor.
  **I3-1155 done:** environments, lights and post effects made in the editor; environment files hold effects and days
  (version 2), and areas in a map have their own. **S3-13 run:** tiles, terrain and trees hold 60 frames a second on
  the phone. **I3-1170 done:** tile sets and tile maps in games (`ember.tiles`, F3-109), solid, walkable and changed while
  playing; new demo `demo-tiles`. **I3-1180 done:** tile maps and tile sets are painted and made in the
  editor (F3-110). **I3-1190 done:** dungeons from a seed and rules
  (`kit.procgen`, F3-111), played in `demo-tiles`. **I3-1200 done:** the dungeon builder in
  the editor (F3-112). **I3-1210 done:** landscapes with layers, holes and collision in maps (`ember.terrain`,
  F3-113), with a valley in `demo-tiles`. **I3-1220 done:** terrain is
  made and sculpted in the editor (F3-114). **I3-1230 done:** layers by rule and brush,
  paths and lakes (F3-115). **I3-1240 done:** grass, trees and painted prefabs (F3-116).
  **I3-1241 done:** effects of several emitters
  with curves, forces, hits and events (F3-120). **I3-1242 done:** trails, blade trails and
  beams (F3-121). **I3-1243 done:** the particle editor (F3-122). **I3-1245 done:** the
  shader graph (F3-119). **I3-1250 done:** `demo-editor` with a house, a crypt and a valley, navmeshes in the editor,
  the budgets measured (F3-117). **G3-7 done:** the guide chapter
  `guide/07-editor.md`, whose house is built and played by a script (`EditorChecks`, part `guide`). That run found and
  fixed two mistakes: objects placed in a view without perspective landed at the map's origin, and `demo-editor` did
  not play a map without a guard's round. The developer said on 2026-12-23 to take the best default for approvals and
  go on, so the phase is taken as complete; the chapter waits to be read, and a level built by a person (success
  criterion 2 of `EDITOR_REQUIREMENTS.md`) is still open.
- **Phase 7b, low-poly FPS (2026-12-23):** the first-person camera and crouching (F3-127), view models (F3-128),
  weapons that hit at once with ammunition and recoil (F3-129), cover and squads (F3-130), and `demo-fps` (F3-131) with
  guide chapter `guide/07b-first-person.md` are done; the phone plays it through at 60 fps
  (`tools/dev-scripts/phone-fps.sh`). **Still open for the gate:** the developer's reading and playing.
- **Phase 7c, the 3D RPG (2026-12-23), its gate met:** conversations in Ink (F3-132) and their camera (F3-133), quests
  (F3-134), things in the hand and equipment (F3-135), the clock and schedules (F3-136), and `demo-rpg3d` (F3-137) with
  guide chapter `guide/07c-rpg.md`, approved. A script plays the main quest on the desktop and on the phone; the phone
  holds 60 fps in all runs (`tools/dev-scripts/phone-rpg.sh`). Nobody has judged yet how it plays by hand.
- **Phase 8, racing (2026-12-23):** cars on ray-cast wheels (F3-138), tracks, laps and places (F3-139), drivers
  (F3-140), their camera (F3-141) and `demo-racing` with two tracks (F3-142) are done; the phone holds 60 fps with six
  cars (`tools/dev-scripts/phone-racing.sh`). Guide chapter `guide/08-racing.md` is approved
  (G3-8). Nobody has driven it by hand yet.
  Next: Phase 9, simulation and strategy: F3-143 to F3-152 are approved (2026-12-23). Spike S3-05 is run: 200
  animated units hold 60 fps on the phone, 500 on the desktop. **I3-1500 done:** baked clips, `DetailLevels` and `Model.tint` (F3-143). **I3-1510 done:** `StrategyCamera` and
  `Gestures` (F3-144). **I3-1520 done:** `kit.selection`, choosing units and giving orders (F3-145).
  **I3-1530 done:** `kit.strategy` with groups that walk and formations (F3-146). **I3-1540 done:** fights by order, fog of war, `GroundShade` (F3-147). **I3-1550 done:** resources, building, production (F3-148). **I3-1560 done:** colonists, jobs, game speed (F3-149). **I3-1570 done:** the computer player (F3-150).
  **I3-1580 done:** `demo-strategy` (F3-151).
  **I3-1590 done:** `demo-sim` (F3-152).
  Guide chapter `guide/09-strategy-and-simulation.md` is approved, so the gate G3-9 is met.
  Nobody has played either demo by hand.
- **Phase 10, semirealistic on the desktop:** the plan of spike S3-06 and the specs F3-153 to F3-165 are
  approved (2026-12-23). Spike S3-06 is run: clustered forward lighting, 1.6 ms of GPU time with 68 lamps at 2560 x
  1440; the finding and ADR3-015 are accepted. **I3-1600 done:** light
  brighter than white, exposure and tone mapping (F3-153). **I3-1610
  done:** light and reflections from the sky and from probes (F3-154). **I3-1620 done:** four
  shadow maps for the sun and shadows of lamps (F3-155). **I3-1630 done:** up to 256
  lamps in view, listed for blocks of it (F3-156). **I3-1635 done:** fog that lamps, sun and moon
  shine into, and a night sky (F3-166). **I3-1640 done:** darker corners and
  contact shadows, from a first pass for depth (F3-157). **I3-1650 done:** smooth edges, depth of field and motion blur (F3-158). **I3-1660
  done:** simpler models far away, fixed models joined, nothing drawn behind walls (F3-159). **I3-1670 done:**
  materials made of pictures, a dozen surfaces by script (F3-160). **I3-1680 done:** aiming over the shoulder, arms
  and legs that reach (F3-161). **I3-1690 done:** taking cover as a player, `kit.cover` (F3-162). **I3-1700 done:**
  weapons close to the eye with sights, a scope and reloading in steps (F3-163). **I3-1710 done:**
  `demo-tps`, the Dry Dock over the shoulder (F3-164). **I3-1720 done:** `demo-fps-hd`, the Depot with the new look
  (F3-165). **G3-10 written:** guide chapter `10-semirealistic.md`. **Open, all with the developer:** playing both
  demos, reviewing the chapter, and judging the dark mood on phones. **I3-1730 done:** all of
  its parts for `LOW_POLY`, each with a switch, measured on the phone (F3-167).
- **Editor, 2026-12-26, on the branch `feature/editor-greybox-look-export`, to be reviewed and merged by the developer:** placing by collision
  (I3-1256, F3-169), the greybox builder (I3-1257 to 1259, F3-170), six colour themes with icons and the system's letters (I3-1260, F3-171),
  disk space (I3-1261, F3-172), and export as a Windows .exe, an APK and a bundle (I3-1262, F3-173).
- **I3-1070 done, 2026-12-28 (F3-174), not reviewed:** the crowd's own step, planning in turns. On the phone 50 agents
  take 1.92 ms (4.88 before), 24 take 1.11 ms (2.78), a tenth over their limit.
- **Phase 11 approved, 2026-12-28:** open ends, playing together, large lands. Specs F3-175 to F3-185 and spike S3-15 are
  approved (`IMPLEMENTATION_PLAN.md`, Phase 11).
- **I3-1800 done, 2026-12-29 (F3-175), not reviewed:** tests with a stopwatch have a tag and run alone (`timingTest`), and
  what failed by chance is mended; `check` passed ten times in a row.
- **I3-1810 done, 2026-12-29 (F3-176), not reviewed:** streamed rooms are built in steps and saves spread over frames. On
  the phone streaming takes 4.3 ms in the worst frame (9.7 before).
- **I3-1820 done, 2026-12-29 (F3-177), not reviewed:** in `demo-world` and `ember-shooter` enemies walk round crates,
  pillars and shut doors (`RoomNav`). How the fights feel is still to be judged by playing.
- **I3-1830 ended by its measurement, 2026-12-29 (F3-178), not reviewed:** posing typically takes 0.3 to 1.1 ms on the
  phone in `demo-arena`'s full wave and less in the village, under the spec's 1.5 ms. Nothing was built.
- **I3-1840 done, 2026-12-29 (F3-179), not reviewed:** with `NavMeshSettings.links` the navmesh finds jumps and drops by
  itself; on 102 generated areas a walker took all 2,095 of them. Off by default, on in `demo-navmesh`'s Ground scene; a
  tile builds 22% longer on the phone.
- **I3-1841 done, 2027-01-01 (F3-179), not reviewed:** smashed and pushed props open generated ground again, and a
  crowd's shortcuts work. They save the hoped-for 3% nowhere, but find ways that open later.
- **I3-1850 done, 2027-01-01 (F3-180), not reviewed:** `context.playerInputs()` has a seat with an input of its own for
  each of up to four people. Checked with made up gamepads only.
- **I3-1860 done, 2027-01-01 (F3-181), not reviewed:** `GroupCamera` keeps several figures in one picture, and
  `SplitScreen` gives each seat a part of the window with camera, HUD, see-through window and ears.
- **I3-1870 done, 2027-01-01 (F3-182), not reviewed:** `demo-coop`, one to four people in a yard with a lobby, three
  waves and a boss, helping each other up (`kit.common`'s `Downed`). Within its limits on desktop and phone; not
  played by two people yet.
- **S3-15 run and I3-1880 done, 2027-01-01 (F3-183), not reviewed:** lands of up to 2 x 2 km work on the phone.
  `ember.land` loads pieces of 128 m round the player; ADR3-016.
- **I3-1890 done, 2027-01-01 (F3-184), not reviewed:** lands are made in the editor: ground over the edges of up to
  nine pieces with one undo, an overview, the far view, checking and mending.
- **I3-1900 done, 2027-01-01 (F3-185), not reviewed:** `demo-wilds`, a land of 1 x 1 km on foot and by car without a
  loading picture. The phone holds 60 frames a second in all three scripts. Not played by hand yet.
- **G3-11 written, 2027-01-01, not read by the developer:** guide chapter `guide/11-together-and-far.md`. With it every
  task of the plan is built; what is left is the developer's reading and playing.
- **Next:** the developer's own full run of the slice, needed before Phase 4 is complete. G3-4 (guide chapter `04-making-a-game.md`) written and approved by the developer 2026-12-15. I3-600 (the vertical slice, F3-053) implemented 2026-12-15. I3-590 (phone budgets, F3-052, ADR3-012) implemented 2026-12-15: 60 FPS on the phone in the walk and the Warden fight. I3-580 (menus, settings and sound, F3-051) implemented 2026-12-15. I3-570 (run structure, F3-050) implemented 2026-12-15. I3-560 (the boss, F3-049) implemented 2026-12-15. I3-550 (weapons and upgrades, F3-048) implemented 2026-12-15. I3-520 (stats, F3-045), I3-530 (inventory, F3-046) and I3-540 (interaction, F3-047) done 2026-12-15. I3-510 (the game module `games/ember-shooter`, F3-044) and I3-505 (the default app icon, F3-054) done 2026-12-15; outlines for F3-045 to F3-053 written 2026-12-15 for review together. I3-500 (the vertical slice's scope, GD3-001) approved 2026-12-14; Phase 4 approved 2026-12-14. I3-470 (`demo-world`, F3-043; phone frame drops deferred, F3-043 risk 6), I3-460 (minimap, F3-042), I3-450 (rooms, doors, transitions, F3-041), I3-440 (world persistence, F3-040), I3-430 (sector streaming, F3-039), I3-420 (seeded generator, F3-038) and I3-410 (Blender add-on, F3-037) are done (2026-12-14). GD3-001's questions are answered (2026-12-14). Still open with the developer: whether
  `demos/spike-s3-07` is removed now that `demo-arena` replaces it, and whether `demos/spike-s3-08` is kept.

## Numbering
Ember3D's IDs carry a 3: `ADR3-xxx`, `F3-xxx` (specs), `GD3-xxx` (game design specs), `I3-xxx` (tasks), `S3-xx`
(spikes), `G3-x` (guide gates).
Numbers without the 3 in carried-over code comments refer to Ember2D's documents (`TRANSFER.md`).
