# F3-009 — Empty 3D scene (`demo-empty`) and the Phase 0 exit check

- Status: Implemented (I3-090, 2026-12-03). Approved by the developer 2026-12-03 with the proposed defaults.
- Phase: 0
- Module / package: `demos/demo-empty` (`core`, `desktop`, `android`; `dev.ember3d.demo.empty`), and the shared
  Android app script `gradle/ember-android-app.gradle`
- Depends on: F3-004 (`EmberGame`, `EngineConfig`, `Scene`, `Renderer`); F3-005 (launchers, GL 3.3 / ES 3.0 check);
  F3-003 (keep rules and component schema at build time); F3-006 (dev launcher with hot reload); ADR3-004 (platforms
  and tiers)
- Tasks: I3-090

## Goal
Build the first Ember3D app: a demo that opens an empty 3D scene, a clear colour seen through the engine's world
camera, on desktop and on the API 23 emulator. It is the Phase 0 exit check (`ROADMAP.md`). It proves that:
- the launchers of F3-005 get an OpenGL 3.3 context on desktop and an OpenGL ES 3.0 context on Android;
- the engine boots, runs its phases and draws frames on both;
- an Android app can be built from the engine with the keep rules and natives wired up.

The demo's launchers become the `blank` template of `new-game` (I3-095).

## Scope
- **`demos/demo-empty/core`** (`dev.ember3d.demo.empty`):
  - `EmptyDemo.config(boolean devMode)`: the `EngineConfig` both launchers use. It sets the clear colour, the first
    scene and the debug overlay (visible at start in dev mode).
  - `EmptyScene`: aims the world camera and, in dev mode, logs the average frame time every 5 seconds.
  - `DemoComponents`: an empty `ComponentSetup`, so the keep-rule and schema tasks have something to run on.
  - `assets/manifest.json`: an empty manifest (the engine loads it at boot).
  - `ArchitectureTest`: `kitRules("dev.ember3d.demo.empty")`, like Ember2D's demos.
- **A visible camera** (see "Risks", item 2): `EmptyScene` draws a 10 × 10 m ground grid and the three axes with
  libGDX's `ShapeRenderer` through `camera.combined`, and turns the camera slowly around the origin. A clear colour
  alone would look the same with or without a working camera and depth buffer. This drawing is demo code; the
  engine's 3D debug drawing comes in Phase 1.
- **`demos/demo-empty/desktop`:**
  - `DesktopLauncher`: the shape of F3-005's "User-facing behaviour" (`StartupHelper`, `DesktopLogging`, `CrashLog`,
    `DesktopGraphics.configure`, `DesktopWindow.focusListener`), window 1280 × 720, title "Ember3D Empty Scene".
  - `DevLauncher` in a `dev` source set, adding `ember-devtools` (hot reload and the ImGui panels), as Ember2D's demos
    did. `gradlew :demos:demo-empty:desktop:run` starts it with `-Dember.devMode=true`.
  - The assets are served from the classpath.
- **`demos/demo-empty/android`:**
  - `AndroidLauncher extends EmberAndroidLauncher`, returning `EmptyDemo.config(devMode)`.
  - Manifest: landscape, `isGame`, the launcher intent. The ES 3.0 `<uses-feature>` comes from `ember-android`'s
    manifest (F3-005), so the demo does not repeat it.
  - The assets folder is `core/assets`.
- **`gradle/ember-android-app.gradle`** (F3-005, "Risks", item 2), applied by every demo and game Android module. It
  ports Ember2D's per-demo wiring once:
  - the version code from `MAJOR.MINOR.PATCH` and upload-key signing from `ember.signing.*` Gradle properties (debug
    key and a warning without them);
  - R8 on release with `proguard-rules.pro` and the generated keep rules;
  - the keep-rule task (`dev.ember3d.data.KeepRules`) and the component-schema task (`ComponentSchema`), run from the
    app's `components` class, which the module sets in one property;
  - extracting libGDX natives for `arm64-v8a`, `armeabi-v7a` and `x86_64`, with a list the module can extend (Box2D
    and Bullet natives later);
  - Java 17 with core-library desugaring; SDK levels from the version catalog.
- **Build:**
  - `settings.gradle` includes the three modules.
  - Module check: `:demos:[^:]+:core` may use `ember-core` and `:kits:.*`; `:demos:[^:]+:desktop` its own `core`,
    `ember-desktop` and `ember-devtools` (dev source set only); `:demos:[^:]+:android` its own `core` and
    `ember-android` (ARCHITECTURE rule 9).
  - The API check (F3-007) already scans `demos/*/core`.
  - A check that release jars contain no dev tools (Ember2D's `verifyReleaseClasspath`), ported for the desktop
    module.
- **Measuring (TEST_PLAN, "Budgets per quality tier"):** run the demo on desktop and the API 23 emulator, note the
  GL version line and the average frame time from the log, and write both into this spec's implementation notes.
- **Docs:** the run instructions for desktop and the emulator go into this spec and, later, into guide chapter
  `00-getting-started.md` (G3-0).

## Non-goals
- **Packaging with Construo.** It downloads JDKs to bundle, and an empty demo has nothing to ship. See "Risks",
  item 4.
- **Models, lights, materials, camera rigs, engine debug drawing:** Phase 1.
- **The `new-game` tool:** I3-095, which copies this demo's launchers.
- **Real phones and screenshots compared in tests:** the developer checks phones; screenshot tests come with
  Phase 1's renderer.
- **Spike S3-01** (gdx-gltf on the emulator) still waits for the download approval.

## User-facing behaviour
- **Desktop:**
  ```
  gradlew :demos:demo-empty:desktop:run      # dev mode: debug overlay, hot reload, ImGui (F1 / the dev key)
  ```
  A 1280 × 720 window opens with a dark blue-grey background, a grey ground grid, red, green and blue axes (X, Y, Z),
  and the camera circling the origin once every 30 seconds. The log shows
  `[render] OpenGL 3.3.0 ... | <vendor> | <renderer>`, then every 5 seconds `[demo] frame 16.7 ms avg (60 fps) over
  300 frames`.
- **Android:**
  ```
  gradlew :demos:demo-empty:android:installDebug
  ```
  The same scene in landscape, full screen. Logcat shows `OpenGL ES 3.0 ...` and the frame-time lines.
- **Back / Escape** leaves the app (Ember2D's default; nothing new).
- **Without OpenGL 3.3 / ES 3.0** the app stops at boot with F3-005's message.

## API sketch
Demo code, not engine API; nothing here is `@PublicApi`.
```java
package dev.ember3d.demo.empty;

public final class EmptyDemo {
    /** The configuration both launchers use. */
    public static EngineConfig config(boolean devMode);
    public static final String NAME = "demo-empty";        // log and app-data folder name
}

final class EmptyScene extends Scene {
    static final float ORBIT_SECONDS = 30f, ORBIT_RADIUS = 12f, CAMERA_HEIGHT = 6f;
    @Override protected void enter(EngineContext context);   // creates the ShapeRenderer
    @Override protected void update(float delta);            // moves the camera, logs frame time in dev mode
    @Override protected void exit();                         // disposes the ShapeRenderer
    // drawing: see "Risks", item 3
}

public final class DemoComponents implements ComponentSetup {
    @Override public void register(ComponentRegistry registry) { /* nothing yet */ }
}
```
```groovy
// demos/demo-empty/android/build.gradle
plugins { alias(libs.plugins.android.application) }
ext.emberApp = [
    namespace    : 'dev.ember3d.demo.empty.android',
    applicationId: 'dev.ember3d.demo.empty',
    core         : ':demos:demo-empty:core',
    components   : 'dev.ember3d.demo.empty.DemoComponents',
    assets       : 'demos/demo-empty/core/assets',
    extraNatives : [],            // e.g. [libs.gdx.box2d.platform] later
]
apply from: rootProject.file('gradle/ember-android-app.gradle')
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a launcher is about 15 lines (desktop) or 3 (Android) around `EmptyDemo.config`; an Android module
  is the six `emberApp` entries.
- **Names:** `config`, `DesktopLauncher`, `AndroidLauncher`, `DevLauncher`, as in Ember2D and F3-005.
- **Units and conventions:** metres, seconds, degrees; Y up. The camera orbits in the XZ plane at 6 m height.
- **Per-frame calls:** `update` writes the camera's position and direction in place and keeps the frame-time sums in
  fields; drawing uses `ShapeRenderer` calls with floats. No allocation per frame; the log string is built every
  5 seconds only.
- **Cost:** all constant time; the grid is 22 lines.
- **Internal state:** none handed out.
- **Misuse:** a game forgetting `emberApp.components` gets a Gradle error naming the property; a missing
  `assets/manifest.json` fails at boot with the asset system's message (F3-004).

## Data model
- `assets/manifest.json`: `{ "version": 1, "assets": [] }` (the asset manifest format, empty).
- No components, prefabs or save data.

## Dependencies
- Engine: `ember-core` (app, render, core), `ember-desktop`, `ember-android`, `ember-devtools` (dev source set only).
- Third party, all in the register: libGDX (`ShapeRenderer` is in the core jar), the LWJGL3 and Android backends and
  natives, the Android Gradle plugin and desugaring.
- No downloads expected: everything is in the version catalog and was resolved for I3-050 and I3-060. The Android
  `application` plugin is the same AGP artifact as the `library` plugin. If `--offline` fails, I stop and ask.

## Lifecycle/resource ownership
- `EmptyScene` owns its `ShapeRenderer`: created in `enter`, disposed in `exit`. libGDX recreates its managed mesh
  and shader after Android context loss.
- The engine owns the camera and the renderer (F3-004); the scene only writes the camera.
- Launchers own nothing beyond what F3-005 describes.

## Error handling
- No GL 3.x: F3-005's boot error.
- Missing manifest or components class: the existing boot and build errors (F3-003, F3-004).
- Any boot exception on desktop release runs lands in the crash log (F3-005).

## Performance considerations
- Budget (LOW_POLY tier): the empty scene must hold 60 fps on desktop and stay under 16.7 ms average on the API 23
  emulator. The emulator number is recorded, not enforced, because the emulator's GPU depends on the host
  (`hw.gpu.mode`).
- Measured by the demo's own frame-time log, not by a unit test.

## Worked example
```java
public static EngineConfig config(boolean devMode) {
    EngineConfig config = new EngineConfig();
    config.devMode = devMode;
    config.backgroundColor.set(0.16f, 0.20f, 0.26f, 1f);
    config.debugOverlayVisibleAtStart = devMode;
    config.components = new DemoComponents();
    config.firstScene = EmptyScene::new;
    return config;
}

@Override protected void update(float delta) {
    angle = (angle + 360f * delta / ORBIT_SECONDS) % 360f;
    PerspectiveCamera camera = context().renderer().camera();
    camera.position.set(MathUtils.sinDeg(angle) * ORBIT_RADIUS, CAMERA_HEIGHT, MathUtils.cosDeg(angle) * ORBIT_RADIUS);
    camera.up.set(Vector3.Y);
    camera.lookAt(0f, 0f, 0f);
}
```

## Acceptance criteria
1. `gradlew build :ember-android:lint --offline` passes with the three new modules, including the module check, the
   API check over `demos/demo-empty/core` and the demo's `ArchitectureTest`.
2. `gradlew :demos:demo-empty:android:assembleDebug assembleRelease --offline` builds; the release build runs R8 with
   the generated keep rules, and the APK contains `libgdx.so` for the three ABIs.
3. On desktop the window shows the grid, axes and moving camera; the log shows OpenGL 3.3 and the frame-time lines.
   Checked by running it; I describe and, where I can, capture a screenshot.
4. On the API 23 emulator (`ember-api23`) the same scene runs in landscape; logcat shows OpenGL ES 3.0 and frame
   times. Checked with `adb install`, `adb logcat` and `adb exec-out screencap`.
5. Pausing and resuming the app on the emulator (home, then back) brings the scene back without errors.
6. The release desktop jar contains no `ember-devtools` classes.
7. The frame times from criteria 3 and 4 are written into this spec's implementation notes.

## Tests
- **Unit:** `EmptyDemoTest` (config values: first scene set, components set, overlay only in dev mode); the demo's
  `ArchitectureTest`.
- **Build:** the module check, the API check, the release-classpath check, the keep-rule and schema tasks.
- **Run checks (not automated):** criteria 3 to 5 on desktop and the emulator. No unit test opens a window.

## Risks/open questions
1. **OpenGL ES 3.0 on the API 23 emulator.** ADR3-004 left this for spike S3-01 to confirm, and it has not run. The
   local AVD `ember-api23` (x86_64, default image) has `hw.gpu.enabled=no` and `hw.gpu.mode=auto`. Whether this
   image and emulator version give an ES 3.0 context is unknown until it boots; if it reports ES 2.0, the app stops
   with F3-005's message. **Proposed:** try it as is first, then with host GPU rendering
   (`-gpu host`). If neither gives ES 3.0, I stop and ask. The choices would then be a newer system image (a download,
   needing approval) or a change to ADR3-004.
2. **What "empty" shows.** The roadmap asks for a clear colour and a camera. A clear colour alone cannot show that
   the camera, depth buffer and shaders work. **Proposed:** a grid, axes and an orbiting camera drawn with libGDX's
   `ShapeRenderer`, in demo code only. The alternative is the clear colour and the debug overlay only.
3. **`ShapeRenderer` under a GL 3.3 core profile and ES 3.0.** Its built-in shaders are GLSL 1.x style. The devtools
   smoke run showed `SpriteBatch` working under the 3.3 core profile, so libGDX adapts its own shaders there, but
   `ShapeRenderer` has not been run. **Proposed:** if it fails, draw the lines with a small mesh and a GLSL 3.30 /
   3.00 ES shader pair in the demo, and record it for Phase 1's debug drawing.
4. **Construo moves out of I3-090.** The register says "Construo with I3-090", but packaging downloads JDKs and the
   empty demo has nothing to ship. **Proposed:** leave Construo to the first demo that is packaged for players
   (Phase 2, `demo-arena`), and change the register line to "Construo with the first packaged demo". The alternative
   is to add the plugin now and not run the packaging task.
5. **Name `demo-empty`.** Matches the roadmap's "empty 3D scene" and stays useful as the `blank` template's source.
   Alternative: `demo-hello`. **Proposed: `demo-empty`.**
6. **One shared Android script** instead of Ember2D's copy per demo (F3-005 proposed it). A demo with unusual needs can
   still add to its own `build.gradle` after applying it.

## Implementation notes (2026-12-03, I3-090)
- **Running on the emulator needs two flags.** The API 23 and API 24 x86_64 images both ask for
  `GLESDynamicVersion = on`, but the emulator (35.1.20) keeps it off by default and caps the guest at OpenGL ES 2.0
  (`ANDROID_EMU_gles_max_version_2`). The demo then stops at boot with F3-005's message. With the flags the guest
  offers OpenGL ES 3.1:
  ```
  emulator -avd ember-api23 -gpu host -feature GLESDynamicVersion
  gradlew :demos:demo-empty:android:installDebug
  ```
- **The developer approved downloading an API 24 image** (`system-images;android-24;default;x86_64`) while the cause
  was unknown, and I created the AVD `ember-api24` from it (screen and RAM as `ember-api23`). It also needed the
  flag. The flag alone fixes API 23, so the gate ran on `ember-api23`; `ember-api24` is kept as a second check.
- **Measured (dev build, debug overlay on, LOW_POLY):**

  | Where | GL | Average frame time | Engine time (overlay) |
  |---|---|---|---|
  | Desktop, RTX 4070, vsync at the display rate | OpenGL 3.3.0 core | 5.5–5.6 ms (about 180 fps) | — |
  | `ember-api24` emulator | OpenGL ES 3.1 | 16.7 ms (60 fps) | — |
  | `ember-api23` emulator | OpenGL ES 3.1 | 24.8–28.0 ms (36–40 fps) | 0.23 ms |

  The API 23 emulator misses the 16.7 ms target. The engine's own work is 0.23 ms per frame, and the same host runs
  API 24 at 60 fps, so the time goes into the API 23 image's GL path, not the engine. As the spec says, the emulator
  number is recorded, not enforced; real phones are the developer's check.
- **Pause and resume** (home, then the launcher) on both emulators logged `Suspended` and `Resumed`, and the scene
  kept drawing with no GL errors.
- **A `ReferenceGrid` component** draws the grid: a `RENDER`-phase system needs a family, and families need a
  component. `DemoComponents` registers it, so the keep rules and schema tasks have a real component to work on.
- **`ShapeRenderer` works under the 3.3 core profile and ES 3.x** (risk 3); no fallback shader was needed.
- **Axes are lifted 5 cm** above the grid; at 1 cm the X axis flickered against the grid line under it.
- **The release APK** is signed with the debug key (no upload key here) and contains `libgdx.so` and
  `libgdx-freetype.so` for `arm64-v8a`, `armeabi-v7a` and `x86_64`.
- **Screenshots** were taken on the emulators with `adb exec-out screencap`. The desktop window could not be
  captured from this session; the log shows it drew frames on OpenGL 3.3.

