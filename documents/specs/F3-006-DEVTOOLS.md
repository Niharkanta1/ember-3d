# F3-006 — Dev tools

- Status: Implemented (I3-060, 2026-12-03); approved by the developer 2026-12-03 with the proposed defaults
- Phase: 0
- Module / package: `ember-devtools` (`dev.ember3d.devtools`, `dev.ember3d.devtools.internal`)
- Depends on: F3-003 (component registry, prefab format with `Vector3` and Euler-degree rotations); F3-004
  (`EmberGame`, `EngineContext`, `Renderer.renderCallsLastFrame`); F3-005 (`DesktopGraphics`, the GL 3.3 core
  context); ADR3-003 amendment 1 (in-game editing grows in the dev tools); Ember2D F-018 "Dev tools (I-160)" and
  F-008 hot reload (the design being ported)
- Tasks: I3-060

## Goal
Bring Ember2D's in-game dev tools to Ember3D: Dear ImGui panels drawn over the running game in the same desktop
window, plus the file watcher behind hot reload. A developer can then look into a running 3D game (entities,
components, time, frame times, events, assets) and change values live from Phase 0 on. The 3D panels (render views,
gizmos, in-game editing) grow from here in later phases.

## Scope
Ported from Ember2D's `ember-devtools` and renamed to `dev.ember3d`. Behaviour stays the same except for the items
under "Changed for 3D" and "Left out":
- **`DevTools`** (public):
  - `wrap(game)` returns an `ApplicationListener` that runs the game and draws ImGui after each of its frames.
  - `watch(files)` adds the Assets panel's "Reload" requests to a file watcher.
- **`DirectoryWatcher`** (public): the hot-reload file watcher for `EngineConfig.assetWatcher`.
- **Internal:**
  - `DevToolsApp`: ImGui context, GLFW and GL3 backends, F1 toggle, `InputCapture`, event monitor.
  - `DevState` and `Panels`.
  - `FieldAccess`: reflection over public fields.
  - `PrefabJson`: "Copy as prefab JSON".
  - `EventLog` and `FrameStats`: ring buffers.
  - `ManualReloadWatcher`.
  - `Screenshots`: F12, and timed shots from system properties.
- **Panels** (from the main menu bar; their layout and open state are not saved):

  | Panel | Shows / does |
  |---|---|
  | Entities | the current world's entities (ID, name, tags, component names), with a text filter; selection |
  | Inspector | the selected entity's components and public fields, edited live; "Copy as prefab JSON" |
  | Time | pause, step one fixed tick, time scale 0–4, fixed tick, dropped steps, game time |
  | Frame | FPS, frame ms (graph of 240 frames, maximum), engine ms, entity count, render calls |
  | Debug draw | turns the F3 overlay on and off |
  | Events | the last 200 events: frame, type, text; filter, pause, clear |
  | Assets | manifest IDs with path and loaded state, "Reload" per loaded asset, hot-reload history and last error |

- **Ported tests:** `DirectoryWatcherTest`, `DevToolsLogicTest` and `PrefabJsonTest` (12 tests).
- **Build:**
  - `settings.gradle` includes `ember-devtools`, and the module check lists it as a platform module (it depends on
    `ember-core` only).
  - The catalog gains imgui-java 1.92.7.1 (binding, LWJGL3 backend, natives for Windows, Linux and macOS) and the
    LWJGL 3.4.1 BOM.
  - `ember-desktop` and `ember-devtools` both take the LWJGL 3.4.1 BOM, so dev and release runs use the same LWJGL.
    This is the pin F3-005 deferred to this task.

Changed for 3D:
- **Inspector widgets for the 3D field kinds of F3-003:**
  - `Vector3`: three drag fields, edited in place (also for final fields such as `Transform.position` and `scale`).
  - `Quaternion`: three drag fields in Euler degrees (yaw, pitch, roll, F3-001's convention). They are written back
    with `setEulerAngles`, in place.
  - `float[]`, `EntityRef` and string maps are shown read-only, as Ember2D shows arrays.
- **"Copy as prefab JSON"** writes `Vector3` as `[x, y, z]` and rotations as `[yaw, pitch, roll]` in degrees,
  rounded to 0.01°, which is F3-003's prefab format. Only `Transform.position` is left out as the spawn position;
  Ember3D's previous-frame fields are not public, so they never appear. String maps are written as JSON objects;
  Ember2D dropped them.
- **ImGui's GL3 backend starts with GLSL `#version 150`.** It runs in F3-005's GL 3.3 core context, where
  Ember2D's default (`#version 130` on Windows and Linux) is not guaranteed. Version 150 works on every 3.2+ core
  context, macOS included.
- **The Frame panel shows render calls** from `Renderer.renderCallsLastFrame()`. Ember2D left them out because its
  API had none. The count is 0 until Phase 1 draws the world.
- **The Debug draw panel** turns on the F3 overlay, which in Phase 0 is the frame panel only (F3-004). Its label says
  so; 3D debug lines arrive with Phase 1.
- **Missing pieces:** without the LWJGL3 backend (headless runs) the tools log a warning and stay off, as in Ember2D.
  Without a renderer, the Frame panel shows "no renderer".

Left out (they depend on Ember2D packages that Ember3D does not have yet):
- the Animation, Lighting, Post and Climate panels: they come back with their phases (animation in Phase 4, lighting
  and post-processing in Phase 1 and Phase 10);
- game and kit panels (Ember2D F-038's `DebugPanel`): `ember.debug` in Ember3D predates them. They come with the
  first kit or game that needs a panel, with their own spec.

## Non-goals
- 3D panels: render views, the camera, materials, lights, shadow maps. Phase 1 and later (`ROADMAP.md`, "Tools").
- Picking entities in the 3D view, gizmos and in-game editing (ADR3-003, amendment 1): Phase 1 onwards and the editor
  phase.
- The game's dev launcher and its `dev` source set, and `verifyReleaseClasspath`: these belong to the game's own
  desktop module. The first one arrives with F3-009 (I3-090); the `new-game` template follows in I3-070. Their shape
  is shown under "User-facing behaviour".
- As in Ember2D: docking, multiple viewports, saving the layout, high-DPI scaling other than 1.0, undo, and editing
  collections or nested objects.
- Android: the dev tools are desktop only and never part of an Android build.

## User-facing behaviour
- **The game's dev launcher** (in the game's desktop module, `src/dev/java`, run by `gradlew run`), as in Ember2D:
  ```java
  public static void main(String[] args) {
      DesktopLauncher.launch(args, config -> {
          String dir = System.getProperty("ember.assetsDir");
          if (dir != null && !dir.isBlank()) {
              config.assetsDir = dir;   // read and watch the source assets (hot reload)
              config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
          }
      }, DevTools::wrap);   // ImGui over the game; F1 shows and hides it
  }
  ```
  `DesktopLauncher.launch` is the game's own launcher with a config hook and a wrap hook. It still calls
  `DesktopGraphics.configure` (F3-005).
- **In the running game:**
  - The tools start hidden; F1 shows and hides them.
  - While ImGui wants the mouse or keyboard, the game's actions do not see those events.
  - F12 saves `shot-<time>.png` to `logs/`. `-Dember.screenshotDir` and `-Dember.screenshotAt=3,6.5` take shots
    without anyone at the screen. The shots never contain the panels.
  - A panel that throws is logged, and the game keeps running.
- **Release builds** never contain `ember-devtools` or imgui-java. The game's `verifyReleaseClasspath` checks this
  (I3-090).

## API sketch
```java
package dev.ember3d.devtools;

@PublicApi public final class DevTools {
    /** The game with the dev tools drawn after each of its frames, in the same window (LWJGL3 backend only). */
    public static ApplicationListener wrap(EmberGame game);
    /** A watcher that also delivers the Assets panel's "Reload" requests; set it as EngineConfig.assetWatcher. */
    public static AssetWatcher watch(AssetWatcher files);
}

@PublicApi public final class DirectoryWatcher implements AssetWatcher {   // ported unchanged
    public DirectoryWatcher(Path root);
    public DirectoryWatcher(Path root, long quietMillis);
    // poll(), close(): as Ember2D (WatchService on a daemon thread, changes delivered on the game thread)
}

// internal (ported; changes for 3D in brackets):
//   DevToolsApp            [GL3 backend init("#version 150")]
//   DevState, Panels       [Vector3 and Quaternion widgets; render calls; no Animation/Lighting/Post/Climate/game panels]
//   FieldAccess.Kind { INT, LONG, FLOAT, DOUBLE, BOOLEAN, STRING, ENUM, COLOR, VECTOR2, VECTOR3, QUATERNION,
//                      RECTANGLE, OTHER }
//   PrefabJson             [Vector3, Euler-degree rotations, string maps; only Transform.position left out]
//   EventLog, FrameStats, ManualReloadWatcher, Screenshots
```
**`ember-core` needs no changes.** Everything Ember2D added to the engine for its dev tools was carried over:
`SceneManager.currentWorld()`, `World.entities/components/tags`, `EventBus.monitor`, `Time.step()`, `Assets.ids()`
and `path()`, `AssetReloadFailed`, `InputCapture`.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** two calls in the game's dev launcher, `DevTools.watch` and `DevTools.wrap`. Everything else is a key
  (F1, F12) or a panel.
- **Names:** Ember2D's, unchanged.
- **Units and conventions:**
  - rotations in the inspector are Euler degrees in F3-001's order;
  - times in the Frame panel are milliseconds;
  - the time scale is a factor.
- **Per-frame calls:**
  - With the tools hidden, the only per-frame work is the frame-time record and the screenshot check.
  - With them shown, ImGui builds its frame. Dev builds only; no allocation rule applies (`CODING_GUIDELINES.md`
    exempts desktop-only modules).
- **Cost:**
  - Reflection over a component's fields is cached per class.
  - The Entities panel walks every entity each frame while it is open, as in Ember2D. That is fine for Phase 0
    scenes; it gets a clipper when a scene's entity count calls for it.
- **Internal state:** none is handed out. The inspector writes into the live components on purpose; that is what it
  is for.
- **Misuse:**
  - `wrap` on a non-LWJGL3 backend: a warning, and the game runs without the tools.
  - `watch` without `assetsDir`: `EngineConfig.validate` already reports it (F3-004).

## Data model
- **No new data files.** Nothing is saved: no `imgui.ini`, no panel state.
- **Clipboard:** "Copy as prefab JSON" writes F3-003's prefab format (`version` 1, `components`). It goes through
  libGDX's clipboard, because the ImGui binding has no clipboard setter.
- **Folders:** screenshots go to `logs/` under the working directory unless `ember.screenshotDir` says otherwise.

## Dependencies
- **imgui-java 1.92.7.1:** `imgui-java-binding` and `imgui-java-lwjgl3`, plus natives for Windows, Linux and
  macOS. Only in `ember-devtools`, which only a game's `dev` source set uses.
- **The LWJGL 3.4.1 BOM**, which imgui-java needs. It goes in `ember-desktop` and `ember-devtools`.
- Both are in the dependency register ("carried over in the plan (I3-060)") and are Ember2D's pins. This approval
  moves their status to "in use".
- **Downloads:** none expected. imgui-java 1.92.7.1 (all three natives) and LWJGL 3.4.1 (core, GLFW, OpenGL, OpenAL,
  jemalloc, stb, the BOM) are in the local Gradle cache from Ember2D. The build runs with `--offline` first; if Gradle
  still needs to download anything, I stop and ask.
- **Engine packages used:** `ember.app`, `ember.assets`, `ember.core`, `ember.data`, `ember.debug`, `ember.ecs`,
  `ember.event`, `ember.input`, `ember.render` (render calls).

## Lifecycle/resource ownership
- **`DevToolsApp` owns the ImGui context and both backends.**
  - It creates them after the game's `create()`.
  - It draws after each `game.render()`.
  - On `dispose()` it shuts them down before disposing of the game.
- **Event subscriptions** (monitor, `AssetReloaded`, `AssetReloadFailed`) are cancelled on dispose.
- **`DirectoryWatcher` owns its watch thread.** `EmberGame` runs hot reload only in dev mode and then closes the watcher on dispose (F3-004, as in
  Ember2D).
- **Android context loss** does not apply, since the dev tools are desktop only.

## Error handling
- **No LWJGL3 graphics** (headless, or Android by mistake): log a warning; the game runs without the tools.
- **A panel throws:** the error is logged, that frame's ImGui draw data is still rendered, and the game keeps
  running.
- **The inspector gets bad input:**
  - text that is not a `long` is ignored and the field shows its value again;
  - "null" sets a String field to null.
- **Hot reload rejects a file:** the Assets panel shows the time, ID, path and the problem (`AssetReloadFailed`).
- **A screenshot fails** (folder not writable): it is logged, and the game keeps running.

## Performance considerations
- **Hidden tools cost nothing measurable:** one ring-buffer write and a key check per frame.
- **Shown tools** cost ImGui's frame plus the open panels' walks over entities and components. That is fine for dev
  builds and Phase 0 scenes. F3-009 measures the empty scene with the tools hidden, which is the case that matters.
- **ImGui's GL3 backend saves and restores the GL state it changes,** so the game's next frame is unaffected. The
  manual check confirms this on the GL 3.3 core context.

## Worked example
A developer runs the F3-009 demo with `gradlew run` and presses F1:
1. In Entities, they select "player".
2. In the Inspector, they drag `Transform.rotation` yaw from 0 to 90. The player turns to face +X at once.
3. They change `PlayerControl.speed`, and the movement changes at once.
4. In Time they pause, press "Step one tick" three times, and check that the fixed tick went up by three.
5. They save `prefabs/player.json` in their editor. The Assets panel lists the reload, and the next spawned player
   uses it.
6. "Copy as prefab JSON" gives:
   ```json
   { "version": 1, "components": { "Transform": { "rotation": [90, 0, 0] }, "PlayerControl": { "speed": 6.5 } } }
   ```

## Acceptance criteria
1. `ember-devtools` builds, and `gradlew build --offline` passes with the module check and the architecture rules
   knowing it.
2. The 12 ported tests pass with Ember3D names.
3. `FieldAccess` reads and writes `Vector3` and `Quaternion` fields in place (final fields included), with
   `Quaternion` going through Euler degrees within 0.01°. `float[]`, `EntityRef` and map fields come out read-only.
4. `PrefabJson` writes `Vector3`, Euler-degree rotations and string maps. Its output loads back through
   `PrefabLibrary` into equal components, rotations within 0.01°, and `Transform.position` is left out.
5. The desktop runtime classpath resolves LWJGL 3.4.1 for both `ember-desktop` and `ember-devtools`.
6. Neither `ember-core`'s nor `ember-android`'s classpath contains imgui-java. The Android build and lint stay green.
7. **Manual check by the developer in a real window** (I cannot drive a plain `java.exe` window, as in Ember2D):
   - F1 toggles the tools;
   - typing in a panel does not reach the game;
   - editing a `Transform` changes the entity at once;
   - stepping while paused advances one fixed tick;
   - the GL 3.3 core context shows the panels without GL errors in the log.

   See "Risks", item 3 for when this check happens.

## Tests
- **Ported:** `DirectoryWatcherTest`, `DevToolsLogicTest` (`FieldAccess`, `EventLog`, `FrameStats`,
  `ManualReloadWatcher`), `PrefabJsonTest`.
- **New:**
  - `FieldAccess3dTest`: `Vector3` and `Quaternion` kinds, in place and final; the Euler round trip; the read-only
    kinds.
  - Two or three `PrefabJsonTest` cases: 3D values, string maps, and the reload round trip through `PrefabLibrary`
    with F3-003's `Transform`.
- **Build:** `gradlew build --offline` (includes Android build and lint), plus `dependencyInsight` for LWJGL on the
  desktop runtime classpath.
- **Not automated:** ImGui rendering and input (the manual check above).

## Risks/open questions
1. **LWJGL 3.4.1 for every desktop build.** imgui-java needs it. Pinning `ember-desktop` too means dev and release
   runs use the same LWJGL, as in Ember2D (which checked `3.3.3 -> 3.4.1` on the release classpath). The cost is that
   release builds run a newer LWJGL than libGDX 1.14.2 was built against; Ember2D has shipped it that way.
   **Proposed: pin both modules.**
2. **ImGui's GL3 backend on a GL 3.3 core context.** Ember2D ran ImGui on a GL 2.0 compatibility context, so this
   combination is new. The backend creates its own vertex array, and saves and restores the state it touches. libGDX's
   GL30 path binds its own vertex arrays per mesh. I expect no conflict, but only a real window shows it.
   **Proposed: `#version 150`, plus the manual check in item 3.**
3. **When the manual check happens.** There is no game module until F3-009 (I3-090). The options:
   - (a) A small `DevToolsSmoke` launcher in `ember-devtools`' test sources, started with
     `gradlew :ember-devtools:runSmoke`. It opens a 1280×720 GL 3.3 window with an empty scene of a few named
     entities with `Transform`s, so the developer checks it now, and a GL 3.3 + ImGui problem shows up before
     I3-090. It is test code only and never in a jar.
   - (b) Wait for the F3-009 demo's dev launcher, as Ember2D checked through its demo.

   **Proposed: (a).**
4. **Euler editing of rotations** has the usual gimbal problem. At pitch ±90°, yaw and roll describe the same turn, so
   dragging one can jump the other. This is acceptable for an inspector. Gizmos (later phases) edit rotations
   directly.
5. **Game and kit panels (F-038) are left out.** Kits arrive in I3-080 (`kit-gameplay`). If its ported code expects
   to register a debug panel, the `DebugPanel` interface comes into `ember.debug` with that task's spec. **Proposed:
   decide in F3-008.**

## Implementation notes (2026-12-03)
- **`PrefabJsonTest` is adapted, not copied.** Ember2D's version used the 2D sprite, collider and text components.
  The two ported cases now use a local `Mover` test component with one field of each kind, plus F3-003's
  `Transform`. Two new cases cover rotations and string maps, for 4 in all.
- **The renderer is read once.** `DevState` reads `context.renderer()` when the tools attach and keeps null when
  there is none; the Frame panel then shows "no renderer".
- **The smoke check (risk 3, option a):**
  - Files: `ember-devtools/src/test/java/.../smoke/DevToolsSmoke.java` and the assets folder
    `ember-devtools/src/smoke/assets` (a manifest and `prefabs/spinner.json`).
  - It sets the same GL settings as `DesktopGraphics.configure`, because `ember-devtools` may not depend on
    `ember-desktop`.
  - Its test runtime adds libGDX's desktop natives and the gamepad backend, which a game gets from `ember-desktop`.
- **Run so far:** I opened the smoke window for about 25 seconds and then closed it. The log shows:
  - an OpenGL 3.3.0 core context;
  - the renderer's GL check passing;
  - the prefabs spawning and hot reload watching the folder;
  - "Dev tools ready (ImGui 1.92.7)", with no errors.

  The panels themselves (F1) and the input checks in acceptance criterion 7 are still for the developer.
