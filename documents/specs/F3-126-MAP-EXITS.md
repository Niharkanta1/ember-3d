# F3-126 — Exits from map to map

- Status: Draft 2026-12-22, for the developer's approval
- Phase: 7
- Module / package: `kits/kit-gameplay` (new package `ember.kit.travel`), `ember-devtools` and `ember-editor`
- Depends on: F3-029 (trigger zones), F3-057 (map files), F3-108
- Tasks: I3-1165
- Requirements: ED-110, ED-111

## Goal
Maps are linked in the editor: walk into a doorway in one map and arrive at a chosen place in the next, with no Java for
each link.

## Scope
- **`MapExit`,** a component for a map object with a `TriggerZone`: the target map and the arrival, a `SpawnPoint` tag
  in that map (`player` if empty).
- **`MapExitSystem`** hears `ZoneEntered`, publishes `ExitTaken` and changes to the target's scene with a fade.
- **The game connects it once:** one line gives the system the game's way to make a map's scene. The game places its
  player at the arrival, and carries over what it wants (health, items) when it hears `ExitTaken`.
- **Other ways to leave,** such as a door opened by a key press, call `take(exit)`.
- **In the editor:** the target is chosen from the project's maps, the arrival from that map's spawn points. *Go to the
  target* opens that map with the arrival selected. *Add > Exit* puts down a zone with both components.
- **Check** warns about a target or arrival that does not exist, an exit without a trigger, and a zone without a tag or
  team, which a rolling barrel could set off.

## Non-goals
Several maps in one world, loading the next map while playing, a drawn overview of all links, saving which exits were
used, exits in worlds made by the generator (`WorldStreamer` has its own doors), a word for Blender levels.

## User-facing behaviour
In Physics, the player walks through the gate of `map.yard`, the picture fades, and they stand at the entrance of
`map.works`. The gate there leads back. With F5 in the editor the same happens in the Game panel, and the Scene stays on
`map.yard`.

## API sketch
```java
@PublicApi public final class MapExit { public String map; public String arrival = ""; }
@PublicApi public record ExitTaken(int exit, int entity, String map, String arrival) {}
@PublicApi public interface MapScenes { Scene create(String map, String arrival); }

// In the scene's enter(), after its TriggerZoneSystem:
world.addSystem(new MapExitSystem(context.scenes(), (map, arrival) -> new YardScene(map, arrival)));
exits.take(door);   // for a door opened by a key press
```

## API review
- **Happy path:** one line in the scene, two components in the map. **Names:** exit and arrival; "spawn" stays for
  `SpawnPoint`. **Units:** none.
- **Per-frame calls:** none; the system acts on events and allocates only when an exit is taken.
- **Cost:** `take` starts a scene change, which loads what the new scene needs.
- **Internal state:** none is handed out.
- **Misuse:** a map ID that does not exist: a warning with the exit's name, and the player stays. Two exits at once: the
  first counts. Arriving inside an exit: it works only after the player has left it once.

## Data model
```json
{"name": "gate", "components": {"TriggerZone": {"tag": "player"}, "MapExit": {"map": "map.works", "arrival": "gate"}}}
```
No new map version: they are components as any other. The object also needs a trigger `Collider` or trigger `RigidBody`.

## Dependencies
`ember.scene`, `ember.scene3d`, `ember.kit.common`. Nothing from outside.

## Lifecycle and resource ownership
The system belongs to its scene and ends with it. The old scene is left by `replace`, so its assets are given back.

## Performance considerations
No work in a frame without an exit taken. The change itself costs what a scene change costs today.

## Acceptance criteria
1. Physics: yard to works and back ten times, on desktop and the phone, arriving at the right place, no growing heap.
2. A barrel rolling through the gate changes nothing.
3. A missing target or arrival is shown by Check and does not end the game.
4. An exit is made in the editor from *Add* to F5 without writing Java, and undone in one step.
5. The guide has `guide/editor/exits.md` with a picture.

## Tests
`MapExitSystemTest` (tag, first exit counts, arriving inside, missing map), an allocation test, `ExitCheckTest`, and the
scripted editor run.

## Risks and open questions
1. Games differ in what a player carries over. *Proposed:* the kit only publishes `ExitTaken`; Physics shows how.
2. Is this wanted now, or first when a game needs it? *Proposed:* after play mode, since it is small and is tried there.
