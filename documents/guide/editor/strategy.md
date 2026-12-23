# Strategy maps

A map for a strategy game is ground, two start places, a main house for each side, and trees and gold. All of them are
prefabs that you put down; nothing has to be programmed.

**To try it:** open the project `demo-strategy`. Its maps are `fords` (96 m, a river with two crossings) and `pass`
(128 m, a ridge in the middle).

![Twin Fords with one more place for gold, put there by hand](img/strategy-map.png)

## 1. Make a map
1. **New terrain**, then shape it ([Terrain](terrain.md)). It has to be a square with its middle at 0, 0.
2. **New map**, and put the terrain into it.
3. With **Shift+A**, add for each side a `prefab.start` and a `prefab.keep` at the same place. Then in the Object panel:

| Object | Value | What it says |
|---|---|---|
| start | `StartPlace.team` | 1 is the player, 2 the computer. The camera begins here |
| keep | `Team.id` | The same number as its start place |

4. Add `prefab.gold`, `prefab.tree-oak` and `prefab.tree-pine`. How much is in one is `ResourceNode.left`: 1200 for
   gold and 120 for a tree, and you can change it for a single one.
5. **Save**.

**Where to put what**
- **Main house:** its middle at a half metre, such as -28.5. Buildings stand on cells of 1 m, and one with an uneven
  number of cells has its middle in a cell.
- **Room to build:** level ground for about 13 m round the main house. Buildings do not stand on steep ground.
- **Gold:** the nearest about 12 m from the main house, one or two more on the way to the other side.
- **The rim:** nobody walks on the outer 4 m.
- **Water** up to 0.45 m deep can be waded through; deeper water stops everybody, and so does ground steeper than 38°.
- **Fair:** give both sides the same. The demo's maps are the same when turned round their middle.

Other buildings can stand on the map from the start as well: put down their prefab and set `Team.id`.

## 2. Play it
**F5** plays the open map at once, against a good opponent, also before you have saved. The menu of the game offers only
the demo's own two maps; the list is in `Menus`.

## 3. Prices, times and strength
They are not in the maps but in files that you change with any text editor, in `demos/demo-strategy/core/assets/rules`:

| File | What is in it |
|---|---|
| `buildings.json` | Size, price, seconds, what each building makes, stores and needs |
| `units.json` | Price, seconds and room of the units |
| `damage.json` | How much each weapon does against each armour |
| `plan.json` | What the computer builds, in this order, and its army |

Health, speed, damage and sight are in the prefabs of the units and buildings.

## 4. The demo's own maps
`fords` and `pass` are made by `make_maps.py`, which **writes them again from the start**: what you changed in them by
hand is gone if you run it. Keep your own maps under other names, or change the script.

## If something does not work
| It says or shows | Do this |
|---|---|
| `The map has no StartPlace of team ...` | Add a `prefab.start` and set its `StartPlace.team` |
| the match is over after a second | A side has no main house: add a `prefab.keep` with its `Team.id` |
| a main house in white | Its `Team.id` is still 0: set 1 or 2 |
| workers do not get to the gold | It lies in deep water, on a steep place or on the rim |
