# F3-118 — The editor's workspace

- Status: Implemented 2026-12-22 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`; the registry in `ember-devtools`
- Depends on: F3-102
- Tasks: I3-1105
- Requirements: ED-003 to 008, EQ-09

## Goal
Docked panels, tabs, menus and keys that feel like a professional tool and stay as the user left them.

## Scope
- **Docking** with Dear ImGui: Scene in the middle; Hierarchy left; Inspector right; Assets and Log below. *Window >
  Reset layout* brings this back.
- **The layout** is kept in `~/.ember3d/editor/layout.ini`, for all projects; the open files for each project.
- **Tabs** for open documents, with a dot for unsaved changes; Ctrl + Tab, Ctrl + W.
- **Commands** in one registry: name, tooltip, key, when it is allowed, action. Menus, toolbar, keys and the search (F3)
  all read it. A key belongs to a context (scene view, text, graph), so G moves only over the scene view.
- **Keys file** `~/.ember3d/editor/keys.json` with the user's changes only (ED-008).
- **Log panel:** the engine's log with filters for level and text. A line that names an asset, an object or a file opens
  it.
- **Look:** a dark theme, ImGui's vector font, size by the display's scale and a setting from 80 to 200%.
- **Status line:** hint for the active tool, unsaved files, frames a second.

## Non-goals
Panels outside the main window (ED-275, F3-123), themes to choose from.

## Design sketch
```java
record Command(String id, String name, String tooltip, Key key, Context context, BooleanSupplier allowed,
        Runnable run) {}
final class Commands { void add(Command c); Command find(String id); List<Command> search(String text); }
interface Panel { String title(); void draw(); }
```
A second command for the same key and context is refused at start with both names.

## Errors
A broken layout or keys file is set aside with a warning and the standard is used. An exception in a panel shows its
message in that panel; the others go on.

## Acceptance criteria
1. A layout changed, closed and started again is the same; reset brings the first one back.
2. Every menu entry shows its key; every command is found by a part of its name.
3. Typing G in a text field types a letter.
4. Text is readable at 100, 150 and 200% (by hand).
5. A click on "map.yard, object crate-1" in the log selects the crate.

## Tests
`CommandsTest` (conflicts, contexts, search), `KeysFileTest`, `LogLinksTest`, `LayoutFileTest`; a scripted run with
pictures.

## Risks and open questions
Letters of keyboards other than US: keys are taken by place, as Blender's defaults assume. *Proposed:* yes.

## Implementation notes (2026-12-22)
**Delivered:** in `ember-devtools` `Command`, `Commands`, `Key` (one registry for menus, toolbar, keys and search),
`OpenFiles`, `PanelFlags`; in `ember-editor` `Workspace`, `LayoutFile`, `KeysFile`, `Tabs`, `LogLines`, `LogLinks`,
`SourceFiles`, `LogPanel`, `KeysPanel`, `SearchBox`, `Look`. Guide: `guide/editor/workspace.md`.

**How it works**
- The registry is in `ember-devtools`, for the map editor's commands are there and also serve F2 inside a game. It is
  filled once at the start; its commands ask which game runs now, so keys and conflicts do not depend on a game.
- Contexts: everywhere (also while the game has the keyboard), also while typing, unless typing, over the scene. The
  narrowest one wins when a key is in two.
- A tab holds a `KeptFile`, the same thing that outlives a reload. The editor shows one file and hands the one it leaves
  to the program, with its undo steps and camera.
- The layout is ImGui's own text behind a line with a version. It is checked before ImGui reads it.
- An exception halfway through a panel leaves ImGui's stacks open; its error recovery closes them at the frame's end.
- Log lines keep exceptions as text, since a `Throwable` would hold the classes of a game that has ended.
- A click in the log opens only texts and pictures inside the project or the engine, never something that could run.

**Checked** by `gradlew :ember-editor:runChecks` in a real window: two tabs with their steps, a click on a tab, Ctrl +
Tab, Ctrl + W, G over the scene, G in a text field and G beside the scene (through the window's own key events), the
search, a link to an object, a panel that fails, text at 150 and 200%, a second start with the moved log, the files
and the text size, and the reset. The F2 editor inside demo-physics was run by a throwaway script: keys, undo, redo,
F2 twice.

**Deviations**
- *Hierarchy* and *Inspector* are still Phase 4b's panels (Map or Objects; Object, Components or Inspector): I3-1120 and
  I3-1150 bring the new ones. Assets is the dev tools' list until I3-1140.
- Models and glTF levels have tabs too, without undo steps when one comes back to them.
- F2 no longer asks about changes in the program: the file stays open.
- The window's size is kept as well.
- *Reopen*, after a file changed on disk, asks before it gives up changes.

**Not checked:** use by hand, docking by drag, other display scales than the 125% of the
development PC, opening a file
in another program, the question with several files, macOS and Linux. Side panels cut off some buttons at 150% and
more; their fields have fixed widths until I3-1150 replaces them.

**Blurry text, reported by the developer and repaired 2026-12-22:** ImGui 1.92 draws letters anew at each size only when
the renderer says it can change textures, and imgui-java's OpenGL renderer does not. The letters were drawn once at 13
pixels and stretched, to 16 at the developer's 125%. `Look` now makes the font at the exact height whenever the size
changes.
