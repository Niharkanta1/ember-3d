# 00 — Getting started

This chapter covers what Phase 0 delivers: building Ember3D, running the empty 3D scene on desktop and on an Android
emulator, starting your own game with `newGame`, the dev tools, logging, and the checks every build runs. Later
chapters cover rendering, gameplay and the genres.

> Status: approved by the developer at the Phase 0 gate (G3-0, 2026-12-03). Written from the delivered code and
> `demo-empty`.

## 1. What you get in Phase 0
- **A Gradle multi-module build** (`PROJECT_STRUCTURE.md`):
  - the engine: `ember-core`, `ember-desktop`, `ember-android`, `ember-devtools`;
  - `kits/kit-gameplay`, with health, damage, pools and spawners in `kit.common`;
  - the tools `tools/android-api-check`, `tools/asset-tools` and `tools/new-game`;
  - the demo `demos/demo-empty` (`core`, `desktop`, `android`).
- **Ember2D's engine core, made 3D-ready:** a 3D `Transform` with hierarchy, pointer rays, the ECS, scenes,
  assets, input, audio, UI, saves and the data layer. Ember2D's tests came along and pass.
- **An empty 3D scene** (`demo-empty`): a grid and axes seen through the engine's camera, on OpenGL 3.3 (desktop) and
  OpenGL ES 3.0 (Android).
- **Dev tools** in dev runs: ImGui panels over the game, hot reload, screenshots.
- **A project generator** (`newGame`) that writes a new game with all three modules.
- **Checks on every build:** architecture tests, the module check and the Android API check.

- **Export** of a game as a Windows program or an Android app, see [Export](editor/export.md).

## 2. Prerequisites
| Tool | Version | Notes |
| --- | --- | --- |
| JDK | 21 | Gradle runs on it. Code is compiled to the Java 17 API (`--release 17`), so newer APIs fail at compile time. |
| Gradle | none to install | Use the wrapper (`.\gradlew.bat` on Windows, `./gradlew` elsewhere); it fetches Gradle 9.9.2. |
| Android SDK | Platform 36 and Build-Tools 36.0.0 | Needed because the Android modules are part of every build. Point to it with `ANDROID_HOME` or a `local.properties` file with `sdk.dir=...` (git-ignored). |
| Android emulator | an API 23 x86_64 image | Only to run on Android without a phone; see section 5. |
| A GPU with OpenGL 3.3 | — | Desktop needs a 3.3 core profile; Android needs OpenGL ES 3.0. |

Install the Android parts with the SDK manager. You accept the licences yourself; the build never downloads SDK
parts on its own (`android.builder.sdkDownload=false`):
```powershell
sdkmanager "platforms;android-36" "build-tools;36.0.0"
```

Versions are pinned in one file, `gradle/libs.versions.toml`: libGDX 1.14.2, Android Gradle plugin 9.5.2, imgui-java,
LWJGL 3.4.1, JUnit, AssertJ and ArchUnit. Only dependencies in the register in `TECHNICAL_DECISIONS.md` may be added.

## 3. Build and test
From the repository root:
```powershell
.\gradlew.bat build
```
`build` compiles every module, including the Android library and the demo's APKs. It runs all unit and architecture
tests, Android lint and the Android API check, and checks the module graph. A green run prints `Module dependencies
OK for 15 projects.` and ends with `BUILD SUCCESSFUL`.

Useful variations:
```powershell
.\gradlew.bat :ember-core:test                       # one module's tests
.\gradlew.bat timingTest                             # tests with a time limit, on a quiet computer
.\gradlew.bat build -x :tools:android-api-check:lint # skip the API check (about 10–20 s) while iterating
.\gradlew.bat build --offline                        # no network; everything is cached after the first build
.\gradlew.bat projects                               # list all modules
```
Test reports: `<module>/build/reports/tests/test/index.html`.

## 4. Run the empty scene on desktop
```powershell
.\gradlew.bat :demos:demo-empty:desktop:run
```
A 1280 × 720 window titled "Ember3D Empty Scene dev" opens:
- a dark blue-grey background;
- a grey 10 × 10 m ground grid, with the X, Y and Z axes in red, green and blue;
- the camera circling the origin once every 30 seconds;
- the debug overlay in the top-left corner (FPS, frame time, engine time, entities, render calls).

Close the window to stop. (`demo-empty` has no input bindings; a game made with `newGame` also quits on Esc.)

`run` is a **dev run** (`-Dember.devMode=true`). It adds:
- debug logging and the dev log file (section 7);
- the **dev tools**: F1 shows and hides the ImGui panels (Entities, Inspector, Time, Frame, Debug draw, Events,
  Assets);
- **F3** toggles the debug overlay;
- **F12** saves a screenshot `shot-<time>.png` to `logs/`, without the panels;
- **hot reload:** the assets are read from `demos/demo-empty/core/assets`, and a saved file is reloaded without a
  restart.

The log shows the GL context and, every 5 seconds, the frame time:
```text
INFO  [render] OpenGL 3.3.0 NVIDIA 617.42 | NVIDIA Corporation | NVIDIA GeForce RTX 4070/PCIe/SSE2
INFO  [demo] frame 5.6 ms avg (180 fps) over 900 frames
```

**The launcher.** `demos/demo-empty/desktop/src/main/java/dev/ember3d/demo/empty/desktop/DesktopLauncher.java` shows
the order every desktop launcher follows:
1. `StartupHelper.startNewJvmIfRequired()`: restarts the JVM with `-XstartOnFirstThread` on macOS, and avoids a crash
   on Windows user names with non-Latin characters.
2. `DesktopLogging.configure(devMode, EmptyDemo.NAME)`: log levels and the dev log file.
3. `CrashLog.install(...)`: release runs only (section 9).
4. `DesktopGraphics.configure(window, config)`: an OpenGL 3.3 core context with 24-bit depth and 8-bit stencil.
   **Without this call you get OpenGL 2.0, and boot stops** with "Ember3D needs OpenGL 3.3 (desktop) or OpenGL ES
   3.0 (Android)…".
5. `new Lwjgl3Application(game, window)`, with `DesktopWindow.focusListener(game)` so the game pauses when the window
   loses focus.

The game is configured, not subclassed. `EmptyDemo.config(devMode)` returns an `EngineConfig` (background colour,
first scene, components, overlay), and both launchers use it.

The dev launcher (`src/dev/java/.../DevLauncher.java`) wraps the same launcher with hot reload and `DevTools::wrap`.
It lives in a separate `dev` source set, so release jars never contain the dev tools. `verifyReleaseClasspath`, part
of `check`, fails the build if they would.

## 5. Run on Android
### On a phone
Turn on USB debugging, then:
```powershell
.\gradlew.bat :demos:demo-empty:android:installDebug
adb shell am start -n dev.ember3d.demo.empty/dev.ember3d.demo.empty.android.AndroidLauncher
```
The same scene runs full screen in landscape. Back leaves the app. The APK runs on Android 6 (API 23) and newer, and
contains the libGDX natives for `arm64-v8a`, `armeabi-v7a` and `x86_64`. Debug builds run in dev mode (debug logging,
overlay visible at start), and release builds do not.

### On the API 23 emulator
The emulator caps the guest at OpenGL ES 2.0 unless you turn on host GPU rendering and the dynamic GLES version. Without
both flags the app stops at boot with the OpenGL message above:
```powershell
emulator -avd ember-api23 -gpu host -feature GLESDynamicVersion
```
Then install as for a phone. `ember-api23` is an AVD made from the API 23 `default` x86_64 system image; with the flags it
offers OpenGL ES 3.1.

**Smoke test.** The engine's log categories are the logcat tags:
```powershell
adb logcat -c
adb shell am start -W -n dev.ember3d.demo.empty/dev.ember3d.demo.empty.android.AndroidLauncher
adb shell input keyevent KEYCODE_HOME     # expect "Suspended"
adb shell am start -W -n dev.ember3d.demo.empty/dev.ember3d.demo.empty.android.AndroidLauncher   # expect "Resumed"
adb shell input keyevent KEYCODE_BACK     # expect "Shut down"
adb logcat -d -s core:* render:* AndroidRuntime:E
```
Expect `OpenGL ES 3.x` from `render`, then `Suspended`, `Resumed` and `Shut down` from `core`, and no `AndroidRuntime`
errors.

**Frame times measured at the Phase 0 gate** (dev build, overlay on): desktop about 5.6 ms (vsync at 180 Hz); an
API 24 emulator 16.7 ms; the API 23 emulator 25–28 ms. The engine itself takes about 0.2 ms per frame, so the API 23
number is the emulator image's GL path, not the engine. Real phones are the check that counts.

### The Android module
An app's Android module is a launcher class, a manifest and six lines of build script:
```java
public final class AndroidLauncher extends EmberAndroidLauncher {
    @Override
    protected EngineConfig config(boolean devMode) {
        return EmptyDemo.config(devMode);
    }
}
```
```groovy
ext.emberApp = [
        namespace    : 'dev.ember3d.demo.empty.android',
        applicationId: 'dev.ember3d.demo.empty',
        core         : ':demos:demo-empty:core',
        components   : 'dev.ember3d.demo.empty.DemoComponents',
        assets       : 'demos/demo-empty/core/assets',
        extraNatives : [],
]
apply from: rootProject.file('gradle/ember-android-app.gradle')
```
The shared script `gradle/ember-android-app.gradle` does the rest:
- the version code from the project version;
- release signing;
- R8 with the generated component keep rules (`emberKeepRules`) and the component schema (`emberComponentSchema`);
- the libGDX natives;
- Java 17 with desugaring;
- the SDK levels from the version catalog.

The OpenGL ES 3.0 requirement comes from `ember-android`'s manifest, so your manifest does not repeat it.

## 6. Start your own game
### Create it
```powershell
.\gradlew.bat newGame "-PgameName=forest-run" "-PgamePackage=com.example.forestrun"
```
**In PowerShell, quote the `-P` options.** Unquoted, PowerShell splits `-PgamePackage=com.example.forestrun` at the
first dot, and Gradle reports `Task '.example.forestrun' not found`. Bash and cmd need no quotes.

Options:
| Option | Rule | Default |
| --- | --- | --- |
| `-PgameName` | lower-case words joined by `-`, at most 40 characters | required |
| `-PgamePackage` | two or more lower-case parts, no Java keywords, not inside `dev.ember3d` (except `dev.ember3d.demo.*` and `dev.ember3d.games.*`, kept for this repository's demos and games) | required |
| `-PgameTitle` | at most 60 characters; no quotes, `\`, `<`, `>`, `&` or line breaks | from the name: "Forest Run" |
| `-Ptemplate` | `blank` (genre templates arrive with the games that define them) | `blank` |

Every broken rule is listed at once, and nothing is written. A folder or `settings.gradle` entry that already exists is
refused the same way.

The output:
```text
Created games/forest-run (core, desktop, android) from the 'blank' template (18 files):
  package com.example.forestrun, classes ForestRunGame and ForestRunComponents, title "Forest Run"
  added to settings.gradle
Run it with:
  ./gradlew :games:forest-run:desktop:run
  ./gradlew :games:forest-run:android:installDebug
  ./gradlew :games:forest-run:core:test
```

### What you get
```text
games/forest-run/
  core/
    build.gradle                         api project(':ember-core'); add kits here
    assets/manifest.json                 the asset list (one entry: input)
    assets/input.json                    actions: quit (Esc, Back, pad Back), ui_back, ui_confirm; axis ui_nav
    assets/ART-CREDITS.txt               list every asset with author and licence
    src/main/java/com/example/forestrun/
      ForestRunGame.java                 NAME and config(devMode): the EngineConfig both launchers use
      ForestRunComponents.java           register your components here
      MainScene.java                     the first scene
    src/test/java/.../ArchitectureTest.java
  desktop/                               DesktopLauncher, DevLauncher (dev source set), verifyReleaseClasspath
  android/                               AndroidLauncher, manifest, resources, R8 rules, emberApp block
```
The launchers are copies of `demo-empty`'s, with your package, class names and title. Run the game with
`.\gradlew.bat :games:forest-run:desktop:run`. You see the background colour and, at the bottom, "Forest Run - Esc to
quit" (or "Back to quit" on Android). Esc quits through the `quit` action.

**The app icon.** Every game, like every demo, shows the Ember3D logo as its Android launcher icon and its desktop
window icon. To use your own, put a PNG named `icon.png` (square, 512 px or larger, transparent background) in the
game's folder, `games/forest-run/icon.png`, and rebuild; the build makes every size from it (F3-054).

`MainScene` is where your game starts:
```java
final class MainScene extends Scene {
    private Input input;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        PerspectiveCamera camera = context.renderer().camera();
        camera.position.set(0f, 6f, 12f);
        camera.up.set(Vector3.Y);
        camera.lookAt(0f, 0f, 0f);
        // ...the hint label in ui()
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
```
Units are metres, seconds and degrees, with Y up (`CODING_GUIDELINES.md`). Each scene has its own world, timers,
tweens, UI and asset group. A 3D object in the template comes with Phase 1's models.

### Use a kit
To use health, damage, pools and spawners, add the kit to `core/build.gradle` and register its components:
```groovy
api project(':kits:kit-gameplay')
```
```java
@Override
public void register(ComponentRegistry registry) {
    CommonKit.register(registry);
}
```
Everything registered in `<Game>Components` is kept by R8 in Android release builds. A component that is not
registered there is stripped.

### Add assets
Put files under `games/<name>/core/assets/` and let the asset tool add them to `manifest.json`:
```powershell
.\gradlew.bat assetManifest "-Pgame=forest-run"
.\gradlew.bat assetManifest "-Pgame=forest-run" "-Pprune=true"   # also remove entries whose file is gone
```
It looks in `games/<name>` first, then `demos/<name>`. Existing entries are kept, IDs come from the folder (`tex.`,
`sfx.` and so on), and a manifest it cannot parse is never overwritten. glTF models (`.gltf`, `.glb`) and `.hdr`
environments are listed as "waiting for Phase 1" and not added yet, because the engine cannot load them yet.

### Remove a game
Delete `games/<name>` and its three `include 'games:<name>:…'` lines in `settings.gradle`.

## 7. Logging
### Writing log messages
Get a logger once per class, by category, and keep it in a field:
```java
import dev.ember3d.core.Log;

public final class LevelLoader {
    private static final Log LOG = Log.get("levels");

    public void load(String levelId) {
        LOG.info("Loading " + levelId);
    }
}
```
Levels, from most to least severe: `ERROR`, `WARN`, `INFO`, `DEBUG` (`OFF` turns a category off). `error` and `warn`
also take a `Throwable`. In per-frame code, check the level before building a string:
```java
if (LOG.isEnabled(LogLevel.DEBUG)) {
    LOG.debug("Entities alive: " + count);
}
```

### Configuring levels and output
The launchers set the levels. To change them yourself:
```java
LogConfig.setDefaultLevel(LogLevel.INFO);       // all categories
LogConfig.setLevel("assets", LogLevel.DEBUG);   // one noisy category
LogConfig.addSink(mySink);                      // another destination, e.g. an in-game console
```
Messages go to the libGDX logger: the console on desktop, logcat on Android. Before libGDX starts (and in unit
tests) they go to standard error.

### Dev and release
| | Dev (`gradlew run`, Android debug) | Release (jar, Android release) |
| --- | --- | --- |
| Default level | `DEBUG` | `INFO` |
| Dev log file (desktop) | `<game>/desktop/logs/<name>-dev.log` | none |
| Crash log (desktop) | no; exceptions go to the console | yes (section 9) |
| Debug overlay | shown at start (`demo-empty`, the `blank` template) | off unless `debugOverlayInRelease` |

A dev log line:
```text
2026-12-03 22:42:45.578 INFO  [launcher] Zz Scratch Game dev (dev mode)
```
`logs/` is git-ignored. `Log` and `LogConfig` are static on purpose: logging is needed before the engine context exists.

## 8. The checks every build runs
You do not run anything extra, but you need to read a failure when you see one.

### Architecture rules
Each module's `ArchitectureTest` applies the rules of `ARCHITECTURE.md`:
| Rule | Applies to | Example of a violation |
| --- | --- | --- |
| Engine package layering: `core` → `event`/`ecs`/`assets`/`input` → `render`/`ui`/`audio`/… → `data`/`save` → `app` | `ember-core` | `ember.core` importing `ember.render`; any engine package importing `ember.app` |
| Only documented packages | `ember-core` | adding `dev.ember3d.misc` without updating `ARCHITECTURE.md` and the rules |
| No genre words in engine names: `jump`, `weapon`, `quest`, `inventory`, `bullet`, `enemy`, `platformer`, `shooter`, `rpg`, `novel` | `ember-core` | `dev.ember3d.render.BulletTrail` |
| Android-safe Java: no `java.nio.file`, `java.awt`, `javax.*`, `java.lang.management`, `ProcessBuilder`, `System.exit` | `ember-core`, kits, game and demo cores | `Paths.get(...)` in a game's core |
| No threads | the same | `new Thread(...)`, executors, `Thread.sleep` |
| `Gdx.files` only in `ember.assets` and `ember.save` | the same | reading a file in a scene |
| Reflection only in `ember.data` | the same | `Class.forName` in a kit |
| Public API: `internal` packages are never `@PublicApi`, and `@PublicApi` types never expose backend, `android.*`, file or `internal` types | the same | a `@PublicApi` method returning `FileHandle` |
| No package cycles | `ember-core` | `ecs` and `input` importing each other |

Desktop-only modules (`ember-desktop`, `ember-devtools`, the launchers, the tools) are exempt from the Android rules.
A failure is a normal test failure. The test name is the rule, and the message names the class, the call and the
line. Fix the code, not the rule: a rule change is an architecture change and needs an ADR.

The rules live in `ember-core/src/testFixtures/java/dev/ember3d/archtest/EmberArchitectureRules.java`. A new kit or
game core applies them with a three-line `ArchitectureTest` (`newGame` writes it for you) and
`testImplementation testFixtures(project(':ember-core'))`.

### The module check
`verifyModuleDependencies` checks the module graph against `allowedModuleDependencies` in the root `build.gradle`:
- engine modules depend only on `ember-core`;
- `kit-gameplay` depends only on `ember-core`;
- tools depend on no engine module;
- a game's or demo's `core` may use `ember-core` and kits;
- its `desktop` module may use its own `core`, `ember-desktop` and `ember-devtools`;
- its `android` module may use its own `core` and `ember-android`.

`games/*` and `demos/*` follow the same rules, so a new game needs no change here. A failure reads:
```text
:games:forest-run:core must not depend on :ember-desktop (allowed: [:ember-core, :kits:[^:]+])
```

### The Android API check
`tools/android-api-check` compiles `ember-core`, every kit and every game and demo `core` as Android code with
minSdk 23, and runs Android lint over it. A call that Android 6 lacks fails the build:
```text
Call requires API level 33 (current min is 23): java.lang.String#lines [NewApi]
```
New kits, games and demos are picked up without a change to the check.

## 9. Release builds
**Desktop.** `gradlew :games:my-game:desktop:exportDesktop`, or *Project > Export...* in the editor, makes a program with its own
Java ([Export](editor/export.md)). A release run is any start without `-Dember.devMode=true`:
- `INFO` logging;
- no dev tools;
- the version from the jar manifest in the window title;
- crash logs.

When a release run dies from an uncaught exception, it writes `crash-<yyyyMMdd-HHmmss>.log` (version, OS, Java
version, stack trace) and logs its path at `ERROR` level:
| OS | Folder |
| --- | --- |
| Windows | `%APPDATA%\<name>\` |
| macOS | `~/Library/Application Support/<name>/` |
| Linux | `$XDG_DATA_HOME/<name>/` or `~/.local/share/<name>/` |

**Saves and settings** go to `~/.ember3d/<name>/` on desktop and to the app's private storage on Android. The log
says where at boot (`Saves in …`).

**Android.** `assembleRelease` builds an R8-shrunk APK with your component keep rules. To sign it with your upload
key, set these Gradle properties outside the repository (`~/.gradle/gradle.properties`, never in the project):
```properties
ember.signing.storeFile=C:/keys/upload.jks
ember.signing.storePassword=...
ember.signing.keyAlias=upload
ember.signing.keyPassword=...
```
Without them the release build is signed with the debug key and a warning: fine for testing, not for a store.

## 10. Common mistakes
| Symptom | Cause | Fix |
| --- | --- | --- |
| `Task '.example.mygame' not found` | PowerShell split an unquoted `-P` option | quote it: `"-PgamePackage=com.example.mygame"` |
| `Ember3D needs OpenGL 3.3 (desktop) or OpenGL ES 3.0 (Android); this device offers only OpenGL 2.0` on desktop | the launcher does not call `DesktopGraphics.configure`, or the driver is old | add the call; update the graphics driver |
| The same message on the emulator | the emulator caps the guest at OpenGL ES 2.0 | start it with `-gpu host -feature GLESDynamicVersion` |
| `Failed to find Build Tools revision 36.0.0` | build-tools missing | `sdkmanager "build-tools;36.0.0"` |
| `SDK location not found` | neither `ANDROID_HOME` nor `local.properties` set | set one of them |
| `Call requires API level NN (current min is 23) [NewApi]` | shared code uses a Java API that Android 6 lacks | use one that exists on API 23 (`CODING_GUIDELINES.md`, Android safety) |
| Compile error about a Java API your JDK has | code is compiled with `--release 17` | use a Java 17 API |
| `... is not listed in allowedModuleDependencies` | a new module outside `games/`, `demos/`, `kits/` or `tools/` | add it to the root `build.gradle` map, following `ARCHITECTURE.md` |
| `Dev tools must not be in a release build` | `ember-devtools` added to `implementation` | keep it on `devImplementation` |
| A component missing in the Android release build | not registered in `<Game>Components` | register it; R8 keeps only registered components |
| `newGame` says "already exists" or "already includes" | the folder or `settings.gradle` entry is there | pick another name, or remove the old game (section 6) |
| No dev log file | started without `gradlew run` (release mode) | use `run`, or pass `-Dember.devMode=true` |
| Window title says `dev` instead of a version | running from classes, not a jar | expected; the version comes from the jar manifest |

## 11. Where to look when something breaks
1. **Console or logcat:** the first `ERROR` or `WARN` line and its category.
2. **Dev log:** `<game>/desktop/logs/<name>-dev.log`, with timestamps.
3. **Crash log:** the per-OS folder in section 9 (desktop release runs).
4. **Dev tools:** F1 in a dev run. The Assets panel shows the last hot-reload error, and the Events panel shows the
   last 200 events.
5. **Test reports:** `<module>/build/reports/tests/test/index.html`. Architecture failures name the rule and the
   line.
6. **Lint reports:** the path printed by a failed `:tools:android-api-check:lint` or `:…:android:lint`.
7. **Gradle:** rerun with `--stacktrace`.
