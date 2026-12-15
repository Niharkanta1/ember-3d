# F3-055 — The editor base

- Status: Implemented (2026-12-15); approved by the developer 2026-12-15
- Phase: 4b (ADR3-013)
- Module / package: `ember-devtools` (`devtools.internal.editor`, new); small additions to `ember-core` (`ember.data`,
  `ember.assets`)
- Depends on: ADR3-013, F3-006 (dev tools), F3-020 (picking, debug shapes), F3-021 (level loading),
  F3-003 (prefabs)
- Task: I3-610

## Goal
An edit mode in any game's desktop dev build: open a level, room or prefab in a still world, fly around it, select
things and move, turn and scale them with the mouse, with snapping, undo and redo. The prefab editor (F3-056) and the
map editor (F3-058) are built on it.

**Nothing can be saved in this task.** It proves the camera, handles and undo before any file is written.

## Scope
- **Enter and leave:** F2, or "Edit" in the dev tools' menu bar. F2 again, or "Back to game", leaves. F2 also shows the
  dev tools if they are hidden.
- **A world of its own.** The editor is a scene pushed on top of the game's scene. The game's scene stops running and
  keeps its world; leaving continues it where it was. The editor's world has no game systems, so nothing in it moves,
  attacks or falls.
- **The game's look stays:** lighting, fog, clear colour and post effects are the renderer's and are used as the game
  left them. "Post effects" in the toolbar turns the effects off while editing (for example `ember.pixelate`).
- **Open panel:** every `model` and `prefab` of the manifest, with a filter. A model opens through `LevelLoader`, so a
  glTF level or room shows its prefabs, lights and spawn points. A model with a skeleton (a character) opens as one
  thing instead. A prefab opens alone at the origin. Assets whose group is not loaded are greyed out.
- **Camera:**
  - right mouse held: look around, and W A S D move, Q and E go down and up, Shift is faster;
  - middle mouse drag: pan; wheel: towards or away from the point in view;
  - F: frame the selection; Home: frame everything.
- **Select:** left click picks the nearest thing under the mouse, an empty place clears the selection, and the Entities
  panel still works. Things without a model (spawn points, lights, sockets) get a small marker that can be clicked. One
  thing at a time; several at once comes with F3-058.
- **Handles** (ImGuizmo): W moves, E turns, R scales, while the right mouse button is up. X switches between world and
  local axes.
- **Snapping:** on by default at 0.5 m, 15° and 0.1; the toolbar changes the steps, and holding Ctrl turns it the other
  way for one drag. Move steps are measured from where the drag began, as ImGuizmo does it.
- **Grid:** 1 m lines on y = 0 with a stronger line every 10 m, around the camera's focus. G shows or hides it.
- **Undo:** Ctrl + Z and Ctrl + Y (or Ctrl + Shift + Z), 200 steps. One drag is one step.
- **Inspector in edit mode:** `Transform` can be typed and is undoable. Other components are shown but cannot be
  changed, because those edits could not be undone yet; F3-056 adds them.
- **Leaving with changes** asks first: "Leave and lose N changes?", since this task cannot save.

## Non-goals
- Saving anything, creating, placing, duplicating or deleting (F3-056 to F3-058).
- Changing a running game's world with handles: the dev tools' inspector still does live tuning there.
- Docked panels, a saved panel layout, several views, an orthographic view.
- Android, touch and gamepad.
- Objects that game code creates after loading (a gun in a hand, generated rooms).

## User-facing behaviour
1. `gradlew :games:ember-shooter:desktop:run`, start a run, press F2. The game stops where it is; the Open panel and
   the toolbar appear over an empty grid.
2. Choose `room.yard`. The room appears with its real barrels, blocks and lighting, framed by the camera.
3. Click a barrel: it is outlined, and the move handle appears on it.
4. Drag the red arrow: the barrel moves in 0.5 m steps. Press E and turn it by 45°. Ctrl + Z twice puts it back.
5. Press F2. With changes left, the editor asks before it drops them; then the run goes on from the same moment.

## API sketch
Games call nothing new: `DevTools.wrap` already adds the tools. Everything in `devtools.internal.editor` is internal.

```java
package dev.ember3d.devtools.internal.editor;

/** The editor: opened and closed by the dev tools, drawn after the editor scene's frame. */
public final class Editor {
    public Editor(EngineContext context);
    public boolean isOpen();
    /** Pushes the editor scene; false (with a reason in the log) without a renderer or during a transition. */
    public boolean tryOpen();
    /** Returns to the game; asks first when there are changes. */
    public void requestClose();
    /** Toolbar, Open panel, handles and questions. Called between ImGui.newFrame and ImGui.render. */
    public void draw();
}

/** The scene on top of the game's: its own world, no game systems. */
final class EditorScene extends Scene { ... }

/** What is open: its objects by a number that stays the same when an entity is made again. */
final class EditDocument {
    int add(int entity);
    int entity(int object);               // World.NONE when it does not exist now
    int object(int entity);               // -1 for an entity that is not an object
}

/** Undo and redo. No ImGui and no GL, so it is tested headless. */
final class EditHistory {
    EditHistory(int limit);
    void run(Edit edit);                  // does it and forgets what could be redone
    boolean undo();
    boolean redo();
    int changesSinceOpen();
}

interface Edit { void apply(); void revert(); String label(); }

/** position, rotation, scale before and after; one per drag. */
final class TransformEdit implements Edit { ... }

/** Fly, pan, zoom and frame, on a PerspectiveCamera; input is passed in, so it is tested headless. */
final class FlyCamera { ... }

/** TRS to a column-major matrix and back, for ImGuizmo. */
final class HandleMath { ... }
```

Additions to `ember-core`, both additive:

```java
// PrefabLibrary
/** The same prefabs, registry, version and migrations, publishing EntitySpawned to another bus (editors, previews). */
public PrefabLibrary withEvents(EventBus events);

// Assets
/** The manifest type of an ID ("model", "prefab", ...), or null when the manifest does not list it (dev tools). */
default String type(String id) { return null; }
```

**Why `withEvents`:** a covered scene's event subscriptions stay active. Without it, opening a room in the editor would
publish `EntitySpawned` to the waiting game, with entity numbers that mean something else in the game's world.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** F2, choose, click, drag. No set-up in the game.
- **Names:** open, select, move, rotate, scale, snap, undo; `try...` for the call that can refuse.
- **Units and conventions:** Y up, metres, degrees; rotation typed as `[yaw, pitch, roll]`, as in the inspector.
- **Per-frame calls:** `Editor.draw` and `FlyCamera` run each frame in dev builds only; matrices and vectors are reused.
  Nothing is added to a game's frame while the editor is closed.
- **Cost:** opening a level allocates and can take several frames' time, as loading does.
- **Internal state:** `EditDocument` hands out numbers, not components.
- **Misuse:** `withEvents(null)` throws, naming the argument; opening an asset that is not loaded is not offered.

## Data model
- No file is read or written by the editor beyond what `LevelLoader` and `PrefabLibrary` read.
- In memory: the open asset's ID, its objects, the history, the camera and the toolbar's settings. The settings last
  until the game closes.

## Dependencies
- ImGuizmo, as `imgui.extension.imguizmo` in the registered imgui-java 1.92.7.1. Checked on 2026-12-15: the classes are
  in the binding jar and the native methods are in the Windows library. It has not been run yet.
- No new dependency, no download.

## Lifecycle/resource ownership
- `Editor` belongs to `DevToolsApp` and is made once. `EditorScene` is made each time it opens and popped when it
  closes; its world is cleared by the scene manager, as for any scene.
- On entering, the editor remembers the camera (position, direction, up, field of view, near, far), the debug overlay's
  visibility and which post effects were enabled. It puts them back on leaving, also when closing after an error.
- The game's asset groups stay loaded, because its scene stays in the stack. The editor loads no group.
- Decals belong to the world on screen, so the game's decals (scorch marks) are gone after editing.

## Error handling
- **A level with bad nodes** opens anyway (`setStrict(false)`), and its problems are listed in the Open panel.
- **An asset that cannot be opened** shows its message in the panel; what was open before stays open.
- **The open asset changes on disk:** it is opened again when there are no changes. With changes, the toolbar says
  "Changed on disk" with a Reopen button.
- **A failure in the editor's panels** is logged and the game keeps running, as for the other panels today.
- **No renderer, or a scene transition is running:** the editor does not open, and the log says why.

## Performance considerations
- Desktop dev builds only, so there is no phone budget. Target: Ember Shooter's `room.yard` at
  60 fps in the editor on the reference PC.
- `EditHistory` keeps two poses for each step: 200 steps are a few kilobytes.

## Worked example
`room.hall` has the node `barrel-1` at (-4, 0.5, 4), so x is -4. The test opens it, finds the object, and runs:

```java
history.run(new TransformEdit(document, barrel, before, after));   // x + 0.5
assertThat(transform.position.x).isEqualTo(x + 0.5f);
history.undo();
assertThat(transform.position.x).isEqualTo(x);
history.redo();
assertThat(history.changesSinceOpen()).isEqualTo(1);
```

## Acceptance criteria
1. F2 opens the editor over a running Ember Shooter run and over its title screen, and F2 returns. The player's
   position, health and the number of entities are the same as before.
2. Every room of Ember Shooter and `demo-world`, `demo-empty`'s level, and every prefab of Ember Shooter whose group is
   loaded opens with its real look.
3. Opening a room publishes no `EntitySpawned` to the game.
4. Move, rotate and scale work with world and local axes, with and without snapping, on turned and unevenly scaled
   things; a thing does not jump when its handle is first touched.
5. One drag is one undo step. Undoing everything puts each `Transform` back to exactly its first values.
6. Spawn points and lights can be clicked and moved.
7. Keys and mouse used in the editor or in a text field do not act twice: typing "w" in the filter changes no tool, and
   flying with W does not either.
8. Leaving with changes asks first; leaving without changes does not.
9. Release builds contain none of it (`verifyReleaseClasspath`), and the Android builds still work.

## Tests
- **Headless, `ember-devtools`:** `EditHistoryTest` (run, undo, redo, the limit, redo forgotten after a new edit),
  `EditDocumentTest`, `TransformEditTest` (exact values back), `HandleMathTest` (matrix and back for turned and unevenly
  scaled poses), `FlyCameraTest` (look limits, pan, framing a box).
- **Headless, `ember-core`:** `PrefabLibraryTest`: `withEvents` shares prefabs, version and migrations and publishes
  only to its own bus. A scene test: pushing and popping a scene leaves the world below unchanged, with its systems not run.
- **By running it on desktop:** criteria 1, 2, 4, 6 and 7 in Ember Shooter, with screenshots; `runSmoke` still opens.
- **Commands:** `gradlew -q :ember-devtools:check :ember-core:check`, then `gradlew -q check`, and
  `gradlew -q :games:ember-shooter:android:assembleDebug`.

## Risks/open questions
1. **ImGuizmo has not been run in this project.** It is the first thing to try in the task. If it does not work in the
   game's window, simple handles are drawn and dragged by our own code, and the spec is updated before going on.
2. **Post effects and handles:** handles and panels draw after the effects, so they stay sharp, but with
   `ember.pixelate` the picture under them is coarse. The toolbar's switch is the answer.
3. **The grid uses the debug overlay,** which also shows its panel of numbers while the grid is on.
4. **Global timers, tweens and music go on** while editing, because they are not the scene's. If a game's global code
   disturbs editing, a "game paused for editing" signal can be added later.
5. **For the developer:**
   - Is F2 the right key? F1, F3 and F12 are taken; F2 is free in the engine, the games and the demos.
   - Are 0.5 m and 15° good default steps? Rooms use a 12 m cell and 3 m door gaps, which both fit 0.5 m.

## Implementation notes (2026-12-15)
All the acceptance criteria are met. The editor was run in Ember Shooter, `demo-world` and `demo-empty` on desktop. A
throwaway launcher outside the repository fed mouse and keyboard input to the real window, with the saves in a temporary
folder; nobody has used the editor by hand yet. Screenshots: `F3-055-rotate-handles.png`, `F3-055-level-spawn-point.png`.

**Checked by running it**
- **F2 in and out (1):** over a run, 916 entities and the player's position and health are the same before and after;
  over the title too.
- **Opening (2, 3):** Ember Shooter's 25 models and rooms and 35 prefabs, `demo-world`'s 35 and `demo-empty`'s 5 assets
  open without a problem, and the game heard no `EntitySpawned`.
- **Handles (4, 5, 6):** ImGuizmo works in the game's window. Move, rotate and scale with snapping, moving without it, on
  a barrel also when turned and unevenly scaled, with world and local axes; a click alone moves nothing; undo gives the first numbers back. A lamp
  and a spawn point were moved and undone; the light follows its lamp.
- **Keys (7, 8):** typing "w" and "e" in the filter, or W while flying, changes no tool; leaving with changes asks.
- **Changed on disk:** without changes the asset opens again; with changes the toolbar shows "Changed on disk" and
  Reopen (the button was not pressed).
- **Speed:** `room.yard` at 117 fps on the reference PC.

**Found and fixed while running it**
- **Prefabs were missing from the Open panel:** all games and demos list them as `json`, not `prefab`. Loaded `json`
  assets with a `components` object count as prefabs now.
- **A snapped turn of 45 degrees came out as 45.03,** because ImGuizmo adds up small rotations in a drag.
  `HandleMath.snapTurn` puts it back on the step.
- **The dev tools stayed open after F2** although they were hidden before. They are hidden again now.

**Deviations**
- **`Editor`'s constructor** also takes the renderer and the selection, which the dev tools share with it.
- **A model without marked nodes or lights opens as one object,** not only a skinned one.
- **The debug overlay's panel of numbers stays on** in the editor; G switches only the grid's lines.
- **Objects and Inspector have their own place in the editor,** and the Time panel is hidden there.
- **`EditDocument` is tested in `TransformEditTest`,** and the covered scene by `SceneManagerTest`, which existed.

**Risks**
1. **The grid is drawn over everything,** because debug shapes ignore depth. G hides it.
2. **F2 and the steps of 0.5 m and 15 degrees** are still the developer's to judge.
