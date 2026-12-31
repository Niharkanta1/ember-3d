# Feature specs

| ID | Feature | Phase | Module / package | Status |
|---|---|---|---|---|
| F3-001 | 3D Transform and hierarchy (`F3-001-TRANSFORM.md`) | 0 | `ember-core` (`ember.ecs`) | Implemented (I3-010, 2026-11-30) |
| F3-002 | Pointer rays (`F3-002-POINTER-RAYS.md`) | 0 | `ember-core` (`ember.input`) | Implemented (I3-020, 2026-11-30) |
| F3-003 | Data layer port (`F3-003-DATA.md`) | 0 | `ember-core` (`ember.data`) | Implemented (I3-030, 2026-12-03) |
| F3-004 | Composition root port (`F3-004-APP.md`) | 0 | `ember-core` (`ember.app`, minimal `ember.render`) | Implemented (I3-040, 2026-12-03) |
| F3-005 | Launchers (`F3-005-LAUNCHERS.md`) | 0 | `ember-desktop`, `ember-android` | Implemented (I3-050, 2026-12-03) |
| F3-006 | Dev tools (`F3-006-DEVTOOLS.md`) | 0 | `ember-devtools` | Implemented (I3-060, 2026-12-03) |
| F3-007 | Build tools (`F3-007-TOOLS.md`) | 0 | `tools/*` | Implemented: API check and asset tool (I3-070), `new-game` (I3-095), 2026-12-03 |
| F3-008 | `kit-gameplay` and `kit.common` (`F3-008-KIT-COMMON.md`) | 0 | `kits/kit-gameplay` (`kit.common`) | Implemented (I3-080, 2026-12-03) |
| F3-009 | Empty 3D scene (`F3-009-EMPTY-SCENE.md`) | 0 | `demos/demo-empty`, `gradle/ember-android-app.gradle` | Implemented (I3-090, 2026-12-03) |
| F3-010 | glTF models and the world pass (`F3-010-MODELS.md`) | 1 | `ember-core` (`ember.render`, `ember.assets`) | Implemented (I3-100, 2026-12-04) |
| F3-011 | Shaders and materials (`F3-011-SHADERS-MATERIALS.md`) | 1 | `ember-core` (`ember.render`, `ember.assets`, `ember.data`) | Implemented (I3-110, I3-120, 2026-12-04) |
| F3-013 | Lights, shadow map and fog (`F3-013-LIGHTS-SHADOWS-FOG.md`) | 1 | `ember-core` (`ember.render`, `ember.data`) | Implemented (I3-130, 2026-12-04) |
| F3-014 | Frame passes, render targets and post effects (`F3-014-FRAME-GRAPH-POST.md`) | 1 | `ember-core` (`ember.render`, `ember.assets`) | Implemented (I3-140, 2026-12-04) |
| F3-015 | Outlines: inverted hulls and screen-space edges (`F3-015-OUTLINES.md`) | 1 | `ember-core` (`ember.render`, `ember.data`) | Implemented (I3-150, 2026-12-04) |
| F3-016 | Effects library: water, dissolve, hit flash, scrolling UV, rim and hologram (`F3-016-EFFECTS-LIBRARY.md`) | 1 | `ember-core` (`ember.render`, `ember.assets`), `kit-gameplay` | Implemented (I3-160, 2026-12-04) |
| F3-017 | demo-shaders: every shader, effect and post effect (`F3-017-DEMO-SHADERS.md`) | 1 | `demos/demo-shaders` | Implemented (I3-170, 2026-12-04) |
| F3-018 | Decals and instancing (`F3-018-DECALS-INSTANCING.md`) | 1 | `ember-core` (`ember.render`) | Implemented (I3-180, 2026-12-04) |
| F3-019 | Cameras (`F3-019-CAMERAS.md`) | 1 | `ember-core` (`ember.camera`), `demo-shaders` | Implemented (I3-190) |
| F3-020 | Picking, 3D debug drawing and render panels (`F3-020-PICKING-DEBUG-PANELS.md`) | 1 | `ember-core` (`ember.render`, `ember.debug`), `ember-devtools`, `demo-shaders` | Implemented (I3-200) |
| F3-021 | Level loading from glTF nodes (`F3-021-LEVEL-LOADING.md`) | 1 | `ember-core` (`ember.scene3d`, `Model.node`), `demo-empty` | Implemented (I3-210) |
| F3-022 | demo-viewer, the Phase 1 exit demo (`F3-022-DEMO-VIEWER.md`) | 1 | `demos/demo-viewer` | Implemented (I3-220) |
| F3-023 | Planar collision (`F3-023-PLANAR-COLLISION.md`) | 2 | `ember-core` (`ember.collision`, `ember.scene3d`), `ember-devtools` | Implemented (I3-300, 2026-12-06) |
| F3-024 | Model part merging (`F3-024-MODEL-PART-MERGING.md`) | 2 | `ember-core` (`assets.internal`) | Implemented (I3-305, 2026-12-06) |
| F3-025 | Grid navigation (`F3-025-GRID-NAVIGATION.md`) | 2 | `ember-core` (`ember.navgrid`) | Implemented (I3-310, 2026-12-06) |
| F3-026 | Skeletal animation playback (`F3-026-ANIMATION-PLAYBACK.md`) | 2 | `ember-core` (`ember.animation`, `render.internal`) | Implemented (I3-320, 2026-12-06) |
| F3-027 | Twin-stick controls (`F3-027-TWIN-STICK-CONTROLS.md`) | 2 | `ember-core` (`ember.input`) | Implemented (I3-330, 2026-12-06) |
| F3-028 | `kit.character`: top-down movement and dodge (`F3-028-KIT-CHARACTER.md`) | 2 | `kit-gameplay` (`kit.character`) | Implemented (I3-340, 2026-12-06) |
| F3-029 | `kit.combat`: weapons, projectiles and hits (`F3-029-KIT-COMBAT.md`) | 2 | `kit-gameplay` (`kit.combat`, `kit.common`) | Implemented (I3-350, 2026-12-06) |
| F3-030 | `kit.ai`: perception, state machines and swarm movement (`F3-030-KIT-AI.md`) | 2 | `kit-gameplay` (`kit.ai`, `kit.common`) | Implemented (I3-360, 2026-12-06) |
| F3-031 | 3D particles (`F3-031-PARTICLES.md`) | 2 | `ember-core` (`ember.particles`, `ember.render`), `kit-gameplay` (`kit.combat`) | Implemented (I3-370, 2026-12-06) |
| F3-032 | Positional sound (`F3-032-POSITIONAL-SOUND.md`) | 2 | `ember-core` (`ember.audio`), `kit-gameplay` (`kit.combat`) | Implemented (I3-380, 2026-12-06) |
| F3-033 | demo-arena: the Phase 2 exit demo (`F3-033-DEMO-ARENA.md`) | 2 | `demos/demo-arena`; `ember-core` (`ember.navgrid`) | Implemented (I3-390, 2026-12-06) |
| F3-034 | Windows launch scripts (`F3-034-WINDOWS-LAUNCH-SCRIPTS.md`) | 1 | repository-root development scripts | Implemented (I3-225, 2026-12-06) |
| F3-035 | Room modules: footprint, role and sockets read from the glTF (`F3-035-ROOM-MODULES.md`) | 3 | `ember-core` (`ember.scene3d`) | Implemented (I3-400, 2026-12-14) |
| F3-036 | View culling: models outside the camera's view and the shadow box are not drawn (`F3-036-VIEW-CULLING.md`) | 3 | `ember-core` (`ember.render`, `render.internal`, `ember.debug`) | Implemented (I3-405, 2026-12-14) |
| F3-037 | Blender add-on: panel, checks, one-click export (`F3-037-BLENDER-ADDON.md`) | 3 | `tools/blender-addon` | Implemented 2026-12-14 |
| F3-038 | Seeded generator: sectors, room graphs, golden hashes (`F3-038-SEEDED-GENERATOR.md`) | 3 | `kit-gameplay` (`kit.procgen`) | Implemented 2026-12-14 |
| F3-039 | Sector streaming: generate on approach, load within a frame budget (`F3-039-SECTOR-STREAMING.md`) | 3 | `kit-gameplay` (`kit.procgen`) | Implemented 2026-12-14 |
| F3-040 | World persistence: seed, version, room state, migrations (`F3-040-WORLD-PERSISTENCE.md`) | 3 | `kit-gameplay` (`kit.procgen`), `ember.save` | Implemented 2026-12-14 |
| F3-041 | Rooms, doors and transitions; the safe room (`F3-041-ROOMS-DOORS-TRANSITIONS.md`) | 3 | `kit-gameplay` | Implemented 2026-12-14 |
| F3-042 | Minimap and room reveal (`F3-042-MINIMAP.md`) | 3 | `kit-gameplay` (`kit.procgen`) | Implemented 2026-12-14 |
| F3-043 | demo-world: the Phase 3 exit demo (`F3-043-DEMO-WORLD.md`) | 3 | `demos/demo-world` | Implemented 2026-12-14 |
| F3-044 | The game module: Ember Shooter (`F3-044-GAME-MODULE.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-045 | Stats and modifiers (`F3-045-STATS.md`) | 4 | `kit-gameplay` (`kit.stats`) | Implemented 2026-12-15 |
| F3-046 | Inventory and loot (`F3-046-INVENTORY.md`) | 4 | `kit-gameplay` (`kit.inventory`) | Implemented 2026-12-15 |
| F3-047 | Interaction (`F3-047-INTERACTION.md`) | 4 | `kit-gameplay` (`kit.interaction`) | Implemented 2026-12-15 |
| F3-048 | Weapons and upgrades (`F3-048-WEAPONS-UPGRADES.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-049 | The boss: the Warden (`F3-049-BOSS.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-050 | Run structure (`F3-050-RUN-STRUCTURE.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-051 | Menus, settings and sound mix (`F3-051-MENUS-SETTINGS-SOUND.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-052 | Phone budgets (`F3-052-PHONE-BUDGETS.md`) | 4 | `kit.procgen`, `ember-core`, the game | Implemented 2026-12-15 |
| F3-053 | The vertical slice (`F3-053-VERTICAL-SLICE.md`) | 4 | `games/ember-shooter` | Implemented 2026-12-15 |
| F3-054 | The default app icon (`F3-054-APP-ICON.md`) | 4 | `gradle/`, `ember-desktop`, every launcher, `tools/new-game` | Implemented 2026-12-15 |
| F3-055 | The editor base: edit mode, camera, handles, snapping, undo (`F3-055-EDITOR-BASE.md`) | 4b | `ember-devtools`; `ember-core` (`ember.data`, `ember.assets`) | Implemented 2026-12-15 |
| F3-056 | The prefab editor: components, fields, preview, save, new prefabs without a restart (`F3-056-PREFAB-EDITOR.md`) | 4b | `ember-devtools`; `ember-core` (`ember.data`, `ember.assets.internal`, `ember.app`) | Implemented 2026-12-15 |
| F3-057 | Map files: placed objects in JSON over a glTF base, loaded as a level (`F3-057-MAP-FILES.md`) | 4b | `ember-core` (`ember.scene3d`), `tools/asset-tools` | Implemented (I3-630, 2026-12-15) |
| F3-058 | The map editor: place, change, save and play maps in a dev build (`F3-058-MAP-EDITOR.md`) | 4b | `ember-devtools`, `ember-core` (`ember.scene3d`, `ember.app`), `games/ember-shooter` | Implemented (I3-640, 2026-12-16) |
| F3-059 | Rooms in the editor: size, role, door sockets and checks; maps as room modules (`F3-059-ROOMS-IN-THE-EDITOR.md`) | 4b | `ember-core` (`ember.scene3d`), `ember-devtools`, `games/ember-shooter` | Implemented (I3-650, 2026-12-16) |
| F3-060 | Physics base: rigid bodies on Jolt (`F3-060-PHYSICS-BASE.md`) | 5 | `ember-physics`, `ember-core` (`ember.ecs`), `demos/demo-physics` | Implemented (I3-700, 2026-12-16) |
| F3-061 | Physics queries, triggers and contacts (`F3-061-PHYSICS-QUERIES-AND-EVENTS.md`) | 5 | `ember-physics`, `demos/demo-physics` | Implemented (I3-710, 2026-12-16) |
| F3-062 | Physics in levels and maps (`F3-062-PHYSICS-IN-LEVELS.md`) | 5 | `ember-core` (`ember.scene3d`, `ember.data`, `ember.assets`), `ember-physics`, `ember-devtools`, `tools/blender-addon`, `demos/demo-physics` | Implemented (I3-720, 2026-12-16) |
| F3-063 | Joints and moving platforms (`F3-063-JOINTS-AND-PLATFORMS.md`) | 5 | `ember-physics`, `ember-core` (`ember.scene3d`), `demos/demo-physics` | Implemented 2026-12-16 |
| F3-064 | The capsule character: slopes, steps, platforms, pushing (`F3-064-CAPSULE-CHARACTER.md`) | 5 | `kit-gameplay` (`kit.character`), `ember-physics`, `kit-physics` (new), `demos/demo-physics` | Implemented 2026-12-17 |
| F3-065 | Platformer abilities: jumps, walls, ledges, one-way bodies (`F3-065-PLATFORMER-ABILITIES.md`) | 5 | `kit-gameplay` (`kit.character`), `kit-physics`, `ember-physics`, `demos/demo-physics` | Implemented 2026-12-17 |
| F3-066 | Follow and side-view cameras (`F3-066-FOLLOW-AND-SIDE-CAMERAS.md`) | 5 | `ember-core` (`ember.camera`), `kit-physics` | Implemented 2026-12-17 |
| F3-067 | The pose blender (`F3-067-POSE-BLENDER.md`) | 5 | `ember-core` (`ember.animation`) | Implemented 2026-12-17 |
| F3-068 | Animation layers, root motion and events (`F3-068-LAYERS-ROOT-MOTION-EVENTS.md`) | 5 | `ember-core` (`ember.animation`), `kit-gameplay` | Implemented 2026-12-17 |
| F3-069 | The animation state machine (`F3-069-ANIMATION-STATE-MACHINE.md`) | 5 | `ember-core` (`ember.animation`), `kit-gameplay` | Implemented 2026-12-17 |
| F3-070 | The side-view platformer demo (`F3-070-DEMO-PLATFORMER25D.md`) | 5 | `demos/demo-platformer25d`, `demos/platformer-common` | Implemented 2026-12-17 (I3-800); one budget missed, the developer's judgement open |
| F3-071 | The third-person platformer demo (`F3-071-DEMO-PLATFORMER3D.md`) | 5 | `demos/demo-platformer3d` | Implemented 2026-12-17 (I3-810); one budget missed, the developer's judgement open |
| F3-072 | Sky and environment files (`F3-072-SKY-AND-ENVIRONMENT.md`) | 5 | `ember-core` (`ember.render`, `ember.scene3d`), `ember-devtools` | Implemented 2026-12-17 |
| F3-073 | Fog and shadows (`F3-073-FOG-AND-SHADOWS.md`) | 5 | `ember-core` (`ember.render`), `kit-gameplay`, `kit-physics` | Implemented 2026-12-17 |
| F3-074 | Weather and ambient effects (`F3-074-WEATHER-AND-AMBIENCE.md`) | 5 | `ember-core` (`ember.particles`, `ember.render`) | Implemented 2026-12-17, 600 particles over the phone budget |
| F3-075 | Prototype: aiming and jumping from above (`F3-075-PROTO-HEIGHTS.md`) | 5b | `demos/proto-heights` | Implemented (I3-820, 2026-12-18); fixed after the developer played it |
| F3-076 | Height-field and cylinder shapes (`F3-076-HEIGHT-FIELD-AND-CYLINDER.md`) | 5b | `ember-physics` | Implemented 2026-12-18, the first make on the phone about 3 ms (accepted) |
| F3-077 | Render fixes: grey textures, blend while playing (`F3-077-RENDER-FIXES.md`) | 5b | `ember-core` (`ember.assets`, `ember.render`) | Implemented 2026-12-18 |
| F3-078 | Generated ground (`F3-078-GENERATED-GROUND.md`) | 5b | `kit-gameplay` (`kit.procgen`), `ember-core`, `kit-physics` | Implemented 2026-12-18 |
| F3-079 | Scattering and the checks (`F3-079-SCATTERING-AND-CHECKS.md`) | 5b | `kit-gameplay` (`kit.procgen`), `kit-physics` | Implemented 2026-12-18 |
| F3-080 | Ground cover: grass and trees (`F3-080-GRASS-AND-TREES.md`) | 5b | `ember-core` (`ember.render`), `kit.procgen` | Implemented 2026-12-19; phone rounds in F3-094 |
| F3-081 | See-through window (`F3-081-SEE-THROUGH-WINDOW.md`) | 5b | `ember-core` (`ember.render`) | Implemented 2026-12-19; 0.5 to 0.7 ms on the phone against 0.3 |
| F3-082 | Water areas (`F3-082-WATER-AREAS.md`) | 5b | `ember-physics`, `kit.character`, `kit-physics` | Implemented 2026-12-19 |
| F3-083 | Render scale by quality tier (graphics levels) (`F3-083-RENDER-SCALE-BY-TIER.md`) | 5b | `ember-core` (`ember.render`) | Implemented 2026-12-19 |
| F3-084 | Shooter movement, shots and hits on physics (`F3-084-SHOOTER-ON-PHYSICS.md`) | 5b | `kit.combat`, `kit.common`, `kit.character`, `kit-physics` | Implemented 2026-12-19 |
| F3-085 | Senses and swarm movement on physics (`F3-085-SENSES-AND-SWARM-ON-PHYSICS.md`) | 5b | `kit.ai`, `kit.common`, `kit-physics` | Implemented 2026-12-19 |
| F3-086 | Path finding over heights (`F3-086-PATHS-OVER-HEIGHTS.md`) | 5b | `ember-core` (`ember.navgrid`), `kit.procgen`, `kit.ai` | Implemented 2026-12-19 |
| F3-087 | Breakable props (`F3-087-BREAKABLE-PROPS.md`) | 5b | `kit-physics` | Implemented 2026-12-19; phone rounds in F3-094 |
| F3-088 | Explosions (`F3-088-EXPLOSIONS.md`) | 5b | `kit-physics` | Implemented 2026-12-19; phone run pending |
| F3-089 | Ragdolls (`F3-089-RAGDOLLS.md`) | 5b | `ember-physics` | Implemented 2026-12-19; phone run pending |
| F3-090 | Hand-made places on generated ground (`F3-090-HAND-MADE-PLACES.md`) | 5b | `kit.procgen`, `ember-devtools`, `ember.scene3d` | Implemented 2026-12-20; phone rounds in F3-094 |
| F3-091 | The physics shooter: game module and first areas (`F3-091-PHYSICS-SHOOTER-GAME-AND-AREAS.md`) | 5b | `games/tumble-valley` | Implemented 2026-12-20; phone rounds in F3-094 |
| F3-092 | The physics shooter: enemies and the boss (`F3-092-PHYSICS-SHOOTER-ENEMIES-AND-BOSS.md`) | 5b | `games/tumble-valley` | Implemented 2026-12-20; phone rounds in F3-094 |
| F3-093 | The physics shooter: weapons, items, menus and saving (`F3-093-PHYSICS-SHOOTER-WEAPONS-ITEMS-MENUS-SAVING.md`) | 5b | `games/tumble-valley` | Implemented 2026-12-20; phone rounds in F3-094 |
| F3-094 | Phone budgets for the physics shooter (`F3-094-PHYSICS-SHOOTER-PHONE-BUDGETS.md`) | 5b | the game, any module | Done 2026-12-25, measured on the phone |
| F3-095 | The `ember-nav` module and building navmeshes (`F3-095-NAVMESH-MODULE-AND-BUILDING.md`) | 6 | `ember-nav` (`ember.nav`) | Implemented 2026-12-21 (desktop numbers) |
| F3-096 | Path queries on navmeshes (`F3-096-NAVMESH-PATH-QUERIES.md`) | 6 | `ember-nav` (`ember.nav`) | Implemented 2026-12-21 (desktop numbers) |
| F3-097 | Crowds on navmeshes (`F3-097-NAVMESH-CROWDS.md`) | 6 | `ember-nav` (`ember.nav`) | Implemented 2026-12-21 (desktop numbers) |
| F3-098 | Navmesh changes and streaming (`F3-098-NAVMESH-CHANGES-AND-STREAMING.md`) | 6 | `ember-nav` (`ember.nav`) | Implemented 2026-12-21 (desktop numbers) |
| F3-099 | Navmesh inputs from levels, maps and generated ground (`F3-099-NAVMESH-INPUTS-FROM-LEVELS-AND-GROUND.md`) | 6 | `ember-nav`, `kit-nav`, `tools/asset-tools` | Implemented 2026-12-21 (desktop numbers) |
| F3-100 | `kit-nav`: the AI kit on navmeshes (`F3-100-KIT-NAV-BRIDGE.md`) | 6 | `kit-gameplay` (`kit.ai`), `kit-nav` | Implemented 2026-12-21 (speed not measured) |
| F3-101 | `demo-navmesh`: agents and crowds on navmeshes (`F3-101-DEMO-NAVMESH.md`) | 6 | `demos/demo-navmesh` | Implemented 2026-12-21 (phone: crowd step over budget, accepted) |
| F3-102 | The editor program and projects (`F3-102-EDITOR-PROGRAM.md`) | 7 | new `ember-editor` (`dev.ember3d.editor`), `ember-core` (`ember.app`), Gradle | Implemented 2026-12-22 |
| F3-103 | Undo, saving and recovery (`F3-103-EDITS-SAVING-RECOVERY.md`) | 7 | `ember-devtools`, `ember-editor` | Implemented 2026-12-22 |
| F3-104 | Groups in maps, and the hierarchy panel (`F3-104-HIERARCHY-AND-GROUPS.md`) | 7 | `ember-core` (`ember.scene3d`), `ember-devtools`, `ember-editor` | Implemented 2026-12-22 |
| F3-105 | Prefabs with children (`F3-105-PREFAB-CHILDREN.md`) | 7 | `ember-core` (`ember.data`), kits, `ember-devtools`, `ember-editor` | Implemented 2026-12-22 |
| F3-106 | Asset browser and import (`F3-106-ASSET-BROWSER-IMPORT.md`) | 7 | `ember-editor`, `ember-devtools`, `tools/asset-tools` | Implemented 2026-12-22 |
| F3-107 | Scene view with Blender's keys, inspector, materials (`F3-107-SCENE-VIEW-INSPECTOR-MATERIALS.md`) | 7 | `ember-editor`, `ember-devtools`, `ember-core` | Implemented 2026-12-22 |
| F3-108 | Play mode (`F3-108-PLAY-MODE.md`) | 7 | `ember-editor`, `ember-android` | Approved 2026-12-22, changed the same day |
| F3-109 | Tile sets and tile maps in games (`F3-109-TILE-MAPS.md`) | 7 | `ember-core` (new `ember.tiles`, `ember.scene3d`), bridges in `ember-physics`, `ember-nav` | Implemented 2026-12-22 |
| F3-110 | The tile builder (`F3-110-TILE-BUILDER.md`) | 7 | `ember-devtools`, `ember-editor`, `ember-core` | Implemented 2026-12-23 |
| F3-111 | The dungeon generator (`F3-111-DUNGEON-GENERATOR.md`) | 7 | `kit-gameplay` (`kit.procgen`), `ember-nav`, `ember-core` | Implemented 2026-12-23 |
| F3-112 | The dungeon builder (`F3-112-DUNGEON-BUILDER.md`) | 7 | `ember-editor` | Implemented 2026-12-23 |
| F3-113 | Terrain in games (`F3-113-TERRAIN.md`) | 7 | `ember-core` (new `ember.terrain`, `ember.scene3d`), bridges in `ember-physics`, `ember-nav` | Implemented 2026-12-23 |
| F3-114 | Sculpting terrain (`F3-114-TERRAIN-SCULPTING.md`) | 7 | `ember-editor` | Implemented 2026-12-23 |
| F3-115 | Terrain layers, paths and water (`F3-115-TERRAIN-LAYERS-WATER.md`) | 7 | `ember-editor`, `ember-core` (`ember.terrain`) | Implemented 2026-12-23 |
| F3-116 | Grass, trees and painted prefabs (`F3-116-TERRAIN-PLANTS-PREFABS.md`) | 7 | `ember-editor`, `ember-core` (`ember.terrain`) | Implemented 2026-12-23 |
| F3-117 | `demo-editor`, navmeshes in the editor, and the budgets (`F3-117-DEMO-EDITOR.md`) | 7 | `demos/demo-editor`, `ember-editor` | Implemented 2026-12-23 |
| F3-118 | The editor's workspace (`F3-118-EDITOR-WORKSPACE.md`) | 7 | `ember-editor`, `ember-devtools` | Implemented 2026-12-22 |
| F3-119 | Shader graph (`F3-119-SHADER-GRAPH.md`) | 7 | `ember-editor` | Implemented 2026-12-23 |
| F3-120 | The particle system (`F3-120-PARTICLE-SYSTEM.md`) | 7 | `ember-core` (`ember.particles`), `ember-physics` | Implemented 2026-12-23 |
| F3-121 | Trails and beams (`F3-121-TRAILS-AND-BEAMS.md`) | 7 | `ember-core` (`ember.particles`) | Implemented 2026-12-23 |
| F3-122 | The particle editor (`F3-122-PARTICLE-EDITOR.md`) | 7 | `ember-editor` | Implemented 2026-12-23 |
| F3-123 | Several cameras and viewports (`F3-123-VIEWPORTS-AND-CAMERAS.md`) | 7 | `ember-core` (`ember.render`), `ember-editor` | Approved 2026-12-22, changed the same day |
| F3-124 | Environment, lights and post effects as data (`F3-124-ENVIRONMENT-LIGHTS-POST-EFFECTS.md`) | 7 | `ember-core` (`ember.render`, `ember.scene3d`), `ember-editor` | Approved 2026-12-22 |
| F3-125 | Grouped Open list, the scene first, all menus (`F3-125-OPEN-LIST-AND-DEFAULT-SCENE.md`) | 7 | `ember-editor`, `ember-devtools` | Implemented 2026-12-22 |
| F3-126 | Exits from map to map (`F3-126-MAP-EXITS.md`) | 7 | `kits/kit-gameplay`, `ember-editor` | Approved 2026-12-22 |
| F3-127 | First-person camera, look and crouching (`F3-127-FIRST-PERSON-CAMERA.md`) | 7b | `ember-core` (`ember.camera`), `kit-gameplay`, `kit-physics` | Implemented 2026-12-23, not reviewed |
| F3-128 | View models: hands and weapons before the camera (`F3-128-VIEW-MODEL.md`) | 7b | `ember-core` (`ember.render`, `ember.camera`) | Implemented 2026-12-23, not reviewed |
| F3-129 | Hitscan weapons, ammunition and recoil (`F3-129-HITSCAN-WEAPONS.md`) | 7b | `kit-gameplay` (`kit.combat`) | Implemented 2026-12-23, not reviewed |
| F3-130 | Cover and squads (`F3-130-COVER-AND-SQUADS.md`) | 7b | `kit-gameplay` (`kit.ai`) | Implemented 2026-12-23, not reviewed |
| F3-131 | `demo-fps`: a low-poly first-person level (`F3-131-DEMO-FPS.md`) | 7b | `demos/demo-fps` | Implemented 2026-12-23, not reviewed |
| F3-132 | Conversations written in Ink (`F3-132-DIALOGUE.md`) | 7c | `kit.dialogue`, `tools/asset-tools`, editor | Implemented 2026-12-23 |
| F3-133 | The camera of a conversation (`F3-133-TALK-CAMERA.md`) | 7c | `kit.dialogue` | Implemented 2026-12-23 |
| F3-134 | Quests (`F3-134-QUESTS.md`) | 7c | `kit.quests`, editor | Implemented 2026-12-23 |
| F3-135 | Things in the hand, and equipment (`F3-135-EQUIPMENT.md`) | 7c | `ember.animation`, `kit.equipment` | Implemented 2026-12-23 |
| F3-136 | A clock, and people with a day (`F3-136-SCHEDULES.md`) | 7c | `kit.common`, `kit.ai`, editor | Implemented 2026-12-23 |
| F3-137 | `demo-rpg3d`: a village, a crypt, a quest (`F3-137-DEMO-RPG.md`) | 7c | `demos/demo-rpg3d` | Implemented 2026-12-23 |
| F3-138 | Vehicles on ray-cast wheels (`F3-138-VEHICLES.md`) | 8 | `kit.vehicle`, `kit.physics` | Implemented 2026-12-23; not reviewed yet |
| F3-139 | Tracks, checkpoints and laps (`F3-139-TRACKS-AND-LAPS.md`) | 8 | `kit.vehicle` | Implemented 2026-12-23; not reviewed yet |
| F3-140 | Drivers (`F3-140-DRIVERS.md`) | 8 | `kit.vehicle` | Implemented 2026-12-23; not reviewed yet |
| F3-141 | The camera of a car (`F3-141-VEHICLE-CAMERA.md`) | 8 | `kit.vehicle` | Implemented 2026-12-23; not reviewed yet |
| F3-142 | `demo-racing`: two tracks (`F3-142-DEMO-RACING.md`) | 8 | `demos/demo-racing` | Implemented 2026-12-23; not reviewed yet |
| F3-143 | Many animated models at once, and detail by distance (`F3-143-UNIT-CROWDS.md`) | 9 | `ember.render`, `ember.animation` | Implemented 2026-12-23 |
| F3-144 | The camera of a strategy game (`F3-144-STRATEGY-CAMERA.md`) | 9 | `ember.camera`, `ember.input` | Implemented 2026-12-23 |
| F3-145 | Selection and orders (`F3-145-SELECTION-AND-ORDERS.md`) | 9 | `kit.selection` | Implemented 2026-12-23 |
| F3-146 | Groups that walk, and formations (`F3-146-GROUP-MOVEMENT.md`) | 9 | `kit.strategy` | Implemented 2026-12-23 |
| F3-147 | Units that fight, and the fog of war (`F3-147-UNIT-COMBAT-AND-FOG.md`) | 9 | `kit.strategy`, `ember.render` | Implemented 2026-12-23 |
| F3-148 | Resources, building and production (`F3-148-RESOURCES-AND-BUILDING.md`) | 9 | `kit.strategy` | Implemented 2026-12-23 |
| F3-149 | Colonists, jobs and time controls (`F3-149-JOBS-AND-TIME.md`) | 9 | `kit.strategy`, `kit.common` | Implemented 2026-12-23 |
| F3-150 | A computer player (`F3-150-COMMANDER.md`) | 9 | `kit.strategy` | Implemented 2026-12-23 |
| F3-151 | `demo-strategy` and its budgets (`F3-151-DEMO-STRATEGY.md`) | 9 | `demos/demo-strategy` | Implemented 2026-12-23 |
| F3-152 | `demo-sim` and its budgets (`F3-152-DEMO-SIM.md`) | 9 | `demos/demo-sim` | Implemented 2026-12-23 |
| F3-153 | Light brighter than white: HDR, exposure and tone mapping (`F3-153-HDR-AND-TONE-MAPPING.md`) | 10 | `ember.render` | Implemented 2026-12-23 |
| F3-154 | Light and reflections from the surroundings (`F3-154-IMAGE-BASED-LIGHT.md`) | 10 | `ember.render`, `ember.assets` | Implemented 2026-12-24 |
| F3-155 | Shadows near and far, and shadows of lamps (`F3-155-CASCADED-SHADOWS.md`) | 10 | `ember.render` | Implemented 2026-12-24; contact shadows moved to F3-157 |
| F3-156 | Many lights at once (`F3-156-MANY-LIGHTS.md`) | 10 | `ember.render` | Implemented 2026-12-24 |
| F3-157 | Darker corners: ambient occlusion (`F3-157-AMBIENT-OCCLUSION.md`) | 10 | `ember.render` | Implemented 2026-12-24 |
| F3-158 | Smooth edges, depth of field and motion blur (`F3-158-ANTI-ALIASING-AND-LENS.md`) | 10 | `ember.render` | Implemented 2026-12-24 |
| F3-159 | Large scenes: simpler models far away, and nothing drawn behind walls (`F3-159-LARGE-SCENES.md`) | 10 | `ember.render`, `ember.scene3d`, `tools/asset-tools` | Implemented 2026-12-25 |
| F3-160 | Materials with textures, and where they come from (`F3-160-PBR-CONTENT.md`) | 10 | `tools/asset-tools`, `ember.assets`, `ember.render`, editor | Implemented 2026-12-25 |
| F3-161 | Aiming over the shoulder (`F3-161-THIRD-PERSON-AIM.md`) | 10 | `ember.camera`, `ember.animation`, `kit.character`, `kit.combat` | Implemented 2026-12-25 |
| F3-162 | Taking cover (`F3-162-PLAYER-COVER.md`) | 10 | `kit.cover`, `kit.ai` | Implemented 2026-12-25 |
| F3-163 | Weapons close to the eye (`F3-163-HD-VIEW-MODELS.md`) | 10 | `ember.camera`, `kit.combat`, editor | Implemented 2026-12-25 |
| F3-164 | `demo-tps`: a third-person shooter on the desktop (`F3-164-DEMO-TPS.md`) | 10 | `demos/demo-tps` | Implemented 2026-12-25 |
| F3-165 | `demo-fps-hd`: the Depot again, semirealistic (`F3-165-DEMO-FPS-HD.md`) | 10 | `demos/demo-fps-hd` | Implemented 2026-12-25 |
| F3-166 | Fog that catches the light, and a night sky (`F3-166-LIT-FOG-AND-NIGHT-SKY.md`) | 10 | `ember.render`, editor | Implemented 2026-12-24 |
| F3-167 | A dark mood on phones, as far as the phone allows (`F3-167-DARK-MOOD-ON-PHONES.md`) | 10, later | `ember.render` | Built 2026-12-25, each part with its switch; measured on the phone; not reviewed yet |
| F3-168 | From the editor to the code (`F3-168-OPEN-CODE.md`) | 7, later | `ember-editor`, `ember-devtools` | Implemented 2026-12-25; the buttons still to be judged by the developer |
| F3-169 | Placing by collision, with snapping (`F3-169-COLLISION-PLACEMENT.md`) | 7, later | `ember-devtools` | Implemented 2026-12-26, approved the same day; the result is not reviewed by the developer yet |
| F3-170 | The greybox builder: level shapes drawn and edited in the editor (`F3-170-GREYBOX-BUILDER.md`) | 7, later | `ember-core` (new `ember.shapes`, `ember.scene3d`), `ember-devtools`, `ember-editor`, `ember-nav`, `ember-physics` | Approved 2026-12-26; I3-1257 to 1259 implemented the same day, not reviewed yet |
| F3-171 | A modern look for the editor, with colour themes (`F3-171-EDITOR-LOOK.md`) | 7, later | `ember-editor`, `ember-devtools` | Ordered and implemented 2026-12-26, not reviewed yet |
| F3-172 | Disk space: old build files are cleaned (`F3-172-DISK-SPACE.md`) | 7, later | `ember-editor` | Ordered and implemented 2026-12-26, not reviewed yet |
| F3-173 | Export: a Windows program and an Android app from the editor (`F3-173-EXPORT.md`) | 7, later | `buildSrc`, `gradle/`, `ember-editor` | Ordered and implemented 2026-12-26, not reviewed yet |
| F3-174 | A cheaper crowd step for phones (`F3-174-CHEAPER-CROWD-STEP.md`) | 6, later | `ember-nav` | Implemented 2026-12-28; not reviewed |
| F3-175 | Tests that do not fail by chance (`F3-175-TESTS-WITHOUT-CHANCE.md`) | 11 | test code, `gradle/` | Implemented 2026-12-29; not reviewed |
| F3-176 | Generated worlds without dropped frames (`F3-176-STREAMING-WITHOUT-DROPPED-FRAMES.md`) | 11 | `kit.procgen` | Implemented 2026-12-29; not reviewed |
| F3-177 | Enemies find their way in streamed rooms (`F3-177-WAYS-ROUND-IN-STREAMED-ROOMS.md`) | 11 | `kit.procgen`, `kit.ai` | Implemented 2026-12-29; not reviewed |
| F3-178 | Fewer animation steps far away (`F3-178-ANIMATION-DETAIL.md`) | 11 | `ember.animation`, `ember.render` | Ended by its measurement 2026-12-29, nothing built; not reviewed |
| F3-179 | Navmeshes: links found; ground reopened and shortcuts (`F3-179-NAVMESH-LINKS-AND-SHORTCUTS.md`) | 11 | `ember-nav`, `kit-nav` | I3-1840 implemented 2026-12-29, I3-1841 2027-01-01, not reviewed |
| F3-180 | Input for several players (`F3-180-INPUT-FOR-SEVERAL-PLAYERS.md`) | 11 | `ember.input`, kit controls | Implemented 2027-01-01, not reviewed |
| F3-181 | Cameras and screens for several players (`F3-181-CAMERAS-FOR-SEVERAL-PLAYERS.md`) | 11 | `ember.camera`, `ember.ui`, `ember.audio` | Implemented 2027-01-01, not reviewed |
| F3-182 | `demo-coop`: the arena for up to four (`F3-182-DEMO-COOP.md`) | 11 | `demos/demo-coop` | Implemented 2027-01-01, not reviewed |
| F3-183 | Lands: large terrain loaded piece by piece (`F3-183-LANDS-STREAMED.md`) | 11 | new `ember.land` | Implemented 2027-01-01, not reviewed |
| F3-184 | Lands in the editor (`F3-184-LANDS-IN-THE-EDITOR.md`) | 11 | `ember-editor` | Implemented 2027-01-01, not reviewed |
| F3-185 | `demo-wilds`: one kilometre without a loading picture (`F3-185-DEMO-WILDS.md`) | 11 | `demos/demo-wilds` | Implemented 2027-01-01, not reviewed |

## Game design specs
| ID | Game | Phase | Module | Status |
|---|---|---|---|---|
| GD3-001 | The first game: an original top-down roguelike shooter (ADR3-009) (`GD3-001-FIRST-GAME.md`) | 2–4 | `games/<name>` | Draft 2026-12-06; the developer's decisions recorded 2026-12-14; slice scope approved 2026-12-14 |
| GD3-002 | A top-down shooter with physics (`GD3-002-PHYSICS-SHOOTER.md`) | 5b | `games/<name>` | Draft 2026-12-16, for the developer's review |

Specs are written just in time, when their task starts (`../SPEC_DRIVEN_WORKFLOW.md`), from `../templates/FEATURE_SPEC_TEMPLATE.md`.
