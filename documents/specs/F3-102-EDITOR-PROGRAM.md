# F3-102 — The editor program and projects

- Status: Draft
- Phase: 7
- Module / package: new `ember-editor` (`dev.ember3d.editor`), `ember-core` (`ember.app`), Gradle
- Depends on: ADR3-014, spike S3-12, F3-055 to F3-059
- Tasks: I3-1100
- Requirements: ED-001, 002, 009, 010, 011

## Goal
One desktop program opens any game or demo of the repository, shows it, takes over its changed code, and survives its
errors.

## Scope
- **The module `ember-editor`:** desktop only, may use every engine module and kit; nothing depends on it. Started with
  `gradlew editor`, or `gradlew editor -Pgame=demo-physics` to open a project at once.
- **`GameProject`** in `ember.app`: what a game tells the editor, implemented once in the game's core. It takes the
  place of `EditorOptions` and of the two forms of `config` methods. `tools/new-game` writes one.
- **`project.json`** in the game's folder: name, core module, setup class.
- **Gradle task `editorProject`** for every game core: compiles it and writes `build/editor/classpath.json`, the folders
  and libraries that the editor does not have itself. The editor runs it through the Gradle wrapper and shows its
  output.
- **Loading** as in S3-12: a class loader over those folders, engine first; `Gdx.graphics`, `Gdx.input` and `Gdx.app` of
  the game's own while its code runs, events included. `Gdx.app.exit()` ends playing, not the editor.
- **Reload** (Ctrl + R): build, close, open again with the same files, view and undo steps. If the build fails, the old
  code stays.
- **Start page:** projects found under `games/` and `demos/`, the last opened first.
- **Moving the code:** Phase 4b's editor moves from `ember-devtools` to `ember-editor`. F2 in games stays until I3-1160.

## Non-goals
Projects outside the repository, two projects at once, building Android from the editor. ED-011 (new project from the
start page) only if it is a form over `newGame`.

## API sketch
```java
package dev.ember3d.app;

/** What a game tells the editor about itself. Named in the game's project.json. Needs a no-argument constructor. */
@PublicApi
public interface GameProject {
    EngineConfig config(boolean devMode);
    /** The scene that plays a map, or null if the game cannot. */
    default Scene mapScene(String map) { return null; }
    /** The cell size of its room modules in metres; 0 without rooms. */
    default float roomCell() { return 0f; }
    /** Something a kit's panel needs, such as PlaceSolids; null if the game has none. */
    default <T> T service(Class<T> type) { return null; }
}
```
```json
{ "version": 1, "name": "Ember Shooter", "core": ":games:ember-shooter:core",
  "project": "dev.ember3d.games.shooter.ShooterProject" }
```

## API review
- **Happy path:** one class of about ten lines and one file for each game; only `config` is required.
- **Per-frame calls, internal state:** none.
- **Misuse:** a missing class, constructor or file is named on the start page beside the project.

## Rules for every editor spec of this phase
These hold for F3-102 to F3-124 and are not repeated there:
1. Editor classes are internal; only what games use gets `@PublicApi` and an API review.
2. A file being edited is a **document**. It changes only by **edits** (F3-103), so undo, saving and tests are the same
   everywhere. Documents need no window and are tested without one.
3. Panels draw documents and call edits; they hold no data of their own.
4. The editor may make garbage; code that games run may not, in its frame.
5. Every command has a name, a tooltip and a key, and appears in the command search.

## Lifecycle and errors
Order on closing a project: documents ask about unsaved changes, the game is disposed, the loader closed. An exception
from the project's code stops playing, shows class and line, and leaves the editor and its documents. Saves go to
`<project>/build/editor/saves`, never to the player's folder.

## Performance
A built project opens within 10 s (EQ-04; S3-12 measured under 2 s without Gradle). Reload within 5 s with one changed
class.

## Acceptance criteria
1. `gradlew editor` lists all games and demos; each opens and shows its first scene.
2. A changed colour in a game's Java code shows after Ctrl + R, with the open map and its undo steps kept.
3. Exceptions in the setup, in `enter` and in `update` each leave the editor working.
4. Quit in a game's menu returns to editing.
5. After ten reloads the old classes are let go and heap use has not grown by more than 10 MB.
6. No release or Android build contains the editor (`verifyReleaseClasspath`).

## Tests
`ProjectFileTest`, `ClasspathFileTest`, `ProjectLoaderTest` (a small compiled class, changed and reloaded),
`GameHostTest` (sizes, pointer, exit), and a scripted run over every project.

## Risks and open questions
1. Gradle takes seconds even when nothing changed. *Proposed:* skip it when no source is newer than the classes.
2. A crash in a native library closes the editor; F3-103's recovery limits the loss.
