# F3-104 — Groups in maps, and the hierarchy panel

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-core` (`ember.scene3d`), `ember-editor`
- Depends on: F3-057, F3-103
- Tasks: I3-1120
- Requirements: ED-040, 041, 047

## Goal
A map of thousands of objects stays easy to survey and to change.

## Scope
- **Maps, version 3:** an object may name a `parent`, another object of the map. Its position, turn and scale are then
  relative to it. A group is an object that is nothing else. Versions 1 and 2 load as before; saving writes 3 only when
  a parent is used.
- **Loading:** parents are worked out once. Entities get world poses and **no parent in the world**, as levels do today,
  so physics, collision and speed are unchanged. `"attached": true` makes a real child, for things that ride along.
- **Hierarchy panel:** a tree of objects, and beside it entries for the glTF base (read only), tile maps, terrain and
  the environment. Filter by name, kind, prefab or component. Drag to change parents and order.
- **Selection** is shared with the scene view: Shift for a range, Ctrl for one more. Double click shows the object.
- **Keys:** Ctrl + G makes a group; Ctrl + P and Alt + P set and clear the parent and keep the place in the world.
- **Copy and paste** within and between maps, through the clipboard as the map's own JSON. Names are made unique.

## Non-goals
Parents across maps, maps inside maps, layers with their own visibility.

## API sketch
```java
public record MapObject(..., String parent, boolean attached) {}   // MapFile; the pose stays relative
MapFile.worldPose(MapObject object, Matrix4 out);                  // @PublicApi
Level.children(int entity, IntArray out);                          // objects whose parent this was, attached or not
```

## API review
- **Happy path:** games change nothing. `Level.find` still finds every object by name.
- **Per-frame calls:** none. **Cost:** loading is linear in the number of objects.
- **Misuse:** a missing parent, a circle, or an uneven scale above a turned child is a problem with the object's name.

## Data
```json
{ "version": 3, "objects": [
  { "name": "camp", "position": [10, 0, 4], "rotation": [30, 0, 0] },
  { "name": "tent", "parent": "camp", "prefab": "prefab.tent", "position": [2, 0, 0] } ] }
```

## Performance
5 000 objects in 200 groups: the panel draws in 1 ms (only the visible lines), the map loads at most 5% slower.

## Acceptance criteria
1. Moving a group moves its children, saved as one changed line.
2. The same map with and without groups creates the same entities at the same world poses, within 1 mm.
3. Setting and clearing a parent does not move an object.
4. Pasting into another map keeps groups and overrides.
5. Old maps load unchanged, and their golden tests pass.

## Tests
`MapFileParentsTest`, `LevelLoaderGroupsTest`, `NavLevelInput` with groups, `ReparentEditTest`, `ClipboardTest`,
`HierarchyFilterTest`.

## Risks and open questions
Real parents only on request (`attached`): is that right for you? *Proposed:* yes; most groups are only for order.
