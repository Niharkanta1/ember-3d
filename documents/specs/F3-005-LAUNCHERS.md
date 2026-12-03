# F3-005 — Launchers

- Status: Implemented (I3-050, 2026-12-03); approved by the developer 2026-12-03 with the proposed defaults
- Phase: 0
- Module / package: `ember-desktop` (`dev.ember3d.desktop`), `ember-android` (`dev.ember3d.android`)
- Depends on: F3-004 (`EmberGame`, `EngineConfig.qualityTier`); ADR3-004 (desktop OpenGL 3.3+, Android OpenGL
  ES 3.0, minSdk 23); Ember2D F-005 and F-022 (the design being ported)
- Tasks: I3-050

## Goal
Bring Ember2D's two platform modules to Ember3D, so a game can start on desktop and Android:
- `ember-desktop`: the LWJGL3 helpers (start-up, logging, crash logs, window focus);
- `ember-android`: the base launcher activity.

Both ask for the OpenGL version that ADR3-004 decided on, with a depth buffer fit for 3D, and fail with a clear
message on a device that does not have it.

## Scope
Ported from Ember2D (commit `228ea58`), renamed to `dev.ember3d`, with no behaviour changes except those listed
below:
- **`ember-desktop`:**
  - `StartupHelper`: restarts the JVM with `-XstartOnFirstThread` on macOS, and works around non-ASCII user paths on
    Windows. It is third-party code under Apache 2.0 and keeps its licence header.
  - `DesktopLogging`: `-Dember.devMode=true` turns on dev mode and the dev log file in `logs/`.
  - `FileLogSink`.
  - `CrashLog`: release runs write `crash-<time>.log` to the game's app-data folder.
  - `DesktopWindow.focusListener`: releases held input when the window loses focus.
- **`ember-android`:**
  - `EmberAndroidLauncher`: the base activity. The game implements `config(devMode)`.
    - Dev mode follows the app's debuggable flag.
    - Logs go to logcat.
    - It runs in immersive mode and draws under cut-outs, with the accelerometer and compass off.
  - `consumer-rules.pro`: the gdx-controllers keep rule.
- **Ported tests:** `CrashLogTest` and `DesktopLoggingTest`.
- **Build:**
  - `settings.gradle` includes both modules.
  - The root module check gains their rules: platform modules depend on `ember-core` only.
  - The version catalog gains, for these two modules: the LWJGL3 and Android backends, the desktop natives,
    gdx-controllers for desktop and Android, the Android Gradle plugin, desugaring, and the SDK levels (compile and
    target 36, min 23).
  - All of these are already in the dependency register (D3 table, "launchers", I3-050) and are Ember2D's pins.

Changed for 3D:
- **New `DesktopGraphics.configure(Lwjgl3ApplicationConfiguration, EngineConfig)`:** the desktop window settings the
  engine needs.
  - An OpenGL 3.3 core profile context (`GL30` emulation, 3.3) for both quality tiers.
  - A back buffer with a 24-bit depth buffer and an 8-bit stencil buffer.
  - The game still sets its own title, size, icons and frame rate.
- **The Android launcher's default configuration:**
  - `useGL30 = true`;
  - a 24-bit depth buffer and an 8-bit stencil buffer, with libGDX's config chooser falling back when the device
    has less;
  - the immersive, cut-out, accelerometer and compass settings unchanged.
- **The `ember-android` manifest** declares `<uses-feature android:glEsVersion="0x00030000" android:required="true"/>`.
  The declaration merges into every game's manifest, so Google Play does not offer the game to devices without ES 3.0.
- **A clear error without OpenGL ES 3.0 / OpenGL 3.3:**
  - libGDX silently falls back to GL 2.0 when it cannot create a 3.x context.
  - `GdxRenderer.create` (F3-004) now checks `Gdx.gl30` and throws `IllegalStateException`, for example "Ember3D
    needs OpenGL 3.3 (desktop) or OpenGL ES 3.0 (Android); this device offers only OpenGL 2.0 (driver: …)". On
    desktop this lands in the crash log.
  - It also logs the GL version, vendor and renderer at boot (info level).
- **Names:** only the package names change. Ember2D's launcher messages never say "Ember2D", and the folders are
  named after the game.

## Non-goals
- **Things that belong to a game's or demo's own modules:**
  - its desktop and Android launcher classes;
  - the Android app module: the keep-rule and schema Gradle tasks, extracting libGDX's natives per ABI, the version
    code, signing;
  - packaging with Construo.

  The first app arrives with F3-009 (I3-090), and the `new-game` template with I3-070 (see "Risks", item 2).
- **The dev launcher with hot reload and the dev tools:** I3-060.
- **The Android API lint** (`tools/android-api-check`): I3-070.
- **Recreating GL objects after Android context loss:**
  - libGDX restores managed textures, meshes and shaders itself, and the Phase 0 renderer holds only those.
  - Frame buffers and other unmanaged objects come with Phase 1, whose specs handle their recreation.
- **The LWJGL version pin** (3.4.1) that imgui-java needs: it comes with the dev tools in I3-060. Until then the
  desktop module uses the LWJGL version libGDX 1.14.2 brings.
- **Measuring on the API 23 emulator:** F3-009.

## User-facing behaviour
- **Desktop launcher of a game** (in the game's own module, I3-090), with the same shape as Ember2D's:
  ```java
  public static void main(String[] args) {
      if (StartupHelper.startNewJvmIfRequired()) return;
      boolean dev = DesktopLogging.devModeFromSystemProperty();
      DesktopLogging.configure(dev, "arena");
      if (!dev) CrashLog.install("arena", version);
      EngineConfig config = ArenaSetup.config(dev);
      Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
      window.setTitle("Arena");
      window.setWindowedMode(1280, 720);
      DesktopGraphics.configure(window, config);          // GL 3.3 core, 24-bit depth
      EmberGame game = new EmberGame(config);
      window.setWindowListener(DesktopWindow.focusListener(game));
      new Lwjgl3Application(game, window);
  }
  ```
- **Android launcher of a game:**
  ```java
  public final class AndroidLauncher extends EmberAndroidLauncher {
      @Override protected EngineConfig config(boolean devMode) { return ArenaSetup.config(devMode); }
  }
  ```
- **On a machine without the required OpenGL version,** the game stops at boot with the message above: a crash log
  on desktop, logcat on Android. It does not show a black screen.

## API sketch
```java
package dev.ember3d.desktop;

@PublicApi public final class DesktopGraphics {
    /** GL 3.3 core profile (GL30 emulation), RGBA8 with 24-bit depth and 8-bit stencil. Returns {@code window}. */
    public static Lwjgl3ApplicationConfiguration configure(Lwjgl3ApplicationConfiguration window, EngineConfig config);
    public static final int GL_MAJOR = 3, GL_MINOR = 3, DEPTH_BITS = 24, STENCIL_BITS = 8;
}
// Ported unchanged: StartupHelper, DesktopLogging, FileLogSink, CrashLog, DesktopWindow.

package dev.ember3d.android;

@PublicApi public abstract class EmberAndroidLauncher extends AndroidApplication {
    protected abstract EngineConfig config(boolean devMode);
    /** Immersive, under cut-outs, sensors off, GL ES 3.0, 24-bit depth, 8-bit stencil. Override to change. */
    protected AndroidApplicationConfiguration androidConfig();
    /** The same settings without an activity (also used by tests). */
    public static AndroidApplicationConfiguration defaultConfiguration();
    protected final boolean isDebuggable();
}
```
`EngineConfig` is passed to `DesktopGraphics.configure` so that later tiers can ask for more without changing the
signature. The semirealistic tier will want MSAA, for example; Phase 10 decides that.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one `DesktopGraphics.configure` call on desktop, and one overridden method on Android. Everything
  else keeps Ember2D's names.
- **Names:**
  - `configure` follows the libGDX configuration objects it works on.
  - `defaultConfiguration` says the result is a new object to adjust.
- **Units and conventions:** bits for buffer depths, and OpenGL version numbers.
- **Per-frame calls:** none. Everything here runs once at start-up.
- **Cost:** `StartupHelper` may restart the JVM on macOS, as its Javadoc says. Nothing else is costly.
- **Internal state:** none is handed out; the configuration objects belong to the caller.
- **Misuse:**
  - forgetting `DesktopGraphics.configure` gives a GL 2.0 context, and boot fails with the message above, which
    names the call to add;
  - an old device gets the same message on Android.

## Data model
- **No new data.**
- **Folders:**
  - the crash logs: the per-OS app-data folder `<appdata>/<game>` (unchanged);
  - the dev log: `logs/<game>-dev.log` under the working directory, as in Ember2D.

## Dependencies
- **New entries in `gradle/libs.versions.toml`,** all from the register and pinned to Ember2D's versions:
  - `gdx-backend-lwjgl3`, `gdx-backend-android`;
  - `gdx-controllers-desktop`, `gdx-controllers-android`;
  - `android-desugar` 2.1.5;
  - the Android Gradle plugin 9.5.2 (`android.library` here; `android.application` for I3-090);
  - the SDK levels.
- **Downloads:** all of these are in the local Gradle cache from Ember2D, and the Android SDK (platform 36) is
  installed. The build runs with `--offline` first. If Gradle still needs to download anything, I stop and ask.
- **Engine packages:** `ember.app` and `ember.core` (log), plus `render.internal` for the GL check in
  `ember-core`.

## Lifecycle/resource ownership
- The launchers create the `EmberGame` and hand it to libGDX, which then drives its lifecycle (F3-004).
- On desktop, `DesktopLogging.shutdown()` closes the dev log after the application exits.
- Android's `onPause` and `onResume` reach the game as suspend and resume. On resume after losing the GL context,
  libGDX restores managed objects (see "Non-goals").

## Error handling
- **A missing GL 3.x context:** `IllegalStateException` at boot, as above.
- **A crash in a desktop release run:** the crash log is written, then the previous handler runs, as in Ember2D.
- **Dev-log or crash-log write failures** are reported on stderr and do not stop the game, as in Ember2D.

## Performance considerations
- **No per-frame cost.**
- A 24-bit depth buffer costs a little memory bandwidth on phones. It avoids z-fighting over the top-down camera's
  depth range (near plane 0.1 m, far plane 1000 m, F3-004).
- F3-009 measures the frame time of the empty scene on desktop and on the API 23 emulator.

## Worked example
See "User-facing behaviour". The same code becomes the launchers of the F3-009 demo and of the `new-game` template.

## Acceptance criteria
1. Both modules build: `gradlew build`, including `:ember-android:assembleRelease` (the AAR) with R8 consumer
   rules.
2. Ember2D's `CrashLogTest` and `DesktopLoggingTest` pass in Ember3D, with Ember3D names.
3. `DesktopGraphics.configure` sets a GL 3.3 core-profile context and a back buffer with 24-bit depth and 8-bit
   stencil (checked on the configuration object).
4. `EmberAndroidLauncher.defaultConfiguration()` has `useGL30`, depth 24 and stencil 8, plus Ember2D's settings.
5. The merged manifest of `ember-android` requires OpenGL ES 3.0.
6. `GdxRenderer.create` throws the "needs OpenGL 3.3 / ES 3.0" error when `Gdx.gl30` is null and a GL context
   exists, and logs the GL version otherwise.
7. The module check and the architecture rules pass, and the module check knows `ember-desktop` and `ember-android`.

## Tests
- **Ported:** `CrashLogTest` and `DesktopLoggingTest` (3 each).
- **New:**
  - `DesktopGraphicsTest`: the GL emulation and version, and the buffer bits, read from the configuration object.
    The test reads libGDX's package-private fields with reflection.
  - `AndroidLauncherConfigTest`: a local JVM unit test in `ember-android`, for `defaultConfiguration()`.
  - `GdxRendererTest`: two more cases, for the missing-GL30 error and the version log line.
- **Build:** `gradlew build` (which includes `:ember-android:assembleRelease`) and `:ember-android:lint`.
- **Not run here:** a real window, the emulator and phones. These come with F3-009 (I3-090).

## Risks/open questions
1. **GL 3.3 core for both tiers on desktop.** ADR3-004 says desktop OpenGL 3.3+. Using the same GLSL generation
   (3.30 core, close to ES 3.00) for both tiers keeps one shader path, and the shader tests already target GL 3.3
   and ES 3.0 (`TEST_PLAN.md`). The cost: the low-poly tier cannot run on GL 2.1-only machines, which are very old.
   **Proposed: GL 3.3 core for both tiers.**
2. **The Android app wiring moves to I3-090.** That covers:
   - the keep-rule and component-schema Gradle tasks (F3-003's non-goal named I3-050 for them);
   - extracting natives per ABI;
   - the version code and signing.

   They can only be built and checked once an Android app exists, and the first is F3-009's demo. **Proposed:**
   I3-090 writes them as one shared script, `gradle/ember-android-app.gradle`, applied by demos and games, and
   I3-070's `new-game` template uses it. Ember2D copied this wiring into every demo. The alternative is to write the
   script now and leave it untested until I3-090.
3. **24-bit depth and 8-bit stencil by default** on both platforms. Stencil is for outlines and decals later
   (ADR3-010). **Proposed: yes.** Games can override `androidConfig()` or the window configuration.
4. **Failing at boot without a GL 3.x context,** instead of falling back. Every Phase 1 shader assumes 3.x.
   **Proposed: fail with the message.**

## Implementation notes (2026-12-03)
- **The GL check is split out.** `GdxRenderer.create` calls a package-private `checkOpenGl()` before it makes the
  sprite batch, so the check and the log line are tested without compiling a shader. The error message also gives the
  driver's version, vendor and renderer strings.
- **`ember-android` gets JUnit and AssertJ for its local unit tests** (`testImplementation`, the same versions as
  the Java modules). The root build's Java conventions do not apply to Android modules.
- **The root build applies only `android.library`** (`apply false`). The `android.application` plugin is in the
  catalog for I3-090 but not applied yet.
- **`HeadlessGdx.clear()` now also resets `Gdx.gl30`,** because the new renderer tests set it.
- **The `ember-android` module description** no longer mentions context loss, which is a non-goal here.
