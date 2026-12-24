# Light and reflections from around

In a **semirealistic** game, metal and wet things reflect the sky, and shade has the sky's colour. In a room that is
wrong: there the walls should be reflected, and the light in the shade should be the room's. A **reflection probe** does
that. It is a box. From its middle it takes a picture all around, and things in the box are lit by it and reflect it.

![A probe in the yard's cave, with its box and the chrome ball](img/reflection-probe.png)

## Put a probe into a room
1. Open the map. Press **Shift + A**, choose **(reflection probe)** and click into the middle of the room. **Escape** ends
   placing.
2. Drag the **orange dots** until the sides of the violet box are at the walls. A wall's reflection stands where the
   box's side is.
3. Look at the **chrome ball** in the middle: it shows what things in the box reflect. The game has no ball. The box
   **Chrome ball** in the **Object** panel takes it away.

The picture is taken again with each change you make here, so the ball is always right. When a roof is in the way, select it
and press **H** to hide it. Bring it back (**Edit > Show all**) before you take the picture into a file.

| Value | What it does |
|---|---|
| **size** | The box, from side to side |
| **margin** | Over how many metres it changes to the next box or the sky, half of them outside |
| **intensity** | Times its light and reflections |
| **picture** | The file with the picture. Empty: the game takes it when it loads the map |

## Take its picture into a file
1. Select the probe and press **Take its picture**.
2. The file `probes/<map>-<object>.probe.hdr` is written, and the probe names it. **Ctrl + S** saves the map.
3. After you changed the room, press it again: the same file is written anew.

Without a file the game takes the picture while it loads the map, which is up to 30 ms for each probe. With a file it
reads it. Clear **picture** to go back to that.

## Good to know
- **A thing uses the probe that its middle is in.** A wall between two rooms should be two models, one for each side.
- **Of two boxes the smaller one counts**: a box for the whole house can have a box for the cellar in it.
- **People and particles are not in the picture**, and nothing in it moves.
- **Cartoon materials** do not use it: they keep the two colours of the environment.
- **In a low poly game** probes do nothing; the panel then says **SEMIREALISTIC only**.

## A photo as the sky
A `.hdr` picture has light brighter than white, so its lamps and windows light the scene. Import one like any picture
and choose it as the **picture** of the environment's sky. When the file is damaged, the log names it and the game draws
a plain sky in its place.

An environment without a sky but with **light without a sun**, such as a cave's, keeps its two colours.
