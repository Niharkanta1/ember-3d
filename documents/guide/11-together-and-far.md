# 11 — Playing together, and large lands

This chapter is about two things: up to four people at one screen, and lands so large that a game loads them piece by
piece while somebody walks or drives through them. The worked examples are `demo-coop`, a yard to defend together, and
`demo-wilds`, one square kilometre without a loading picture. In section 5 you make a land of your own.

You need maps and terrain ([chapter 07](07-editor.md)). For navmeshes see [chapter 06](06-navmeshes.md), for cars
[chapter 08](08-racing.md).

> **Status:** written for Phase 11 (G3-11) from the delivered code and the two demos.
> Both games were played by scripts, on the desktop and on a phone. Nobody has played them by hand, and no real
> gamepad was tried. **The developer has not read this chapter yet.**

## 1. Play them first
```powershell
.\gradlew.bat :demos:demo-coop:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-wilds:desktop:run
```

| `demo-coop` | Keyboard and mouse | Gamepad |
|---|---|---|
| Join, leave | Enter, Delete | A or Start, Back |
| Walk, aim | WASD, mouse | Left stick, right stick |
| Fire, dodge | Left button, Space | R2, A or L2 |
| One picture or parts | C | Y |

Keyboard, mouse and touch are one player; each gamepad is another. Whoever goes down can be helped up:
stand beside them.

| `demo-wilds` | Keyboard and mouse | Gamepad | Fingers |
|---|---|---|---|
| Walk, look | WASD, mouse | Sticks | Left half, right half |
| Strike, jump | Left button, Space | R1, A | *Hit*, *Jump* |
| Use, get in and out | E | X | *Use* |
| Gas, brake and steer | WASD | R2, L2, left stick | Stick |
| Put the car upright | R | Back | *Reset* |

In `demo-wilds` light the five beacons, in any order. The arrow at the picture's edge shows the next one. You can save
anywhere in the menu (Esc).

![Four people in one picture](../specs/F3-182-one-picture.jpg)

# Playing together

## 2. Seats
A **seat** is a place for one person, 0 to 3, with a device of its own. Each seat has an `Input` like any other:
```java
PlayerInputs seats = context.playerInputs();
seats.setJoining(true);                                       // in the lobby: who presses "join" gets a seat
events.on(PlayerJoined.class, e -> spawnHero(e.seat()));
events.on(PlayerDeviceLost.class, e -> pause(e.seat()));      // the gamepad's battery is empty
events.on(PlayerDeviceFound.class, e -> resume(e.seat()));    // and it is back: do not make a second hero

world.addSystem(new TwinStickControlSystem(world, seats));    // instead of context.input()
world.get(hero, TwinStickControl.class).seat = 1;
```
- **A game for one person changes nothing.** `context.input()` works as before, and `seat` is 0 when nobody sets it.
- **An action `join`** in the input file says which keys join; without one the defaults are used.
- **Bindings are the same for all seats.** Change them at `context.input()`.
- **Your own systems** ask `seats.input(seat)` in place of `context.input()`.
- Empty the seats when the game goes back to its menu: `seats.leave(1)`.

## 3. One picture for all, or a part for each
```java
GroupCamera group = world.add(rig, new GroupCamera());
group.targets.add(heroOne);
group.targets.add(heroTwo);
group.nearest = 12f;                                          // metres, with everybody together
group.farthest = 26f;
```
The camera moves away as people part. At `farthest` it stops, and `GroupEdgeSystem` (in `kit.character`) holds whoever
would walk out of the picture.

```java
SplitScreen split = new SplitScreen(context, ui()).setLayout(SplitLayout.SIDE_BY_SIDE);
split.camera(1);                                              // seat 1's rig moves this one
split.ui(1).add(healthBar);                                   // a table over seat 1's part
split.update();                                               // in every frame
```
| | One picture | Parts |
|---|---|---|
| Good for | arenas, seen from above | seen over the shoulder, large places |
| People | stay near each other | go where they like |
| Costs | as one player | the world is drawn once for each part |
| On a phone | yes | possible for two; the pictures are small |

`split.setSplit(false)` gives one picture for all, so a game can offer both, as `demo-coop` does with C.

![The same yard in parts](../specs/F3-182-split.jpg)

## 4. Helping each other up
```java
world.add(hero, new Downed());                                // 20 s to be helped, 3 s to help
world.addSystem(new DownedSystem(world, events));
```
Whoever has no health left lies down in place of dying. `WentDown`, `StoodUp` and `HelpTooLate` tell the game.

Enemies change between people who are equally near. `Senses.steady` is how many metres nearer somebody else must be
before an enemy turns to them; `demo-coop` uses 2.

# Large lands

A terrain of 256 m is one map, loaded at once. A **land** is a square of many such maps, its **pieces**. A game keeps
the pieces round the player and drops the others. What is not loaded is seen as a simple **far view**.

![The village of demo-wilds, and the ruin on its hill 400 m away](../specs/F3-185-village.jpg)

## 5. Make a land of 4 × 4 pieces, step by step

**1. Make it.** Start the editor with your game and press **New land** in *Open*. Name `isle`, 4 and 4 pieces of 64 m,
hills of 3 m, and an environment. **Create** writes all 16 maps.
```powershell
.\gradlew.bat editor -Pgame=my-game
```
**2. Shape it.** Click a piece near the middle of the *Land* panel, press **Ground here**, choose **Raise** with a
brush of 40 m and draw over a corner where four pieces meet. The hill goes over all four; so does **Ctrl + Z**.

![A hill where four pieces meet](editor/img/land-ground.png)

**3. Save and look at it.** **Ctrl + S** saves all pieces. **Bake far view** makes what is seen from far away.
**Check** must find nothing.

**4. Put things in.** **Tab** goes from the ground to the piece's map. It is an ordinary map: add a player's start,
houses, chests. Place each thing in the piece it stands in.

**5. Load it in the game.** In your scene, with the loader and the systems you have:
```java
land = Land.read(context.assets(), "land.isle");
pieces = new LandStreamer(world, events, land, new LevelLoader(context.assets(), context.prefabs()),
        LandSettings.defaults());
events.on(PieceLoaded.class, this::came);
events.on(PieceUnloading.class, this::goes);

pieces.prime(start.x, start.z);                               // once, behind the loading picture
int hero = prefabs.spawn(world, "prefab.player", start.x, land.heightAt(start.x, start.z), start.z);
```
In each frame, before the world's systems:
```java
pieces.update(me.x, me.z);
```
And in `dispose()`: `pieces.dispose()`.

**6. Walk over an edge.** Press **F5**. Nothing should be seen or felt where one piece ends.

Everything about the panel is in the editor's page [Lands](editor/lands.md).

## 6. What comes and goes
A piece that is dropped takes its people, chests and enemies with it. When it comes back they are as in the map. So
**what must last is kept by the game**, not by the piece:
```java
private void came(PieceLoaded e) {
    int chest = e.level().find("chest-1");
    if (chest != World.NONE && flags.getBool("open.chest-1", false)) {
        showOpen(chest);
    }
}
```
- **Flags** (`WorldFlags`) for beacons, chests and fallen enemies. They are saved with the game.
- **Things that move from piece to piece**, such as the player and their car, belong to no piece: spawn them yourself.
  `demo-wilds` takes the parked car away 115 m from the player and brings it back at 95 m. Without ground under it, it
  would fall for ever.
- **Things seen from everywhere**, such as the ruin's tower and the beams of light, belong to no piece either.
- **Names must differ in the whole land,** not only in one map.

## 7. When there is no ground yet
| Question | Answer |
|---|---|
| Is this place loaded? | `pieces.isReady(x, z)` |
| How high is it there? | `land.heightAt(x, z)`: exact where loaded, else from the far view |
| Which of the two? | `land.isExact(x, z)` |

After a jump to a far place (a loaded save, a teleport) call `prime` there **before** you put the player down. Do the
same when `isReady` says no under the player's feet. It takes a moment, but nobody falls through the world.

## 8. Enemies that find their way
Navmeshes are not baked for lands. The game builds tiles round the player on its worker thread:
```java
NavMeshSettings walks = new NavMeshSettings();
NavMesh mesh = new NavMesh(walks, LandNavSource.bounds(land));
NavStreamer ways = new NavStreamer(mesh, new LandNavSource(assets, land, walks), new NavBuilds(walks), events);

ways.keepRadius = 100f;                                       // at least 36 m less than LandSettings.reach
ways.update(me.x, me.z);                                      // each frame, after pieces.update
```
An enemy or a script finds a way only where tiles are. For a far goal go from one near point to the next, as
`demo-wilds` does along its paths.

## 9. How far one sees
| `LandSettings` | Meaning | Usual |
|---|---|---|
| `reach` | pieces nearer than this are loaded | 160 m |
| `keep` | pieces farther than this are dropped; more than `reach`, so that nothing is loaded again and again at an edge | 200 m |
| `millis` | time for loading in one frame | 3 ms |
| `farView` | whether the rest is drawn | on |

- **Fog hides where the far view begins.** `env.wilds` starts it at 90 m and ends it at 700 m.
- **On a phone** a smaller `reach` is the first thing to try: `demo-wilds` offers 110, 160 and 240 m in its settings.
- **Faster than 25 m/s** (90 km/h) was not measured. Give it more `reach`.

## 10. What it costs
`demo-wilds` on a mid-range phone (RMX3461, release build, *Medium*), two minutes of each script, the middle one of three
rounds:

| Script | Pictures later than 20 ms | Longest | Memory |
|---|---|---|---|
| `drive`, 90 km/h round the road | 0.03% | 33 ms | 274 MB |
| `walk`, to all beacons, with fights | 0.26% | 50 ms | 226 MB |
| `far`, to and fro over the same edges | 0.01% | 34 ms | 243 MB |

On the desktop (RTX 4070) no picture was later than 20 ms, except for one of 30 ms. The land's files are 1.9 MB.

In about 1 frame of 100 on the phone, loading takes longer than the 4 ms it was meant to. The picture is still in time,
because the rest of the frame leaves room. A game that draws more than `demo-wilds` has less of it.

`demo-coop` on the same phone, two people in one picture with 30 enemies: no picture was late, but the engine's own work
is 15 of the 16.7 ms.

Measure your own changes the same way. The phone must be unlocked:
```powershell
.\gradlew.bat :demos:demo-wilds:android:assembleRelease -q
```
```powershell
bash tools/dev-scripts/phone-wilds.sh drive
```

## 11. If something does not work
| What you see | Why |
|---|---|
| A second hero after a gamepad came back | you made one for `PlayerDeviceFound` |
| Two people move at once with one gamepad | a system still reads `context.input()` |
| The other parts of a split screen have no shadows | the sun's shadows are made round the first part's camera |
| The player falls through the ground after loading a save | they were put down before `prime` |
| A tower far away floats in the air | the land has no far view, or it is old: **Bake far view** |
| A chest is closed again when you come back | nothing in `PieceLoaded` opens it |
| An enemy stands still | its goal lies where no navmesh tile is, or `keepRadius` reaches past the loaded pieces |
| A crack between two pieces | **Check**, then **Mend edges** |

## 12. Known limits
- **One device.** There is no playing over a network.
- **Real gamepads were not tried**, neither on Windows nor on Android.
- **Lands go up to 2 × 2 km.** The size of the pieces cannot be changed later.
- **No caves and no overhangs** in the ground; build them from models.
- **Trees far away are not in the far view.** They come with their pieces.
- **People in pieces that are not loaded stand still**; the game does not go on there.
