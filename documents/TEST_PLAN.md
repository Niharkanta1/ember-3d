# Test Plan

> Status: approved (the developer, 2026-11-30). Carried over from Ember2D's practice and extended for 3D.

## Levels
| Level | What | Where |
|---|---|---|
| Unit | logic without a window: ECS, events, timers, input bindings, saves, math, controllers, AI | `src/test`, plain JUnit |
| Headless integration | assets, prefabs, physics steps, animation sampling, using the libGDX headless backend and a recording GL where GL calls matter | `src/test` with `HeadlessGdx` |
| Architecture | package and module rules, Android-safe APIs, public API hiding, no genre words | ArchUnit (`EmberArchitectureRules`), the root build's module check |
| Android API | Java APIs missing on API 23 | `tools/android-api-check` (once ported, I3-070) |
| Rendering | screenshots of bench and demo scenes, sampled pixels, frame-time logs | desktop runs; the API 23 emulator for Android paths |
| Demo and game smoke | each demo level and game room loads headless and its prefabs and level data validate; scripted runs where practical | demo and game `core` tests |
| Manual | feel (controllers, cameras, vehicles), full playthroughs with keyboard, pad and touch, real phones | the developer |

## Rules
- **Never mark a test passed unless it was run** in the session that reports it.
- **A stopwatch only in tests with `@Tag("timing")`** (F3-175). `gradlew test` leaves them out, `gradlew timingTest`
  runs them alone, one module after the other, and `gradlew check` runs both. They take the best of several batches, by
  hand or with `Timing.best` of `ember-core`'s test fixtures. Generous limits against hanging need no tag.
- **A game played by a script** may be lost by chance. It gets enough tries that a false alarm is rarer than one in a
  thousand runs, and each try has to end.
- **Physics and controllers** run at a fixed step headless and assert positions within stated tolerances.
- **Planar collision and navigation** (`ember.collision`, `ember.navgrid`) are tested headless on small hand-built
  rooms: exact contacts, slides and paths; flow fields checked cell by cell.
- **Per-frame allocation:** hot-path APIs named in a spec's API review get a desktop test that runs them for many
  frames after warm-up and asserts no allocation (measured with the JVM's per-thread allocation counter in test code
  only; not used in Android-safe sources).
- **API examples compile:** each spec's worked example becomes a test or a demo snippet, so examples never go stale.
- **Procedural generation** has golden tests: fixed seeds produce a known layout hash. A hash change fails the build
  unless the generator version changes in the same change (ADR3-006). The same seeds are checked on the emulator once
  per phase.
- **World persistence:** save, quit and reload keep every room change; old saves load through migrations; a save
  with an older generator version keeps its layout.
- **Every shader** is GLSL that compiles on desktop GL 3.3 and OpenGL ES 3.0, and a test keeps GLSL ES reserved
  words out (Ember2D learned this on the emulator).
- **Budgets per quality tier** are measured on desktop and the API 23 emulator for every phase demo and written into
  the phase's specs. Real phones are measured by the developer.
- **Carried-over tests** keep passing; when a ported package changes behaviour, its tests change in the same task with
  the reason in the report.

## Current state (2026-12-29)
- 3653 JVM tests, 0 failed, 6 skipped, ten times in a row (`gradlew cleanTest cleanTimingTest check --continue`,
  after I3-1800), without `buildSrc` and the Android unit tests.
- 3584 JVM tests, no failures (`gradlew --continue --max-workers=3 check assembleDebug`, 2026-12-26 after I3-1262), and the tests of `buildSrc`.
  New: `ShapeMeshTest`, `ShapeToolTest`, `ShapeFinishTest`, `ThemeTest`, `DiskSpaceTest`, `ExportTest`, `ExportDesktopTest`.
- New parts of the editor's checks (`gradlew :ember-editor:runChecks -Ppart=<part>`): `collide`, `greybox`, `look`, and `export`, which makes the
  physics demo's .exe and APK and needs the Android SDK; also `exits` and `workspace`, which the default run has too.
- The default run of the editor's checks, in a hidden window on this PC, fails at eight points, all known: playing within 3 s (3), simpler
  models without `BLENDER` (3), 5000 objects at 60 fps in one and in four views (2). Hidden windows are slowed down by the driver.
- 3508 JVM tests, 3501 passed, 6 skipped, 1 failed (`gradlew --continue check`, 2026-12-25 after I3-1255): `CodeEditorTest` 4,
  `CodeIndexTest` 4. The failure was `BlenderImportTest`'s FBX case with Blender 4.1; it passes with
  5.3.1 (2026-12-26, `BLENDER` set to its path: without a Blender that is found, that test and one of `DetailMakerTest` are skipped).
- On a PC with two graphics chips, Java draws on the slower one unless told otherwise. `runLensChecks` crashes in AMD's
  driver of 2020 (`atio6axx.dll`) and `runLargeChecks` fails twice there; both pass on the same PC's GTX 1650, driver 621.47
  (2026-12-26). The editor check `views` (5000 objects at 60 fps) fails there too: 29 ms a frame, 34 ms in four views.
- 2368 JVM tests, 2363 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1060): the new
  `demos/demo-navmesh` 17 (`TowerPathsTest`, `CrowdSceneTest`, `GroundTeamsTest`, `NavDemoAllocationTest`).
- 2351 JVM tests, 2346 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1050): `kits/kit-nav` 31
  (`WalkerSystemNavMeshTest`, `CrowdWalkersTest`, `WalkerLinksTest`), `kits/kit-gameplay` 331
  (`WalkerSystemGridTest`), `ember-nav` 144.
- 2317 JVM tests, 2312 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1040): `ember-nav` 137
  (`NavLevelInputTest`), the new `kits/kit-nav` 11 (`GroundNavSourceTest`, `ArchitectureTest`), `tools/asset-tools`
  (`NavBakeTest`), `ember-core` (`ModelAssetsTest`), `games/tumble-valley` (`ValleyNavMeshTest`).
- 2293 JVM tests, 2288 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1030): `ember-nav` 129
  (`MeshObstacleSystemTest`, `NavMeshAreaSwitchTest`, `NavStreamerTest`, `CrowdReplanTest`,
  `NavChangesBenchmarkTest`).
- 2261 JVM tests, 2256 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1020): `ember-nav` 97
  (`CrowdSystemTest`, `CrowdVelocityModeTest`, `CrowdLinksTest`, `CrowdAllocationTest`).
- 2236 JVM tests, 2231 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1010): `ember-nav` 72
  (`NavQueryPathTest`, `NavQueryRaycastTest`, `NavQueryRandomTest`, `NavPathRequestsTest`, `NavQueryAllocationTest`).
- 2202 JVM tests, 2197 passed and 5 skipped (`gradlew -q build`, 2026-12-21 after I3-1000): the new `ember-nav` 38
  (`NavMeshBuilderTest`, `NavMeshTilesTest`, `NavMeshBytesTest`, `NavBuildsTest`, `NavAreasTest`,
  `NavMeshDrawingTest`, `NavMeshBenchmarkTest`, `ArchitectureTest`).
- 2144 JVM tests, 2139 passed and 5 skipped (`gradlew -q build`, 2026-12-20, I3-980's desktop fixes):
  `GroundBuilderTest.largerAreasArePreparedBySizeOnce` (pool slots of any size made up front) and
  `AreaFightsTest.whereTheGroundOutsideIsNotMadeTheBarriersStandAtTheGatesHeight`; `BudgetMeterTest` now feeds a
  loading frame that must not count. Before them, 2142 tests during I3-980: `games/tumble-valley`
  gains `RunPilotsTest` (the fights bring the enemy limit in three areas and end, the boss run beats the Foreman, the
  still run stands behind a tree in the forest) and `BudgetMeterTest` (the summary line in F3-094's form, missed
  budgets named). After I3-970, 2137 tests: `games/tumble-valley`
  gains `ItemDataTest` (the four weapons, the items, every loot table named by prefabs and scatter files, upgrades),
  `ValleySaveTest` (round trip, another generator, a damaged file), `TumbleSettingsTest` and `SalvagerKitTest` (the
  Blaster, a found Scatter's ammo, the Lobber's grenade within 1.5 m of its point, each weapon's push on a crate,
  items, a cleared area's rewards, detour items, depth 3 in seeds 1 to 12, a broken prop kept by a save, a save in
  0.10 ms); `TumbleArchitectureTest` with `item` and `save`. Before I3-970: 2110 JVM tests after I3-960, `games/tumble-valley`
  (`EnemyKillsTest`: each enemy by the gun and by an exploding barrel, the light ones knocked off a ledge, the
  Bruiser's armour; `EnemyBehaviourTest`: a Lobber climbs and throws from the height, a Bruiser charges and shoves a
  crate and is stunned by a heavy one, Scuttlers step down a ledge and stop at a cliff, ragdolls pushed by the killing
  hit; `LobberAimTest`, `AreaFightsTest`, `EnemyDataTest`; `ForemanPhasesTest`: the three phases and a scripted fight
  that beats the Foreman with the rack barrels and a lift; `EnemyCostTest`: 24 enemies make no garbage, 0.70 ms a
  frame headless; `TumbleArchitectureTest` with `enemy` and `boss`). `:games:tumble-valley:android:assembleRelease`
  and `assembleProfile` build. Manual: the desktop walk of seed 7 to the arena with a picture of the Foreman's fight;
  the phone run is still to be made (F3-092 notes).
- 2075 JVM tests, 2070 passed and 5 skipped (`gradlew -q build`, 2026-12-20 during I3-950; the HUD's corner map was
  changed after it and the game's tests run again, 19 passed): `games/tumble-valley` (`ValleyWorldTest`: areas,
  places and themes on 40 seeds, the pinned hash of seed 7, places' checks on 12 seeds, scripted walks to the arena
  on 3 seeds, both jump passages crossed with jumps; `ValleyAllocationTest`; `TumbleArchitectureTest` with the
  game's package layout), `kits/kit-gameplay` (`ThemeBandsTest`, `PlaceRulesTest`), `ember-physics`
  (`PhysicsStepBudgetTest.awakeBodiesOverAHeightFieldMakeNoGarbage`). `:games:tumble-valley:android:assembleRelease`
  and `assembleProfile` build. Manual: the desktop walk of seed 7 (`--seed 7 --walk`) and a picture mid-walk; the
  phone run is still to be made (F3-091 notes).
- 2049 JVM tests, 2044 passed and 5 skipped (`gradlew -q build`, 2026-12-20 after I3-940): `ember-core`
  (`MapFileV2Test`), `kits/kit-gameplay` (`PlaceRulesTest`, `PlaceGroundTest`, `PlaceChecksTest`, `PlaceBuildTest`),
  `kits/kit-physics` (`PhysicsPlaceSolidsTest`), `ember-devtools` (`PlaceSampleTest`, the editor's Check headless),
  `demo-ground` (`GroundPlacesTest`: the demo's four places pass their checks on five seeds). The phone's hash of the
  heights with places and pictures of the places and the editor are still to be made (F3-090 notes).
- 2034 JVM tests, 2029 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-930): `ember-physics`
  (`RagdollBuildTest`, `RagdollLimitsTest`, `RagdollGroundTest`, `RagdollDataTest`; `PhysicsDataTest` checks
  `Ragdoll`'s and the joint's new fields). Manual: a blast among hunters in `demo-ground` by script, captions read;
  pictures and the phone run (three ragdolls with 150 props) are still to be made (F3-089 notes).
- 2008 JVM tests, 2003 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-920): `kits/kit-physics`
  (`ExplosionsTest`, `ExplosiveChainTest`). Manual: desktop pictures of barrels exploding; the phone run ("Break" in
  `demo-ground`, explosions' worst step in the caption) is still to be made (F3-088 notes).
- 1996 JVM tests, 1991 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-910): `ember-core`
  (`StringListFieldTest`), `kits/kit-physics` (`PropBreakSystemTest`, `PieceFadeTest`), `demos/demo-ground`
  (`BrokenPropsSaveTest`). Manual: desktop pictures of breaking props; the phone run ("Break" in `demo-ground`) is
  still to be made (F3-087 notes).
- 1982 JVM tests, 1977 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-900): `ember-core`
  (`NavGridHeightsTest`, `PathFinderHeightsTest`, `FlowFieldHeightsTest`, `NavObstaclesTest`), `kits/kit-gameplay`
  (`GroundNavBuilderTest`, `FloorOverFloorTest`), `kits/kit-physics` (`SwarmOnCapsulesTest`, now on links). Manual: times
  of grids, searches and fields on the phone (F3-086 notes).
- 1949 JVM tests, 1944 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-890): `kits/kit-physics`
  (`PhysicsSensesTest`, `SwarmOnCapsulesTest`, whose five-minute run takes about 30 s), `kits/kit-gameplay`
  (`HearingTest`, `LedgesTest`). Manual: step times of sight and swarm with 24 enemies, and "Hunters" in `demo-ground`,
  on the phone (F3-085 notes).
- 1933 JVM tests, 1928 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-880): `kits/kit-physics`
  (`PhysicsShotsTest`, `PhysicsHitsTest`, `HeightAimTest`, `FallOutSystemTest`), `kits/kit-gameplay`
  (`ProjectileSystem3dTest`). Manual: step times of 200 shots and of aiming at 24 targets, and shooting by touch in
  `demo-ground`, on the phone (F3-084 notes).
- 1901 JVM tests, 1896 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-875): `ember-core`
  (`GraphicsSettingsTest`, `GraphicsLevelTest`, `GraphicsLevelDefaultTest`, `GroundShaderTest`). Manual: GPU and frame
  times by render scale, ground shader and graphics level on the phone, with pictures (F3-083 notes).
  `LifecycleTest.manyScenesDoNotGrowTheProcess` (`ember-physics`) failed once in a parallel build at 10.08 MB against its
  limit of 10, and passed in the two runs after it.
- 1889 JVM tests, 1884 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-870): `ember-physics`
  (`WaterTest`, `WaterSurfacesTest`), `kits/kit-physics` (`CharacterWaterTest`, `PhysicsGroundTest`),
  `kits/kit-gameplay` (`ControllerTest`). Manual: pictures of the pond in `demo-ground` on the desktop and the phone, and
  the cost of 30 bodies in water on the phone (F3-082 notes).
- 1871 JVM tests, 1866 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-865): `ember-core` 990
  (`SeeThroughWindowTest`, `SeeThroughShaderTest`). Manual: pictures of the see-through window on the desktop and the
  phone, and its GPU time on the phone (F3-081 notes).
- 1861 JVM tests, 1856 passed and 5 skipped (`gradlew -q build`, 2026-12-19 after I3-860): `ember-core` 980
  (`InstanceRecordTest`, `ModelInstancesTest`, `GrassShaderTest`, `InstancedShadowsTest`), `kits/kit-gameplay` 275
  (`CoverRulesTest`, `CoverPlannerTest`, `GroundBuilderTest`), `demos/demo-ground` 8 (`ScatterRestTest` with trunks).
  Manual: desktop pictures of `demo-ground`'s grass and trees; the phone run is still to be made (F3-080 notes).
- 1838 JVM tests, 1833 passed and 5 skipped (`gradlew -q build`, 2026-12-18 after I3-850): `kits/kit-gameplay` 265
  (`ScatterRulesTest`, `ScattererTest`, `AreaChecksTest`, `ManySeedsTest`, `GroundBuilderTest`), `kits/kit-physics` 94
  (`PhysicsFootprintsTest`), `demos/demo-ground` 8 (`ScatterRestTest`). Manual: `demo-ground`'s measured run on the
  phone with scattering, three rounds (F3-079 notes).
- 1808 JVM tests, 1803 passed and 5 skipped (`gradlew -q build`, 2026-12-18 after I3-840): `ember-core` 967
  (`CreatedModelTest`), `kits/kit-gameplay` 240 (`GroundRuleTest`, `GroundBuilderTest`, `GroundTest`, `ThemesTest`),
  `kits/kit-physics` 90 (`PhysicsGroundTest`), `demos/demo-ground` 7 (new). Manual: `demo-ground`'s measured run on the
  phone, three rounds (F3-078 notes).
- 1724 JVM tests, 1719 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-810): `demo-platformer25d` 11
  (`LevelTest`, `RunTest`: a scripted hero plays the whole level), `demo-platformer3d` 20 (`ValleyLevelTest`,
  `GroundWalkTest`, `CameraWalkTest`), `ember-core` 956
  (`GroundFogTest`), `kits/kit-physics` 87 (`GroundShadowTest`). `LifecycleTest.levelsHullsAndDrawingsDoNotGrowTheProcess`
  failed once in a full parallel build (11 MB of the process against 5) and passed in four runs after it: it measures
  the whole process, so a busy computer can upset it. So can
  `PickingTest.aPickOverFourHundredModelsTakesUnderATenthOfAMillisecond` (0.106 ms once, against 0.1).
- 1639 JVM tests, 1634 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-792): `ember-core` 920
  (`EnvironmentFileTest`, `EnvironmentBlendTest`, `LevelEnvironmentTest`), `ember-devtools` 74 (`EnvironmentPanelTest`).
  By script: 16 pictures of six games at fixed frames, before and after. Open: the sky's cost on the phone.
- 1608 JVM tests, 1603 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-790): `ember-core` 892
  (`AsmFileTest`, `ConditionTest`, `AnimationStatesTest`, `FootSlideTest`), `kits/kit-gameplay` 212
  (`CharacterAnimationTest`), `demo-physics` 15; the others as below. Manual: 50 state machines on the phone in
  release, three runs; the dev panel "Animation" on the desktop.
- 1578 JVM tests, 1573 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-780): `ember-core` 866
  (`LayerTest`, `RootMotionTest`, `AnimationEventTest`, `ClipFileTest`), `kits/kit-physics` 77 (`RootMotionMoveTest`);
  the others as below. Manual: 30 characters with everything on, on the phone in release, three runs; the dummy in
  "Works" on desktop and phone, running, throwing and dodging.
- 1551 JVM tests, 1546 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-770): `ember-core` 844 (`PoseTest`,
  `ClipSetTest`, `AnimationPlayerTest` now also as `MorphAnimationPlayerTest`); the others as below. Manual: the engine's
  blender against libGDX's on the phone in release, three runs; pictures of the games and demos before and after.
- 1534 JVM tests, 1529 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-760): `ember-core` 827
  (`FollowCameraTest`, `SideCameraTest`, `CameraZoneTest`, `PlanarCameraProbeTest`), `kits/kit-physics` 72
  (`CameraProbeTest`); the others as below. Manual: both cameras in "Works" on desktop and on the phone in release,
  `F3-066-follow.png`, `F3-066-side.png`.
- 1506 JVM tests, 1501 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-750): `kit-gameplay` 209
  (`JumpTest`, `WallMovesTest`, `JumpReachTest`, `CharacterControlsTest`), `kits/kit-physics` 68 (`LedgeTest`,
  `OneWayTest`, `AbilitiesTogetherTest`), `demos/demo-physics` 14; the others as below. Manual: "Works" on the phone in
  release, `F3-065-works.png`.
- 1446 JVM tests, 1441 passed and 5 skipped (`gradlew -q build`, 2026-12-17 after I3-740): `ember-physics` 129
  (`CapsuleTest`), `kit-gameplay` 170 (`ControllerTest`, with a flat backend and no physics), `kits/kit-physics` 41 (new:
  `SlopeAndStepTest`, `PlatformRideTest`, `PushTest`, `WallTest`, `CharacterEventTest`, with the real desktop natives),
  `demos/demo-physics` 12 (`WorksWalkTest`, which walks the real map without a window); the others as below. Manual: the
  character in "Works" on desktop and on the phone in release, `F3-064-works.png`.
- 1390 JVM tests, 1385 passed and 5 skipped (`gradlew -q build`, 2026-12-16 after I3-730): `ember-core` 803,
  `ember-physics` 125 (`JointTest`, `PathMoverTest`, `JointMisuseTest`, `JointDrawingTest`, `JointLevelTest`); the
  others as below. Manual: the demo's third scene "Works" and its map in the editor on desktop, the
  scene on the phone in release, `F3-063-works.png`.
- 1355 JVM tests, 1350 passed and 5 skipped (`gradlew -q build`, 2026-12-16 after I3-720): `ember-core` 802
  (`LevelWordTest`), `ember-physics` 91 (`LevelBodiesTest`, `HullsTest`, `SortingTest`, `BodyDrawingTest`,
  `OutlineTest`), `ember-devtools` 71 (`LevelWordsTest`); the others as below. The Blender add-on's tests and samples in
  Blender 5.3.1 (`blenderCheck`). Manual: the demo's yard on desktop and on the phone in release, the editor driven by a
  script, `F3-062-yard.png`.
- 1317 JVM tests, 1312 passed and 5 skipped (`gradlew -q build`, 2026-12-16 after I3-710): `ember-physics` 68
  (`CastTest`, `OverlapTest`, `TriggerTest`, `HitTest`, `QueryMisuseTest`, `QueryBudgetTest`; `LifecycleTest` also
  watches the Java heap), `demos/demo-physics` 9 (`KitZoneTest`); the others as below. Manual: `demo-physics` on desktop
  and on the phone in debug and release, `F3-061-queries.png`.
- 1291 JVM tests, 1286 passed and 5 skipped (`gradlew -q build`, 2026-12-16 after I3-700): `ember-physics` 43 (new
  module, with the real desktop natives), `demos/demo-physics` 8 (new), `ember-core` 791 (+3: `EntitySystemTest`,
  `TransformTest`, `ModelAssetsTest`); the others as below. Manual: `demo-physics` on desktop, on the phone and
  on an Android 10 emulator (`ember-api29`) in debug and release, `F3-060-heap.png`.
- 1237 JVM tests, 1232 passed and 5 skipped (`gradlew -q check`, 2026-12-16 after I3-650): `ember-core` 788 (F3-059:
  `RoomModulesTest` +4, `RoomGridTest` +1), `ember-devtools` 67 (`MapRoomTest` 5), `games/ember-shooter` 73
  (`MapRoomSectorTest` 1); the others as below. Manual: a room made in the editor and played in a generated sector on
  desktop, `F3-059-*.png`.
- 1226 JVM tests, 1221 passed and 5 skipped (`gradlew -q check`, 2026-12-16 after I3-640): `ember-core` 783 (+2:
  `MapLevelTest`, `HotReloadTest`), `ember-devtools` 62 (F3-058 added `MapDocumentTest` 9 and `MapViewTest` 4),
  `games/ember-shooter` 72 (`MapSceneTest` 2); the others as below. Manual: the map editor and Play on desktop,
  `F3-058-*.png`.
- 1209 JVM tests, 1204 passed and 5 skipped (`gradlew -q check`, 2026-12-15 after I3-630): `ember-core` 781 (F3-057
  added `MapFileTest` 6 and `MapLevelTest` 9); the others as below. Manual: a map in Ember Shooter's dev build,
  `F3-057-map.png`.
- 1194 JVM tests, 1189 passed and 5 skipped (`gradlew -q check`, 2026-12-15 after I3-620): `ember-core` 766 (+4:
  `PrefabLibraryTest` 2, `HotReloadAssetsTest` 1, `HotReloadTest` 1; the 5 skipped are `BlenderExportTest`, which needs
  `blenderExportTest`), `ember-devtools` 49 (F3-056 added `PrefabDocumentTest` 6, `PrefabFilesTest` 7 and one in
  `EditHistoryTest`); the others as below. Manual: the prefab editor on desktop, `F3-056-*.png`.
- 1176 JVM tests (`gradlew -q check`, 2026-12-15 after I3-610; first written as 1181, which counted 5 old results of
  `blenderExportTest` again): `ember-core` 762, `kit-gameplay` 162,
  `games/ember-shooter` 70, `ember-devtools` 35 (F3-055 added `EditHistoryTest`, `TransformEditTest`, `HandleMathTest`
  and `FlyCameraTest`), `tools/new-game` 33, `demo-arena` 25, `demo-shaders` 15, `demo-world` 15, `demo-viewer` 13,
  `demo-empty` 11, `ember-desktop` 11, `ember-android` 8, `tools/asset-tools` 7, `buildSrc` 6, `spike-s3-08` 3.
  Manual: the editor on desktop, `F3-055-*.png`.
- 930 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-390):
  demo-arena 25 (F3-033: `WavesTest` 6, `ArenaLayoutTest` 2, `ArenaDemoTest` 5, `EnemyStatesTest` 6 on the demo's
  own prefabs and systems without rendering, `ArchitectureTest` 6), `ember-core` 727 (two blocked-goal tests in
  `FlowFieldTest`), the other modules as below. Manual: desktop, phone and API 23 emulator runs, `F3-033-*.png`.
- 903 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-380):
  `ember-core` 725 (F3-032 rewrote the positional test in `GdxAudioTest`, now 16, and added
  `SoundEmitterSystemTest` 5, `AudioAllocationTest` 1 and `AudioBenchmarkTest` 1 at 0.006 ms per frame for 96 loops,
  best of five batches; the component listings include `SoundEmitter`), `kit-gameplay` 75 (one sound test in
  `WeaponSystemTest`), demo-shaders 15 (its sounds are in the manifest and mono), the other modules as below.
- 889 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-370):
  `ember-core` 712 (F3-031 added `ParticlePoolTest` 7, `ParticleVerticesTest` 4, `ParticleEmitterSystemTest` 2,
  `ParticlesAllocationTest` 1 and `ParticlesBenchmarkTest` 1 at 0.031 ms per frame for 2 048 particles, best of five
  batches; the component listings include `ParticleEmitter`), `kit-gameplay` 74 (one particle test in
  `ProjectileSystemTest`), the other modules as below.
- 873 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-360):
  `kit-gameplay` 73 (F3-030 added `PerceptionSystemTest` 6, `BrainSystemTest` 4, `SwarmSystemTest` 5,
  `AiAllocationTest` 1, `AiBenchmarkTest` 1 at 0.077 ms per step for 60 swarmers, best of five batches,
  `AiKitTest` 1, `AiWorkedExampleTest` 3, `IntentTest` 1, and one test each in `WeaponSystemTest` and
  `TwinStickControlTest`), the other modules as below.
- 849 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-350):
  `kit-gameplay` 49 (F3-029 added `HitSystemTest` 3, `TriggerZoneSystemTest` 2, `WeaponSystemTest` 4,
  `ProjectileSystemTest` 5, `CombatAllocationTest` 1, `ProjectileBenchmarkTest` 1 at 0.041 ms per step for 300
  projectiles, best of five batches, and `CombatKitTest` 1; `CommonKitTest` now expects the hit and zone
  components), the other modules as below.
- 832 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-340):
  `kit-gameplay` 32 (F3-028 added `CharacterSystemTest` 5, `TwinStickControlTest` 3, `CharacterAllocationTest` 1
  and `CharacterKitTest` 1; the kit's tests now load libGDX's desktop natives for camera maths), the other modules
  as below.
- 822 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-330):
  `ember-core` 697 (F3-027 added `TwinStickTest`, 9, and `TwinStickAllocationTest`, 1), the other modules as below.
- 812 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-320):
  `ember-core` 687 (F3-026 added `AnimationPlayerTest`, 7; the component listings include `Animator`), the other
  modules as below. The world pass's animation hook and the warm-up need OpenGL and are checked in spike S3-07.
- 805 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-310):
  `ember-core` 680 (+24; F3-025 added `NavGridTest`, `NavGridBuilderTest`, `PathFinderTest`, `FlowFieldTest` and
  `NavBenchmarkTest`, 23 tests, with timing checks taking the best of five batches), the other modules as below.
- 781 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-305):
  `ember-core` 656 (F3-024 added `ModelPartMergerTest`, 7), the other modules as below.
- 774 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-300):
  `ember-core` 649, the other modules as below. F3-023 added `CollisionMoveTest` (6), `CollisionQueryTest` (6),
  `CollisionTriggerTest` (5), `CollisionBenchmarkTest` (2) and the `collider` node test in `LevelLoaderTest`, and
  the component listings gained `Collider` and `Mover` (the test component `Mover` is now `Glider`). Timing checks
  (`PickingTest`, `CollisionBenchmarkTest`) take the best of five batches, so one slow batch in a loaded build no
  longer fails them; `PickingTest` still measured 0.083 ms of its 0.1 ms limit in the full build.
- 754 JVM tests, all passing (`gradlew build :ember-android:lint --offline`, 2026-12-06 after I3-220):
  `ember-core` 629, `ember-desktop` 9, `ember-devtools` 17, `kit-gameplay` 22, `demo-empty` 11, `demo-shaders` 15,
  `demo-viewer` 13,
  `asset-tools` 7, `new-game` 31. F3-013 added the light tests, F3-014 the post effect tests (`PostEffectsTest`,
  built-in post shaders in `BuiltInShadersTest`) and F3-015 `OutlineNormalsTest` and the check that every fragment input is a vertex output
  (`BuiltInShadersTest`, found on the phone). F3-016 added the five effect shaders to the built-in checks, the
  scene depth and flash header test, and the kit's hit flash on `Model.flash`. F3-019 added the camera tests
  (`TopDownCameraTest`, `OrbitCameraTest`, `CameraShakeTest`, `CameraAllocationTest`) and `Input.scrolled()`;
  F3-020 `PickingTest` and the 3D shapes in `DebugOverlayTest`; F3-021 `LevelLoaderTest` (with the generated
  `levels/level-test.gltf` and `level-bad.gltf`), node boxes in `PickingTest` and node keys in
  `ModelInstancesTest`. `PickingTest`'s 0.1 ms timing check measures 0.035 ms alone but went over once (0.17 ms)
  in a loaded full build.
- 615 JVM tests on 2026-12-04 before I3-130 (`gradlew build :ember-android:lint --offline --rerun-tasks`):
  `ember-core` 512, `demo-shaders` 9, the rest as above. F3-010 and F3-011 added the model, shader and material
  tests to `ember-core`
  (shader and material files, GLSL assembly and portability, `Material`, `MaterialLibrary`, material selection,
  prefab `MaterialParams`). The per-module notes below are from 2026-12-03.
- 524 tests, all passing (`gradlew build :ember-android:lint --offline --rerun-tasks`, 2026-12-03).
- `ember-core`: 458 tests: the 294 carried over from Ember2D
  (three adapted to the 3D `Transform` in I3-010, three adapted to pointer rays in I3-020), 34 new ones for F3-001,
  10 for F3-002, 24 for F3-003 (13 ported from Ember2D's data tests and adapted to 3D, 11 new), and 95 for F3-004
  and F3-005 (81 ported from Ember2D's app tests, the 2 restored from TRANSFER item 4, 10 new for F3-004, 2 new
  `GdxRendererTest` cases for F3-005), and 1 for F3-008 (`kitFeatureRules`).
- `ember-desktop`: 9 tests: `CrashLogTest` and `DesktopLoggingTest` ported (3 each), `DesktopGraphicsTest` (3).
- `ember-devtools`: 17 tests: `DirectoryWatcherTest` (4) and `DevToolsLogicTest` (6) ported, `PrefabJsonTest` (4: 2
  ported and adapted to 3D components, 2 new), `FieldAccess3dTest` (3). ImGui in a window is checked by hand
  (`gradlew :ember-devtools:runSmoke`).
- `kits/kit-gameplay`: 21 tests: `CommonKitTest` (8 ported from Ember2D and adapted to 3D), `CommonKit3dTest` (5
  new: knockback, pool and spawner in xyz, flash restart, health limits), `ArchitectureTest` (8).
- `demos/demo-empty/core`: 9 tests: `EmptyDemoTest` (3) and `ArchitectureTest` (6 rules). The scene itself is
  checked by running it on desktop and the emulator (F3-009, implementation notes).
- `demos/demo-viewer/core`: 13 tests: `ViewerDemoTest` (3: config, room content, manifest and bindings),
  `PatrolTest` (4) and `ArchitectureTest` (6 rules). The scene and its budgets are checked by running it on
  desktop, the API 23 emulator and the phone (F3-022, implementation notes).
- `tools/asset-tools`: 7 tests: Ember2D's 4 manifest cases and 3 new ones for glTF, HDR and Blender files.
- `tools/android-api-check`: Android Lint `NewApi` over `ember-core`, `kit-gameplay` and `demo-empty` (and later games): no issues.
- `ember-android`: 3 local JVM unit tests (`AndroidLauncherConfigTest`); Android lint reports no issues.
- **The API 23 emulator** (`ember-api23`) must be started with `-gpu host -feature GLESDynamicVersion`; without the
  feature flag the guest offers only OpenGL ES 2.0 and Ember3D stops at boot (F3-009).

- The memory tests of `LifecycleTest` (levels, joints) measure up to three times and count the least since I3-796: other
  programs and Java itself move the process's memory by some MB, while a leak grows every time.
