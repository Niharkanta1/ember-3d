# Navigation

The **navmesh** is the ground on which guards and other characters find their way. The *Navigation* panel makes it from
a map, shows it, tries ways on it, and keeps it in a file for the game. How a game uses one is in
[Navmeshes](../06-navmeshes.md).

`demo-editor` has three levels to look at: a house with a cellar, a crypt and a valley. Each has its navmesh.

## Making one
1. Open a map and choose **Window > Navigation**.
2. Press **Build**. The mesh lies over the scene in blue; **Show** hides it. You can go on working while it is built.
3. Press **Test a way: Click two points** and click where a walker begins and where it wants to go. The way is drawn in
   green, with its length. *No way there* shows the nearest place it can reach.
4. Save the map, then press **Bake**. This writes the mesh beside the map, for example `maps/house.navmesh`, and names
   it in `manifest.json` and `nav/bake.json`.

![The navmesh of a house with a way up its stairs](img/navigation.png)

The mesh is made of what has a collider in the map, of its tile maps and of its terrain. Prefabs are left out, since
they may move: give those that stand in the way a `MeshObstacle` component, and they are cut out while the game runs.

**Out of date.** When the map, a tile map or a terrain changes after baking, the panel says *the baked mesh is out of
date*. Bake again. `gradlew bakeNavMeshes` bakes all of a project's meshes at once.

Pieces of a [land](lands.md) need no baked mesh: the game builds it round the player.

## Who walks
Under **Who walks, and how fine**. The values hold for all maps of the project and are written with **Bake**.

| Value | What it means |
|---|---|
| radius, height | The walker's size. A door must be wider than twice the radius |
| step | How high a step it takes |
| slope | The steepest ground it walks on, in degrees |
| cell | How fine the mesh is. 0.2 m suits houses; larger cells are faster and lose narrow doors |
| cell height | About half the step at most |
| tile | The size of the pieces that can be built again while the game runs; 0 makes one piece |

**Stairs that are not climbed.** The step must be at least twice the height of one stair. For stairs of 0.25 m, take a
step of 0.5 and a cell height of 0.1. With less, some stairs work and others do not, depending on which way they turn.

## Links
A link joins two places that have no ground between them: a jump, a drop, a ladder.
1. Choose its kind, and **both ways** if it can be used back.
2. Press **New link**, then click both ends in the scene. The link is an object of the map; Undo takes it away.
3. **start** and **end** beside a link in the list move that end to the next click. Esc stops.
4. Build or bake again to use it.

**Found by itself.** Tick **Find jumps and drops** and build: the panel then looks along the edges of the mesh and shows
what it finds in pink. Your own links win over them. The three numbers hold for the map and are written with **Bake**:

| Value | What it means |
|---|---|
| deepest drop | How far down a walker may drop |
| widest gap | From rim to rim. The walker's jump must reach about 1.4 m further |
| highest jump | How much higher the far side may be |

Allow only what your walkers can do. Ladders and doors are never found, set those yourself.

What a character does on a link is the game's: see [Navmeshes](../06-navmeshes.md).

## When something is wrong

| What you see | What to do |
|---|---|
| *Nothing to walk on* | Give the floor a collider, or use a tile map or a terrain |
| A door is closed in the mesh | Make the radius or the cell smaller |
| The way ends at the stairs | See *Stairs that are not climbed* above |
| **Bake** is grey | Save the map first |
| A walker jumps short of a pink link | Make the widest gap or the highest jump smaller, or its jump stronger |
| A walker gets stuck at a barrel | Give the barrel's prefab a `MeshObstacle` a little larger than the barrel |
