# F3-007 — Build tools

- Status: Implemented: `android-api-check` and `asset-tools` (I3-070, 2026-12-03), `new-game` (I3-095, 2026-12-03).
  Approved by the developer 2026-12-03 with the proposed defaults; the `new-game` detail and its two questions
  approved 2026-12-03 as proposed.
- Phase: 0
- Module / package: `tools/android-api-check`, `tools/asset-tools` (`dev.ember3d.tools.assets`), `tools/new-game`
  (`dev.ember3d.tools.newgame`)
- Depends on: F3-003 (prefab format, no Tiled type generator); F3-004 (`EngineConfig`, `Scene`); F3-005 (launchers,
  Android SDK levels, desugaring); F3-009 (the empty-scene demo, whose launchers the `blank` template copies, see
  "Risks", item 1); ADR3-001 (glTF models, HDR environments); ADR3-004 (minSdk 23); ADR3-007 (genre templates come
  with the games and demos); Ember2D I-016, F-027 and F-028 (the designs being ported)
- Tasks: I3-070 (`android-api-check` and `asset-tools`); I3-095 (`new-game`, after F3-009; "Risks", item 1)

## Goal
Bring Ember2D's three build tools to Ember3D:
- **`android-api-check`:** fails the build when shared engine, kit or game code calls a Java API that Android
  API 23 does not have.
- **`asset-tools`:** keeps a game's `manifest.json` in step with its assets folder. It learns the 3D file types:
  glTF models and HDR environments.
- **`new-game`:** creates a new game project (core, desktop, Android) from a template.

## Scope

### `tools/android-api-check` (ported)
- **What it does:** a build-only Android library module. It compiles the main sources of the shared modules as
  Android code (minSdk 23, with desugaring), so Android Lint's `NewApi` check runs over them. A call such as
  `String.lines()` or `Class.isRecord()` fails the build.
- **Sources checked:**
  - `ember-core/src/main/java`;
  - every `kits/*/src/main/java` (none yet; `kit-gameplay` arrives in I3-080);
  - every `demos/*/core/src/main/java` (none yet; the first arrives in I3-090).

  The folders are found when the build runs, so new kits and demos are checked without a change here. Desktop-only
  modules (`ember-desktop`, `ember-devtools`, the tools) are not included.
- **Dependencies:** the ones `ember-core` compiles against (libGDX core, FreeType, gdx-controllers core) plus
  desugaring. Ember2D's gdx-ai, blade-ink and Box2D come back only when a module that uses them does.
- **Build:** `check` runs it, as part of `gradlew build`. The module check lists it with no project dependencies.

### `tools/asset-tools` (ported, with 3D types)
- **`gradlew assetManifest -Pgame=<demo folder> [-Pprune=true]`:** adds every new file in
  `demos/<game>/core/assets` to its `manifest.json`, with a type, ID and group from the folder conventions.
  - Existing entries stay as they are.
  - Entries whose file is missing are reported, and removed with `prune`.
  - A broken manifest is never overwritten.
  - Files that another asset loads (a font's pages, an atlas's images, a skin's atlas, a Tiled map's tilesets) are
    not added on their own.
- **The type rules carry over unchanged** for every type `ember.assets` loads today: texture, atlas, font,
  FreeType, sound, music, JSON, prefab, string tables, skin, map, particle, clips, ASM, shader, material.
- **New for 3D:**
  - **glTF models:** `.gltf` and `.glb` files under `models/` (or anywhere) are recognised, and their ID is
    `model.<path>`.
    - The buffers (`.bin`) and images that a `.gltf` file names in its `buffers[].uri` and `images[].uri` count as
      loaded by the model. They are not added as textures of their own.
    - `.glb` files embed theirs.
  - **HDR environments:** `.hdr` files are recognised, and their ID is `env.<path>`.
  - **Until Phase 1 they are not added** (see "Risks", item 2). `ember.assets` rejects unknown types, so a manifest
    entry of type `model` would stop a Phase 0 game at boot. Instead the tool lists the files as
    `waiting for Phase 1 (model)` or `(environment)`. The Phase 1 model and environment specs switch them on by
    adding the types to the tool's table; the type names `model` and `environment` are reserved for them.
    **Since I3-100 (F3-010, 2026-12-04):** `.gltf` and `.glb` files get `model` entries with the ID `model.<name>`;
    only HDR environments still wait.
  - Blender sources (`.blend`, `.blend1`) are ignored, like Aseprite files are.
- **Not ported:** `ClipsTool` (`makeClips`), which builds 2D sprite clip sets from strips or Aseprite exports.
  Animation clips for 3D come from glTF files (Phase 4).

### `tools/new-game` (ported; implemented in I3-095, see "`new-game` in detail")
- **`gradlew newGame -PgameName=my-game -PgamePackage=com.example.mygame [-PgameTitle="My Game"] [-Ptemplate=blank]`:**
  - copies a template into `games/<name>` (ADR3-007; Q1 below) with `core`, `desktop` and `android` modules;
  - renames its package, classes, titles and module names;
  - adds the three modules to `settings.gradle`.
- **The option rules carry over:**
  - names are lower-case words joined by `-`, at most 40 characters;
  - the package needs two or more valid, non-keyword parts and may not lie inside `dev.ember3d`, except
    `dev.ember3d.demo.*` and, since F3-044 (the developer, 2026-12-15), `dev.ember3d.games.*` for the
    repository's own games;
  - titles are at most 60 characters, with no quotes or markup characters;
  - every problem is listed;
  - nothing is written when the game or its settings entry already exists.
- **Templates:** only `blank` (ADR3-007: genre templates arrive with the games and demos that define them).
  - **`blank`'s core**, new for 3D:
    - `<Game>` (the engine configuration);
    - `<Game>Components` (registers the game's components; none yet);
    - `MainScene`;
    - `ArchitectureTest`;
    - the assets `manifest.json`, `input.json` and `ART-CREDITS.txt`.

    `MainScene` sets a clear colour and points the camera at the origin. It shows the title and a hint
    ("Esc/Back to quit"; no version, Q2 below) as a UI label, and quits on the `quit` action. A 3D object comes with the
    Phase 1 template update.
  - **`blank`'s launchers** are copied from the F3-009 demo with renames, as Ember2D copied its shooter demo's:
    - the desktop launcher with `DesktopGraphics.configure`;
    - the dev launcher with `DevTools.wrap` and hot reload in the `dev` source set;
    - `verifyReleaseClasspath`;
    - the Android launcher, manifest, resources and R8 rules, and the shared Android app script from F3-009.
- **Dropped from Ember2D's template:** the `tiledTypes` task (F3-003 left out the Tiled type generator), the
  sprite and text rendering, and the pixel font.

## Non-goals
- **Genre templates:** they come with the demos and games that define them (ADR3-007).
- **A 3D clip tool:** Phase 4, if glTF clips need one.
- **A Blender export tool:** the Blender add-on (ADR3-003, amendment 1) has its own spec.
- **Packaging (Construo):** it is part of the game's desktop module, so it arrives with F3-009.

## User-facing behaviour
`demo-empty` stands for the F3-009 demo; its spec chooses the real folder name.
```
./gradlew assetManifest -Pgame=demo-empty
  added: tex.crate (gfx/crate.png, texture)
  waiting for Phase 1 (model): models/crate.glb
  manifest.json: 1 entry added
./gradlew build             # includes :tools:android-api-check:lint
./gradlew newGame -PgameName=forest-run -PgamePackage=com.example.forestrun
  created games/forest-run (core, desktop, android); run it with:
  ./gradlew :games:forest-run:desktop:run
  ./gradlew :games:forest-run:android:installDebug
```
When the API check finds a call that Android 23 does not have, lint reports the file, the line and the method. It
also says the call needs API level N.

## API sketch
The tools are programs, not engine API. Their entry points are ported with renames:
```java
package dev.ember3d.tools.assets;
public final class AssetTools { public static void main(String[] args); }        // "manifest" command only
public final class ManifestTool {
    public record Result(List<String> added, List<String> missing, List<String> removed, List<String> waiting,
                         boolean written) {}                                       // + waiting (3D types)
    public static Result update(Path assetsDir, boolean prune) throws IOException;
    static Map<String, Object> entryFor(Path assetsDir, String path);             // null: ignored or waiting
    static Set<String> loadedByOthers(Path assetsDir, List<String> files);        // + glTF buffers and images
}

package dev.ember3d.tools.newgame;
public final class NewGame {
    public static final List<String> TEMPLATES = List.of("blank");
    public record Options(String name, String pkg, String title, String template) { ... }   // unchanged rules
    public static List<Path> generate(Path repo, Path target, Options options) throws IOException, GeneratorException;
    public static void main(String[] args);
}
```
- **Gradle tasks:** `assetManifest` and `newGame`, in the group `ember3d`.
- **`android-api-check`** has no code; it is a build script.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one Gradle command per tool, with the options that Ember2D's guide already documents.
- **Names:** Ember2D's, with `ember2d` replaced by `ember3d`. The new ID prefixes are `model.` and `env.`, next to
  `tex.` and `sfx.`.
- **Misuse:**
  - a missing `-Pgame` or `-PgameName` names the option to add;
  - the generator lists every invalid option before writing anything;
  - the manifest tool refuses to touch a manifest it cannot parse.
- **Cost:** build-time only. The API check adds an Android lint run, about 10–20 s, to `gradlew build`.

## Data model
- **`manifest.json`:** F3-004's format, unchanged. The tool writes the same entry fields as Ember2D: `id`, `path`,
  `type`, `group`, and `font` for FreeType.
- **glTF references:** the tool reads `buffers[].uri` and `images[].uri` from `.gltf` JSON. `data:` URIs are
  ignored, and relative paths are resolved against the model's folder.
- **Templates:** `.tmpl` text files with `@NAME@`, `@PACKAGE@`, `@TITLE@`, `@GAME@` and `@COMPONENTS@`, as in
  Ember2D.

## Dependencies
- **No new libraries.**
  - `asset-tools` and `new-game` use libGDX core (JSON only) and the JDK.
  - `android-api-check` uses the Android Gradle plugin, libGDX core, FreeType, gdx-controllers core and desugaring.
  - All of them are in the register and in use.
- **Downloads:** none expected. The build runs `--offline` first, and I stop and ask if Gradle needs anything.

## Lifecycle/resource ownership
Not applicable: these are command-line programs and a lint-only module. The generator writes only inside
`demos/<name>` and adds lines to `settings.gradle`.

## Error handling
- **Manifest tool:**
  - an unreadable manifest is an error, and nothing is written;
  - a taken ID gets `_2`, `_3`, … and a warning;
  - a `.gltf` file that is not valid JSON is reported, and its neighbours are treated as ordinary files.
- **Generator:**
  - invalid options, an existing folder or an existing settings entry stop it before anything is written;
  - an I/O error part-way stops the run. The files already written stay for the developer to delete; there is no
    rollback, as in Ember2D.
- **API check:** a `NewApi` finding is a lint error that fails `check`, with lint's report path in the message.

## Performance considerations
- **Build-time only.** The API check is the one cost every build pays.
- The check can be skipped with Gradle's `-x :tools:android-api-check:lint` for quick local runs.

## Worked example
1. A developer drops `crate.glb`, `crate_albedo.png` and `sky.hdr` into `demos/demo-empty/core/assets/` and runs
   `assetManifest`.
2. `crate_albedo.png` is added as `tex.crate_albedo`, since a `.glb` names no outside files. `crate.glb` and
   `sky.hdr` are listed as waiting for Phase 1.
3. In Phase 1 the same run adds `model.crate` and `env.sky`.
4. If the texture had been referenced by a `crate.gltf` instead, it would not be added on its own.

## Acceptance criteria
1. `gradlew build --offline` runs `:tools:android-api-check:lint`. It passes on today's `ember-core`, and it fails
   on a deliberate `String.lines()` call. I add that call in a scratch run and remove it again.
2. The API check picks up a new `kits/*` or `demos/*/core` folder without a change to its build script.
3. Ember2D's manifest-tool tests pass with Ember3D names: new files, existing entries, taken IDs and a broken
   manifest.
4. The new manifest-tool cases pass: `.gltf` and `.glb` files and their referenced buffers and images, `.hdr`
   files, `.blend` files ignored, and the "waiting" list.
5. (`new-game`, when it is implemented) Ember2D's option and safety tests pass. A generated `blank` game builds,
   passes its own architecture test, and `gradlew :games:<name>:desktop:run` starts it to the clear colour and the
   hint label.
6. The module check knows the tool modules.

## Tests
- **`AssetToolsTest`, ported:** the 4 manifest cases.
  - Ember2D's 2 cases that rebuilt its demos' manifests are left out, because Ember3D has no demos yet. The F3-009
    demo gets one such case.
  - The 5 clip cases are left out with `ClipsTool`.
- **`AssetToolsTest`, new:**
  - glTF references, including `data:` URIs and `../` paths;
  - `.glb`, `.hdr` and `.blend`;
  - the waiting list;
  - a broken `.gltf`.
- **`NewGameTest`** (with `new-game`):
  - the option and safety cases, ported;
  - the `blank` template generated into a temporary folder: the expected files exist, the renames are applied, and
    no `dev.ember3d.demo` names are left.
- **Build:** `gradlew build --offline` (includes Android build and lint), plus the scratch `String.lines()` run for
  criterion 1.

## Risks/open questions
1. **When `new-game` is built.** Its `blank` template takes its launchers from a real demo, so that the template
   never drifts from working code. Ember3D's first demo comes with F3-009 (I3-090), and so does the shared Android
   app script (F3-005, "Risks", item 2). The options:
   - (a) Do `android-api-check` and `asset-tools` now in I3-070, and `new-game` as a new task I3-095 right after
     I3-090. It still lands in Phase 0, before the guide chapter, which can then start with `newGame`.
   - (b) Do all three now, with `blank` carrying its own launcher templates and the Android app script written here
     instead of in I3-090. That duplicates the F3-009 launchers and can drift from them.

   **Proposed: (a).** `IMPLEMENTATION_PLAN.md` gains I3-095 when this spec is approved.
2. **glTF and HDR entries before the engine loads them.** `ember.assets` rejects unknown types, so the tool reports
   these files instead of adding them until Phase 1. The alternative is adding them now, which would break a Phase 0
   game whose folder holds a model.
   **Proposed: report now, add in Phase 1. The type names `model` and `environment` are reserved here; the Phase 1
   specs may rename them, and the tool follows.**
3. **2D asset types still in the manifest tool** (map, clips, ASM, particle). They stay because `ember.assets` still
   loads them; the tool's table follows the engine's. When a later phase removes a type from the engine, its tool rule
   goes with it.
4. **The API check slows every build** by an Android lint run. Ember2D accepted this. It is the only guard against
   Java APIs that Android 23 lacks until the emulator runs (F3-009).

## Implementation notes (2026-12-03, I3-070)
- **The API check also scans `games/*/core/src/main/java`.** `PROJECT_STRUCTURE.md` plans a `games/` folder (the first
  game from Phase 2), and the goal covers game code. The scope list named only kits and demos.
- **The API check's `check` explicitly depends on `lint`,** so `gradlew build` always runs it.
- **The scratch run (criterion 1, which also checks criterion 2):**
  - I wrote `String.lines()` calls into `kits/zz-scratch` and `demos/zz-scratch/core`.
  - `:tools:android-api-check:lint` failed with "Lint found 2 errors" (`Call requires API level 33 (current min is
    23): java.lang.String#lines [NewApi]`).
  - I then deleted both folders, and the check passed again.
- **Broken `.gltf` warnings** go to standard output, like the taken-ID warning. The `Result` record has no problems
  list.
- **A `.glb` model's neighbouring images** are added as textures with the folder's prefix (`model.<name>` for
  `models/`), because a `.glb` names no outside files.

## `new-game` in detail (I3-095; approved 2026-12-03)
This expands "`tools/new-game`" above to template depth, now that F3-009's demo exists. Items marked **(Q1)** and
**(Q2)** follow the two questions at the end of this section, both decided as proposed.

### Module and task
- `tools/new-game` (`dev.ember3d.tools.newgame`), plain `java`, no project dependencies (the module check's
  `:tools:[^:]+` rule already covers it). `settings.gradle` gains `include 'tools:new-game'`.
- Task `newGame` (group `ember3d`), a `JavaExec` with `workingDir = rootDir`, as in Ember2D. The test task gets
  `ember.repo` and the templates folder as an input.

### What one run writes
For `-PgameName=forest-run -PgamePackage=com.example.forestrun` (title defaults to "Forest Run"; config class
`ForestRunGame`, components class `ForestRunComponents`), into `<root>/<name>` where `<root>` is `games` **(Q1)**:
```
core/build.gradle                                    from templates/blank/core (.tmpl)
core/assets/manifest.json, input.json, ART-CREDITS.txt
core/src/main/java/com/example/forestrun/ForestRunGame.java, ForestRunComponents.java, MainScene.java
core/src/test/java/com/example/forestrun/ArchitectureTest.java
desktop/**                                           copied from demos/demo-empty/desktop with renames
android/**                                           copied from demos/demo-empty/android with renames
settings.gradle                                      + a comment line and three include lines
```
Skipped when copying: dot files, `build`, `bin`, `logs`, `*.iml` (Ember2D's list; `demo-empty/desktop/logs` exists).

### Renaming rules for the launchers (applied in this order, text then paths)
| From (in `demo-empty`) | To |
|---|---|
| `dev.ember3d.demo.empty` (also gives `.android`, `.desktop`) | the package |
| `EmptyDemo` | `<Pascal>Game` |
| `DemoComponents` | `<Pascal>Components` |
| `Ember3D Empty Scene` (window title, log line, jar title) | the title |
| `Empty Scene` (`app_name`, the Android name, without "Ember3D" since 2026-12-18) | the title |
| `Empty 3D scene demo (F3-009)` (build descriptions) | the title |
| `the empty 3D scene demo` (Javadoc) | `the game` |
| `demos/demo-empty` | `<root>/<name>` **(Q1)** |
| `demo-empty` (module paths, log name) | the name |
| path `dev/ember3d/demo/empty` | the package as a path |

Text rules apply to `java`, `gradle`, `xml`, `pro`, `txt`, `md`, `properties` files; other files are copied as they
are (there are none today). Leftover `F3-009` references in comments are allowed; no `demo-empty`, `EmptyDemo`,
`DemoComponents` or `dev.ember3d.demo` may remain (tested).

### The `blank` core templates (new for 3D)
- **`_Game_.java.tmpl`** — the same shape as `EmptyDemo`, so the copied launchers compile against it:
  `public static final String NAME = "@NAME@"` and `public static EngineConfig config(boolean devMode)`, setting
  `devMode`, a background colour, `debugOverlayVisibleAtStart = devMode`, `firstScene = MainScene::new`,
  `inputBindings = "input"`, `saveFolder = NAME` and `components = new @COMPONENTS@()`. No `config(devMode,
  version)` overload **(Q2)**.
- **`_Components_.java.tmpl`** — Ember2D's, with `dev.ember3d` imports and `KitGameplay`-style registration shown as
  a comment.
- **`MainScene.java.tmpl`** — in `enter`, aims the world camera at the origin from (0, 6, 12) with Y up, and puts
  one bottom-aligned label in `ui()` with the default skin (libGDX's built-in font; `Ui` owns and disposes it):
  `"@TITLE@ - Esc to quit"`, or `Back to quit` on Android **(Q2)**. In `update`, `input.justPressed("quit")`
  calls `Gdx.app.exit()`. No allocation per frame. No 3D object until the Phase 1 template update.
- **`ArchitectureTest.java.tmpl`** — `demo-empty`'s, with `@PACKAGE@`.
- **`build.gradle.tmpl`** — `api project(':ember-core')`, `testImplementation testFixtures(project(':ember-core'))`,
  and `// api project(':kits:kit-gameplay')` as a comment. No `tiledTypes` task.
- **Assets:** `manifest.json` with the one `input` JSON entry; Ember2D's `input.json` (`gameplay`: `quit`; `ui`:
  back, confirm, nav); `ART-CREDITS.txt` without the font line (no font is shipped).

### API sketch
```java
package dev.ember3d.tools.newgame;

public final class NewGame {
    public static final List<String> TEMPLATES = List.of("blank");
    static final String BLANK_LAUNCHERS = "demo-empty";              // the demo the launchers are copied from

    public record Options(String name, String pkg, String title, String template) {
        public static Options of(String name, String pkg, String title, String template);   // defaults
        public List<String> problems();          // every broken rule; dev.ember3d.* refused except dev.ember3d.demo.*,
                                                 // and dev.ember3d.demo.empty (the template's own) refused
        public String pascalName();              // forest-run -> ForestRun
        public String className();               // ForestRunGame; space-game -> SpaceGame
        public String componentsClassName();     // ForestRunComponents
    }
    public static final class GeneratorException extends Exception { public List<String> problems(); }

    /** Writes into target/<root>/<name> and target/settings.gradle; reads templates and demo-empty from repo. */
    public static List<Path> generate(Path repo, Path target, Options options) throws IOException, GeneratorException;
    public static void main(String[] args);      // --name= --package= --title= --template=
}
```
Removed from Ember2D's class: the four demo templates, `DEMO_CLASSES`, the Ink handling and the font copy.

### Errors
Unchanged from "Error handling" above: all option problems, an existing game folder, an existing settings entry and
a missing `demo-empty` folder are collected and refused before anything is written; exit code 1 for refusals, 2 for
I/O errors.

### Tests (`NewGameTest`)
- Ported option cases: defaults from the name, `…Game` not doubled, bad names, bad packages, `dev.ember3d.demo.*`
  allowed but `dev.ember3d.demo.empty` refused, titles that break files, unknown template with every problem listed.
- Ported safety cases: existing game refused with nothing written, existing settings entry refused, invalid options
  refused before writing, build/IDE/log folders skipped.
- New: `blank` generated from the real repo into a temp folder — the expected files exist, the classes and folders
  are renamed, `settings.gradle` has the three includes, and no `demo-empty`, `EmptyDemo`, `DemoComponents` or
  `dev.ember3d.demo` text is left in any generated file.
- Left out: Ember2D's demo-template and Ink cases (no such templates).

### Acceptance check (criterion 5), run by hand
1. `gradlew newGame -PgameName=zz-scratch-game -PgamePackage=com.example.scratch --offline` in the real repo.
2. `gradlew build --offline` passes with it (module check, API check, its `ArchitectureTest`, Android build and
   `verifyReleaseClasspath`).
3. `gradlew :<root>:zz-scratch-game:desktop:run` opens the window with the clear colour and the label; I read the
   log, and Esc quits.
4. I delete the folder and its settings lines, and `gradlew build --offline` passes again.

### Questions (decided 2026-12-03)
- **Q1. Where a new game goes.** The approved text above says `demos/<name>`, as in Ember2D. ADR3-007 and
  `PROJECT_STRUCTURE.md` say games live in `games/<name>` and demos are feature demos.
  - (a) `demos/<name>`: as approved; `assetManifest -Pgame=` and the module check work unchanged.
  - (b) `games/<name>`: matches ADR3-007, and the guide chapter teaches the final layout. Costs three module-check
    lines (`:games:([^:]+):core|desktop|android`, same rules as demos), `assetManifest` also looking in `games/`, and
    `PROJECT_STRUCTURE.md`. The API check already scans `games/*/core`.

  **Decided: (b),** as proposed.
- **Q2. The version in the hint.** The approved text says "Esc/Back to quit, v<version>". `demo-empty`'s launchers
  call `config(devMode)` and never pass a version to the core (the desktop puts it in the window title; Android has
  none). Showing it needs a `config(devMode, version)` overload in `EmptyDemo` and both its launchers, and an Android
  version source. **Decided: drop the version from the hint,** as proposed; the desktop window title already shows it.

## Implementation notes (2026-12-03, I3-095)
- **What was built:** `tools/new-game` with `NewGame`, the `blank` core templates and `NewGameTest` (31 tests). The
  launchers are copied from `demos/demo-empty` with the renaming table above. `settings.gradle` includes the tool.
- **`games/` wiring (Q1):** the module check gained `:games:([^:]+):core|desktop|android` with the same rules as
  demos. `assetManifest -Pgame=<name>` looks in `games/<name>` first, then `demos/<name>`, and fails with both paths
  when neither exists.
- **Renames beyond the table:** `Starts the demo.` and `the demo's` / `The demo's` become the game's wording, so no
  generated file contains the word "demo". A test checks this.
- **`main` prints** the folder and the three run commands with `:games:<name>`. Refusals exit with code 1 and list
  every problem; a second `newGame` run for the same name printed both "already exists" and "already includes".
- **The hand check (criterion 5):**
  - `newGame -PgameName=zz-scratch-game -PgamePackage=com.example.scratch` wrote 18 files and the settings lines.
  - `gradlew build --offline` passed with it: 20 projects in the module check, the game's 6 architecture tests,
    `verifyReleaseClasspath`, the keep-rule task, Android lint, and debug and release APKs.
  - `:games:zz-scratch-game:desktop:run` logged OpenGL 3.3.0 core and `Entered MainScene`. A capture of the window
    showed the clear colour, the debug overlay and the label "Zz Scratch Game - Esc to quit".
  - After Esc was sent to the window, the log showed `Exited MainScene`, `Shut down` and `Exited` 2.4 s after the
    window gained focus. Closing the window would log the same lines, so this supports, but does not prove, that
    Esc quits.
  - The folder and settings lines were then removed, and `gradlew build --offline` passed again (555 tests).
- **PowerShell needs the `-P` options quoted** (`"-PgamePackage=com.example.mygame"`); unquoted, Gradle reads
  `.example.mygame` as a task name. The guide chapter should say so.
- **Not checked:** a generated game on the Android emulator (it builds and lints; F3-009 ran the same launchers on
  API 23).
