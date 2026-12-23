# Colony maps

A map for a colony game is ground, two places, the first buildings, and trees and stones. All of them are prefabs that
you put down; nothing has to be programmed.

**To try it:** open the project `demo-sim`. Its map is `valley` (96 m, hills around, a road that leads into it, a lake).

![The valley with one more field, put there by hand](img/colony-map.png)

Trees and fields are white here: the game gives them the colours of the season.

## 1. Make a map
1. **New terrain**, then shape it ([Terrain](terrain.md)). It has to be a square with its middle at 0, 0. Hills at the
   rim should stay below 6 m, or they stand before the camera.
2. **New map**, and put the terrain into it.
3. With **Shift+A**, add two `prefab.start`. In the Object panel, set `StartPlace.team`: **1** is the middle of the
   village, where eight people and the camera begin; **2** is where new people arrive, such as the end of a road.
4. Add the first buildings around place 1: at least a `prefab.store`, for people eat there. The demo has two houses, a
   kitchen, a well, a lantern and two fields besides.
5. Add `prefab.tree-birch`, `prefab.tree-pine` and `prefab.stone`. How much is in one is `ResourceNode.left`: 24 for a
   tree and 240 for stones.
6. **Save**.

**Where to put what**
- **Buildings** stand on cells of 1 m. One with an uneven number of cells (house, 3) has its middle at a half metre,
  such as 4.5; one with an even number (field, 4) at a whole one.
- **Doors** are on the side of +Z. Leave 1 m or more between buildings, for people walk there.
- **Trees** in groups of twenty and more, up to 17 m from where a woodcutter is to stand; they grow again after eight
  days. Stones do not come again: 2000 are enough for two years.
- **Room to build:** level ground for about 20 m round the village.

## 2. Play it
**F5** plays the open map at once, also before you have saved. The game's own menu always takes `map.valley`; the name
is `SimDemo.MAP`.

## 3. Prices, times and needs
They are in files that you change with any text editor, in `demos/demo-sim/core/assets/rules`:

| File | What is in it |
|---|---|
| `buildings.json` | Size, price, seconds, what is needed first, how much a store holds |
| `work.json` | What a meal gives, and the recipes: what goes in, what comes out, seconds |

In the prefabs of the buildings:

| Value | What it says |
|---|---|
| `Workplace.recipe`, `places` | What is made there, and how many people work at once |
| `Comfort.need`, `places`, `perHour` | `REST` for beds or `JOY`, for how many, and how much an hour gives (1 is all) |

The length of a day and a season, how many people come and the goal are in the class `Valley`.

## 4. The demo's own map
`valley` is made by `make_valley.py`, which **writes it again from the start**: what you changed in it by hand is
gone if you run it. Keep your own maps under other names, or change the script.

## If something does not work
| It says or shows | Do this |
|---|---|
| `The map has no StartPlace of team ...` | Add a `prefab.start` and set its `StartPlace.team` |
| people are hungry although there is food | It lies in no store: add a `prefab.store` |
| a building stands half a metre beside its place | Its middle was not on a cell: see "Where to put what" |
| "Nobody works here" | All are busy with work of a higher number, or nobody can get there |
