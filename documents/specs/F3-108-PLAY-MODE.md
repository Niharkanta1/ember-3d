# F3-108 — Play mode

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-editor`
- Depends on: F3-103, F3-107
- Tasks: I3-1160
- Requirements: ED-100 to 105, EQ-04

## Goal
From an idea to trying it in seconds, and back to the same place.

## Scope
- **F5** plays the open map in the project's `mapScene`; F5 again ends it, with the view, selection and undo steps as
  they were. Shift + F5 plays the whole game from its first scene.
- **Unsaved maps are played as they are:** the editor gives the assets a layer over the files on disk, so nothing is
  written.
- **Pause** (Pause key), **one step** (`.`), and speed from 0.1 to 4 times, with the engine's time controls.
- **Looking in:** while playing, the Hierarchy lists the living entities and the Inspector their components, the F1
  panels' work in the new layout. Values can be changed; a coloured frame reminds that they are not kept.
- **Copy back:** *Apply to the map* on one component of an entity that came from a map object, as an edit (ED-104).
- **Play from here:** the player's spawn point is moved to where the view looks, for this run only.
- **Keys and pointer** go to the game when its panel is clicked; Shift + F1 or the mouse outside gives them back.
- **On the phone (could):** builds, installs and starts the dev build with this map through `tools/dev-scripts`.
- **At the end of this task F2 is removed from games,** once each point of guide chapter 04b works in the program.

## Non-goals
Changing Java code while playing (F3-102's reload ends the run), recording, playing backwards.

## Design sketch
```java
final class PlaySession { void start(PlayRequest request); void pause(boolean on); void step(); void stop(); }
record PlayRequest(String map, Map<String, byte[]> unsaved, Vector3 startAt) {}
```
In `ember.assets` an internal `AssetOverlay` answers reads by path before the disk; only the editor sets it.

## Errors
An exception ends the run with its message and line, and leaves the editor. A map with problems does not start and shows
them.

## Performance
Playing within 3 s of the key and back within 1 s, for Ember Shooter's largest map.

## Acceptance criteria
1. Ten rounds of F5 for each game with a `mapScene`: view, selection and undo as before, no growing heap.
2. An unsaved crate is there while playing, and the file on disk is untouched.
3. Paused, one step moves the time by 1/60 s.
4. Changed `Health` of an enemy is gone after the run; with *Apply* it is in the map and can be undone.
5. The steps of chapter 04b all work in the program.

## Tests
`PlaySessionTest` (headless project), `AssetOverlayTest`, `ApplyBackTest`, a scripted run over all games.

## Risks and open questions
Assets held by the played game and by the editor at once: S3-12 closed one before the other. *Proposed:* the editor
keeps its own scene and asset manager waiting, as F2 does today; memory is measured in this task.
