# F3-118 — The editor's workspace

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-editor`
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
