# Exits from map to map

![The gate of the yard, selected: its components, and the button Go to the target](img/exit-object.png)

An **exit** is a zone in a map. When the player walks into it, the picture fades and the player stands at a chosen place
in another map. Each link is made in the editor; the game's code is told only once that it has exits (below).

Try it in **Physics**: open `map.yard`, press **F5** and walk through the gate in front of you. You arrive at the gate
of `map.works`, and that gate leads back. The Scene panel stays on `map.yard` all the while.

## Make an exit
1. **Make the arrival first.** Open the map the exit leads to and put down a spawn point (**Place > Spawn point**) where
   the player shall stand. Give it a tag, for example `gate`, and turn it the way the player shall look. Save the map.
2. Open the map that gets the exit.
3. **Shift + A** in the scene and choose **(exit to another map)**, or press **Exit...** in the Place panel.
4. Choose the map it leads to, then click where the exit shall be. **Esc** ends placing.
5. Move, turn or scale it into the doorway. It is 2 m wide and high at first.
6. In the Object panel open **MapExit** and look at `arrival`: the first spawn point of the target is there already.
7. **F5**, and walk in.

One **Ctrl + Z** takes the new exit away again.

**The way back** is an exit of its own in the other map. Put the arrival a step or two away from the exit there. A
player who arrives inside an exit is not sent back at once: it works after they have left it.

## What an exit is made of
| Component | Field | Means |
|---|---|---|
| **MapExit** | `map` | The map it leads to; the field offers the project's maps |
| | `arrival` | The tag of a spawn point there; the field offers those of the target. Empty means `player` |
| **TriggerZone** | `tag` | Who sets it off. `player` keeps barrels and enemies out |
| **RigidBody** or **Collider** | `trigger` | Must be on: a zone, not a wall. The size is here too |

You can add these to any object, a door for example.

**Go to the target** in the Object panel opens the other map with the arrival selected. The way back works the same.

## Warnings
The **Map** panel lists what may be wrong with exits under *warning(s)*. Warnings do not keep you from playing; in the
game such an exit does nothing, or the player starts at the map's own place.

| The warning says | Do this |
|---|---|
| ... has no map to lead to | Choose `map` in MapExit |
| ... leads to "...", which does not exist, or is no map | The map was renamed or deleted: choose another |
| ... leads to the spawn point "...", which ... does not have | Choose another `arrival`, or make that spawn point |
| ... has no TriggerZone | Add the component, unless your code opens this exit |
| ... zone has no trigger | Turn on `trigger` in its RigidBody or Collider |
| anything can set off the exit | Give the TriggerZone a `tag` or a `team` |

**Other maps are known as they were saved.** A spawn point you have just made in another tab is offered after you save
that map.

## In your game
Three things, once for the whole game. With them, every exit in every map works.

1. Where you register your components:
   ```java
   CommonKit.register(registry);
   TravelKit.register(registry);
   ```
   Without them the editor does not offer exits.
2. In the scene that shows a map, the zones and the exits, with your way to make the next scene:
   ```java
   world().addSystem(new TriggerZoneSystem(world(), context.events()));
   world().addSystem(new MapExitSystem(world(), context, (map, arrival) -> new WalkScene(map, arrival)));
   ```
3. After loading the map, tag the player and put them at the arrival:
   ```java
   world().tag(player, "player");
   IntArray places = level.spawnPoints(arrival, new IntArray());
   ```

`YardScene` of the Physics demo does all of it.

- **What the player keeps** (health, items, the view) is up to the game: the event `ExitTaken` comes before the next
  scene is made. The Physics demo carries over the side view and the caught mouse.
- **A door that needs a key:** leave the TriggerZone away and call `take(exit)` of the system when the door is opened.
- `fadeSeconds` of the system is the length of the fade.
