# Project Structure

Paths in the documents are relative to `documents/`; code paths are relative to the repository root.

```
ember-3d/
├── CLAUDE.md                    # standing instructions for coding agents
├── build.gradle                 # shared Java conventions, module dependency check
├── settings.gradle
├── gradle/libs.versions.toml    # the only place versions are pinned (register: TECHNICAL_DECISIONS.md)
├── gradle/ember-android-app.gradle # shared Android app wiring, applied by every demo and game app (F3-009)
├── gradle/ember-desktop-app.gradle # shared desktop app wiring (window icons), applied by every desktop app (F3-054)
├── buildSrc/                    # build logic in Java: the app icons (AppIcons, GenerateAppIcons; F3-054)
├── ember-core/                  # engine packages (dev.ember3d.*)
│   └── src/
│       ├── main/java/dev/ember3d/   core event ecs assets audio debug i18n input save ui  (now)
│       │                            data app render camera collision navgrid animation scene3d
│       │                            particles
│       ├── test/java/               tests mirroring the packages; archfixture (rule tests)
│       ├── testFixtures/java/       EmberArchitectureRules (shared with kits and demos)
│       └── benchmark/java/          ECS benchmark
├── ember-desktop/               # LWJGL3 launcher helpers, DesktopGraphics (I3-050)
├── ember-android/               # Android base launcher, ES 3.0 manifest (I3-050)
├── ember-editor/                # the editor program (I3-1100, F3-102)
├── ember-devtools/              # ImGui dev tools, hot-reload watcher (I3-060); holds the in-game editor (Phase 4b)
├── ember-physics/               # rigid bodies on Jolt (F3-060), queries and events (F3-061), levels (F3-062), joints and movers (F3-063), capsules (F3-064)
├── ember-nav/                   # navigation meshes on recast4j: building, tiles, bytes, worker, drawing (F3-095), path queries (F3-096), crowds (F3-097), changes and streaming (F3-098), input from levels (F3-099)
├── kits/                        # kit-gameplay (feature packages dev.ember3d.kit.*; kit.common since I3-080),
│                                #          bridges kit-physics (I3-740) and kit-nav (I3-1040, I3-1050)
├── games/                       # real games, created by `gradlew newGame` (I3-095); each has core/desktop/android; ember-shooter since I3-510
├── demos/                       # feature demos per phase (ROADMAP.md); core/desktop/android; demo-empty since I3-090; spike-s3-01 (S3-01); demo-shaders since I3-100; demo-viewer since I3-220; demo-arena since I3-390; demo-physics since I3-700; demo-platformer25d since I3-800 and demo-platformer3d since I3-810, with platformer-common (core only: rules, hero, screens and all assets of both platformer demos); demo-ground since I3-840; demo-navmesh since I3-1060; demo-tiles since I3-1170; demo-editor since I3-1250; demo-fps since I3-1340 (its core with the tests of kit.ai's cover since I3-1330); demo-rpg3d since I3-1400; demo-racing since I3-1450; demo-strategy since I3-1580; demo-sim since I3-1590; fps-common since I3-1700 (core only: what the shooters share, with the assets of the semirealistic ones and the Blender scripts that make them); demo-tps since I3-1710 and demo-fps-hd since I3-1720 (core and desktop); spike-s3-14 (I3-1730, throwaway); demo-coop since I3-1870; spike-s3-15 (S3-15, throwaway); demo-wilds since I3-1900
├── tools/                       # android-api-check, asset-tools (I3-070), new-game (I3-095), dev-scripts (device
│                                #          runs and screenshots for development); planned:
│                                #          blender-addon (Phase 3)
├── assets-src/                  # source art and generators (Blender files, scripts); icons/ember3d.png, the default app icon (F3-054)
└── documents/                   # the source of truth
    ├── README.md, VISION.md, ARCHITECTURE.md, TECHNICAL_DECISIONS.md, ROADMAP.md, IMPLEMENTATION_PLAN.md
    ├── SPEC_DRIVEN_WORKFLOW.md, CODING_GUIDELINES.md, TEST_PLAN.md, PROJECT_STRUCTURE.md, TRANSFER.md
    ├── adr/                     # ADR3-xxx
    ├── specs/                   # F3-xxx feature specs, GD3-xxx game design specs
    ├── spikes/                  # S3-xx spike reports
    ├── guide/                   # user guide chapters, one per phase gate
    └── templates/               # ADR, feature spec, spike and task templates
```
