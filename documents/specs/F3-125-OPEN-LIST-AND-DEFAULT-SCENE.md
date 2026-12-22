# F3-125 — Grouped Open list, the scene first, all menus

- Status: Implemented 2026-12-22 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`, `ember-devtools` (editor package)
- Depends on: F3-106, F3-107, F3-118
- Tasks: I3-1151
- Requirements: ED-012, ED-013; repairs ED-004

## Goal
A project opens where the work is: in the Scene, on a map. Files are found by kind and folder, not in one long list.

## Scope
- **Open panel in groups:** Recent (the last 8 files of the project), Maps, Prefabs, Materials, Models. Each group shows
  its number of files and can be closed; the project remembers which are.
  - Inside a group come the folders of the files on disk, below the folder all of the group share.
  - Files of one folder whose IDs share a word after the kind are a group too, from three files on:
    `prefab.weapon.lance` and `prefab.weapon.rifle` are under *weapon*. A switch in the panel turns this off.
  - Places and rooms (`places/*.map.json`) are maps and stand in their own folder.
- **The filter** shows only groups with a match, opened. Clearing it brings back what was open.
- **Project > Open and the start page** list Games and Demos apart, by the folder the project is in; the last opened
  first in each.
- **The Scene first:** opening a project shows the Scene, not the running game. It opens, in this order: the files of
  the last time, `startMap` of `project.json`, the first map by ID, and else an empty scene with the Open panel in
  front and one line that says how to make a map.
- **`startMap`** is a new optional key of `project.json`: the ID of a map. *Set as start map* on a map in the Open
  panel writes it. F3-108 plays it.
- **Missing menus:** the commands of *Transform* and *View* were never in the menu bar, only their keys work. Both get a
  menu. A test fails if a command names a menu that is not shown.

## Non-goals
Moving or renaming files (the asset browser does), own groups or colours, scene and game side by side (F3-108).

## User-facing behaviour
1. The user opens Physics. The Scene shows `map.yard`, framed; the game does not run.
2. In Tumble Valley, *Maps* holds its five places, *Prefabs > item* its items.
3. Typing `lob` leaves *Prefabs* open with `prefab.lobber` and `prefab.weapon.lobber`.

## Data model
`project.json`: `"startMap": "map.yard"`, optional, version stays 1. The workspace file gets the closed groups and the
recent files for each project. The first start maps: `map.yard` for Physics, the side level for Platformer 2.5D, the
valley for Platformer 3D (both share one assets folder, so the first by ID would be wrong for one of them).

## Design sketch
```java
/** The Open panel's list as a tree; no ImGui, so it can be tested. */
final class OpenTree {
    record Entry(String id, String kind, String path) {}
    static List<Group> of(List<Entry> entries, boolean byName, String filter);
}
```
The tree is made anew only when the assets or the filter change, not in each frame. The panel also serves F2 in games
until F3-108 removes that.

## Error handling
A `startMap` that does not exist: one warning with the file's name, then the next in the order. A last file that is gone
is left out, as today. A file still loading is shown grey.

## Performance considerations
1 000 files: the tree within 5 ms, the panel within 0.5 ms a frame.

## Acceptance criteria
1. Each of the 13 projects opens in the Scene without a file, with a start map and with last files, as listed above.
2. Every map, prefab, material and model of every project is in exactly one place besides Recent.
3. The filter opens and closes groups as described.
4. Every command is in a menu that is shown.
5. The guide's `workspace.md` shows the new list, with a picture.

## Tests
`OpenTreeTest` (folders, name groups, filter, nothing lost), `ProjectFileTest` (`startMap`), `CommandsTest` (menus), and
`EditorChecks`: each project's first view.

## Risks and open questions
1. Opening a map at once makes opening a large project slower. The time to the first map is measured and written down.
2. Groups by name may guess wrong for some games. *Proposed:* on at first, with the switch.

## Implementation notes (2026-12-22)
- `OpenTree` makes the groups, `OpenList` holds what a project remembers (`open-list.json` in the user's editor folder).
  The files are looked at again every 30 frames and when the filter changes.
- At first Recent, Maps and Prefabs are open; Materials, Models and all groups inside are closed.
- Labels leave out the kind (`yard` for `map.yard`); the tooltip has the whole ID and the file.
- The start map is looked for once the game shows its first scene, since only then its assets are loaded. The game's
  first scene is therefore entered for a moment; F3-108's own copy for the scene ends that.
- Renaming a map in the asset browser also renames it as the start map of the open project.
- Tumble Valley got a start map as well (`map.start`).

**Measured:** from opening a project to its map in the scene, classes built already: 215 ms (Tumble Valley), 281 and
377 ms (the platformers), 304 ms (Heights Prototype), 544 ms (Ground). With a Gradle build before it, Physics took 10 s.
1 000 files are grouped in 1.1 ms (budget 5 ms).

**Deviations:** Tumble Valley's places have no folder of their own under Maps, since all its maps are in `places/` and
the shared folder is left out, as the scope says. The panel's own time for each frame was not measured.

**Checked:** `OpenTreeTest`, `ProjectFileTest`, `WorkspaceTest`, `MenusTest`; `runChecks` opens all 13 projects, looks
at what each shows first, at every menu entry, and at the filter.

**Not checked:** by hand: opening and closing groups, the tick, and *Set as start map* with the mouse.
