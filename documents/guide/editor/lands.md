# Lands
A country of up to 2 x 2 km, made of square maps that a game loads round the player. Each piece is a map of its own
with its own ground; in the game nobody sees where one ends.

![The ground of nine pieces with a hill where four of them meet, and the Land panel](img/land-ground.png)

## Make one
A small one of 4 x 4 pieces, with a hill over the point where four of them meet:

1. Press **New land** in *Open*. Name it `isle`, with 4 and 4 pieces of 64 m, hills of 3 m, and an environment.
2. **Create.** All 16 maps are written at once, and the one in the middle opens. *Land* stands beside *Hierarchy* and
   shows all pieces from above.
3. Click a piece near the middle there, and press **Ground here**. The ground of it and of the eight round it is open.
4. Choose **Raise**, a brush of 40 m, and draw over a corner where four pieces meet. The four get an orange dot: they
   have changes. **Ctrl + Z** takes the hill away in all four, **Ctrl + Shift + Z** brings it back.
5. **Ctrl + S** saves all of them, or none if one cannot be written.
6. **Bake far view.** The red corners go. **F5** plays the piece where you look.

*Height picture...* in the dialog makes the ground from a greyscale PNG or a 16-bit RAW over the whole land: black is
the lowest height, white the highest. The picture is cut into the pieces.

| Piece | Good for |
|---|---|
| 64 m | phones with little memory, many things on little ground |
| **128 m** | walking and driving; what the engine was measured with |
| 256 m | wide empty country |

The size of the pieces cannot be changed later.

## The Land panel
| What you see | What it means |
|---|---|
| Yellow frame | the open map |
| Blue frames | pieces whose ground is open |
| White frame | the piece you clicked |
| Orange dot | changes that are not saved |
| Red corner | the far view shows older heights |
| Dark square | there is no piece |

A double click opens a piece: its map, or its ground if ground is open.

| Button | What it does |
|---|---|
| Ground here | opens the ground of the piece and those round it |
| Open map | opens the piece with its objects |
| Bake far view | makes what is seen of pieces that are too far away to be loaded |
| Check | names edges that do not meet, pieces that do not fit, and objects outside of theirs |
| Mend edges | brings edges that do not meet to the middle between them; shown after a check that found some. No undo |
| Show neighbours | the pieces round the open map, to be seen but not changed |
| Give objects to neighbours | objects that you moved out of the piece go into the map they stand in. Both maps are saved |
| Make a piece here | on a dark square: a new piece whose edges fit its neighbours |

*Bake*, *Mend*, *Give* and *Make* work with the files, so they wait until all pieces are saved.

## Ground
Everything in [Terrain](terrain.md) works over the edges: brushes, stamps, rain, paths, water, grass and trees.
**Tab** goes from a piece's map to the ground round it and back.

- **Layers, trees and grass kinds belong to the whole land.** A new colour of the grass changes every piece. Renaming,
  removing or changing the order needs all pieces open, which only a land of up to 3 x 3 has.
- **Painted objects** go into the piece the ground was opened from.
- **Lakes and paths** may lie in several pieces. Open the ground where they begin to change them. They end at the
  edge of the nine open pieces; go on from there with the ground of a piece further on.
- The ground is open at one place at a time. Save before you go to another.

## In a game
The maps are ordinary ones, in the groups `land.<name>.<x>-<z>` of the manifest. A game loads them round the player:
```java
Land land = Land.read(context.assets(), "land.isle");
LandStreamer streamer = new LandStreamer(world, context.events(), land, loader, new LandSettings());
streamer.prime(player.x, player.z);                          // behind the loading picture
streamer.update(player.x, player.z);                         // in every frame
```
Navmeshes are not baked for lands: `LandNavSource` lets the game build them round the player while it plays.

`gradlew bakeLand -Pgame=<folder>` makes the far views of all lands of a game anew, those that changed. Bake a new land
once in the editor first.

## When something is wrong
| What you see | Why |
|---|---|
| A crack between two pieces | one of them was changed as a single terrain or by another program; **Check**, then **Mend edges** |
| The hills in the distance jump when you come near | the far view is old: **Bake far view** |
| New colours are not seen far away | painting gives no red corner; bake after painting |
| An object is gone when you come near | it stands in another piece than its map: **Check**, then **Give objects to neighbours** |
| "Save all pieces first" | a piece or the ground has changes; **Save all** |
