# The editor: requirements (Phase 7)

> Status: **Approved** 2026-12-22 by the developer's answers in section 11, which are worked into the text. The
> software requirements specification (SRS) that ADR3-003 asks for; the decisions behind it are in
> `adr/ADR3-014-EDITOR.md`. Each task gets its own spec (F3-102 and on), approved before its code.

## 1. Purpose
The roadmap asks for "a professional, integrated 3D editor with the ease of Unity or Godot", with a tile builder, a
dungeon builder and a terrain builder. It comes before the FPS, the RPG and the later genres, so that their worlds are
made in it.

**The user** is the developer of an Ember3D game: knows the game's prefabs and components, writes Java, and models in
Blender. The editor is for putting worlds together, not for modelling, animating or programming; greybox shapes for levels
are the exception (section 5.15).

**Success**, measured at the phase's end:
1. A level of each kind (tiles, a dungeon, a terrain) is built in the editor, saved, and played from it, on desktop and
   on the phone.
2. The developer builds a small tile level with the guide chapter beside them, without editing a file by hand.
3. No change is lost: not by a crash, a closed window or a file changed outside.

## 2. What exists and what is missing
Phase 4b built the first part (guide chapter 04b), and Phase 5b added hand-made places.

| Area | Today | Missing |
|---|---|---|
| Program | F2 over each running game; loose panels, places forgotten at exit | A program of the engine that opens any game or demo; docked panels, a remembered layout |
| Scene view | Free camera, grid, outlines, picking by boxes | Several views, exact picking, box selection, hiding and locking |
| Handles | Move, rotate, scale, with snapping, several objects | Snapping to surfaces and to other objects |
| Hierarchy | One flat list of a map's objects | Groups and parents, searching by kind |
| Inspector | Every registered component, defaults, overrides, asset pickers | Several objects at once, units, ranges and help on fields |
| Prefabs | Made, changed, saved; **one entity each** | Children, such as a lamp with its post and its light |
| Assets | A list of IDs with a filter | Folders, thumbnails, importing, "where is this used" |
| Undo | 200 steps for the open file, whole states of the map | Steps small enough for terrain, undo across files, recovery |
| Play | F5 saves the map and plays it | Pausing and single steps, playing from here, returning to the same place |
| Worlds | Objects, rooms, hand-made places | Tiles, dungeons, terrain |

What the engine has already and the builders use: room modules and the seeded sector generator, generated ground with
its `ember.ground` shader, instanced grass, planned trees, `ember.water`, physics height fields, navmeshes from levels
and maps, hot reload.

## 3. Scope
**In:** the editor's core, the three builders, a shader graph, a full particle system with its
editor, what the games need at run time to load their results, a demo and the guide chapter.

**Out of this phase:**
- Modelling, UVs, rigging and animation: Blender. **Changed 2026-12-26 (the developer, F3-170):** simple level shapes
  for greyboxing are made in the editor (section 5.15); characters, props, UVs by hand, rigging and animation are not.
- Visual scripting.
- Caves and overhangs in terrain. Tiles or models stand in for them.
- Terrain streamed over kilometres. **Changed 2026-12-28 (F3-184):** lands of up to 2 x 2 km, section 5.16.
- Editing on a phone, working together on one file at the same time, and plug-ins by others.
- UI screens, dialogue and timelines.

## 4. Terms
- **Project:** a game or demo the editor can open: its assets, its components and how its maps are played.
- **Map:** `maps/<name>.map.json`, a list of placed objects over an optional glTF base (F3-057).
- **Tile set:** models that fit on one grid, with rules that say which stands beside which.
- **Tile map:** cells of a tile set, in storeys, drawn as part of a map.
- **Terrain:** one height for each point of a square grid, with painted layers, water, grass and trees.
- **Brush:** a round or square area under the pointer with a size, a strength and a soft edge.

## 5. Requirements
**Must** is needed for the phase's exit gate. **Should** is expected and dropped only with the developer's word.
**Could** is done if it is cheap when its neighbours are built.

### 5.1 Workspace
| ID | Requirement | Priority |
|---|---|---|
| ED-001 | The editor is a desktop program of the engine. It opens any game or demo of the repository as a project, and shows that project's own components, shaders and assets | Must |
| ED-002 | A start page lists the projects, the last opened first; opening one builds it if needed and brings back its last files. A command line option opens a project at once | Must |
| ED-009 | Changed Java code of the open project is taken over by one command, with the open files, view and undo steps kept | Must |
| ED-010 | An error in the project's code stops playing or loading with a message; the editor and unsaved work stay | Must |
| ED-011 | A new project is made from the start page (`tools/new-game`) | Could |
| ED-012 | Files to open are grouped by kind, folder and name, with the last used first; projects by games and demos (added 2026-12-22) | Must |
| ED-013 | A project opens in the scene, with its last files or its start map; the game runs only when asked (added 2026-12-22) | Must |
| ED-014 | A component's Java class, and the code that uses the component, open from the component (F3-168, added 2026-12-25) | Must |
| ED-015 | Every open file and every asset that is text opens in the user's code editor (F3-168) | Must |
| ED-016 | A place in code that the editor names (build errors, the log, a game's error, uses) opens at its line (F3-168) | Must |
| ED-017 | The user chooses the code editor; an installed one is found without asking (F3-168) | Should |
| ED-003 | Panels are docked round the scene view, can be moved, stacked, closed and opened, and stay so between runs; one command brings the first layout back | Must |
| ED-004 | A menu bar and a toolbar reach every command; each shows its key and a tooltip | Must |
| ED-005 | Several files are open as tabs, each with its own undo steps and a mark for unsaved changes | Must |
| ED-006 | A log panel shows warnings and errors, and a click selects the object or file they name | Should |
| ED-007 | A command search (F3, as in Blender) finds commands, assets and objects by name | Should |
| ED-008 | Keys are listed in one place and can be changed | Could |

### 5.2 Scene view
| ID | Requirement | Priority |
|---|---|---|
| ED-020 | The view shows what the game shows: its materials, lights, shadows and post effects | Must |
| ED-021 | A click picks what is seen under the pointer, by the model's triangles | Must |
| ED-022 | A dragged box selects many objects | Must |
| ED-023 | Objects can be hidden and locked in the editor, with no effect in the game | Must |
| ED-024 | Placing and moving snap to a grid, to the surface under the pointer (turned to its slope if wanted), and to other objects' corners | Must |
| ED-025 | Views from the top, the front and the side without perspective | Must |
| ED-026 | Overlays that can be switched: colliders, bodies, navmesh, lights' ranges, triggers | Should |
| ED-027 | A ruler, and a figure of the player's size to compare with | Could |
| ED-028 | The scene view is moved about in, and objects are selected, moved, turned and scaled, with **Blender's default keys and mouse** (table below) | Must |
| ED-029 | A transform started by a key follows the pointer, takes an axis and a typed number, shows its values, and is taken with a click or Enter and dropped with a right click or Esc | Must |
| ED-030 | A thing that is placed or moved stops where it touches others, and slides along them | Must |
| ED-031 | It rests with its side, not its origin, on the floor, wall or ceiling under the pointer | Must |
| ED-032 | Near another thing it snaps flush to its sides, its edges and its middle, with lines that show to what | Must |
| ED-033 | Selected things are pushed along an axis until they touch | Should |
| ED-034 | Things that stand in each other are shown and listed | Should |

ED-030 to 034 were raised and approved on 2026-12-26 (F3-169).

**Blender's keys in the scene view** (the developer, 2026-12-22). They replace Phase 4b's (W, E, R and flying with the
right mouse button):

| Keys | Do |
|---|---|
| Middle mouse; with Shift; with Ctrl, or the wheel | Orbit; pan; zoom |
| Numpad 1, 3, 7; with Ctrl | Front, right, top; the opposite side |
| Numpad 5; 0 | Perspective on and off; the game's camera |
| Numpad . ; Home | Show the selection; show everything |
| Shift + ` | Fly with W A S D, Q, E |
| Click; Shift + click; B; A; Alt + A | Select; add or remove; box; all; none |
| G, R, S | Move, rotate, scale |
| then X, Y, Z; twice; with Shift | Along that world axis; the object's own axis; the plane without it |
| then a number; Ctrl; Shift | Exactly so much; snapping; finer |
| Alt + G, R, S | Take back the position, rotation, scale |
| Shift + D; Shift + A | Duplicate and move; add |
| X or Delete | Delete |
| H; Alt + H; Shift + H | Hide; show all; hide the others |
| Ctrl + P; Alt + P | Set the parent; clear it |
| N; T | The object's panel; the toolbar |
| Ctrl + Z; Ctrl + Shift + Z | Undo; redo |

**One difference:** the keys name Ember's axes, where Y is up and Z is forward; in Blender Z is up. So G, Y lifts an
object. Numpad 7 is still the view from above. Handles for the mouse stay beside the keys. The builders' brushes use F
for the size and Shift + F for the strength, as Blender's sculpting does.

### 5.3 Hierarchy, inspector and prefabs
| ID | Requirement | Priority |
|---|---|---|
| ED-040 | Objects can be grouped and have parents; moving a parent moves its children. The map file keeps this, and games load it | Must |
| ED-041 | The hierarchy shows tiles, terrain, rooms and the base beside the objects, with a filter by name and kind | Must |
| ED-042 | The inspector changes a field of several selected objects at once and shows where they differ | Must |
| ED-043 | Fields can carry a unit, a range and a line of help, given in Java beside the component | Should |
| ED-044 | A prefab can have children with components of their own; a map can override values of a child | Must |
| ED-045 | Objects in a map can be turned into a prefab, and a prefab's overrides applied to it or taken back | Must |
| ED-046 | A prefab can contain other prefabs | Should |
| ED-047 | Copy and paste between maps | Must |

Files of today's prefabs and maps keep loading unchanged (section 7).

### 5.4 Assets
| ID | Requirement | Priority |
|---|---|---|
| ED-060 | An asset browser shows folders, thumbnails of models, prefabs and textures, and a search by name and type | Must |
| ED-061 | Dragging an asset into the view places it; dragging it onto a field sets the field | Must |
| ED-062 | A file dropped into the browser is copied into the game's assets and gets its ID, with a check of what the engine can read | Should |
| ED-067 | FBX and OBJ files are turned into glTF on import by the Blender installed on the PC, one file or a folder, with scale and textures put right | Must |
| ED-063 | Renaming or deleting an asset lists the files that use it first, and a rename changes them | Should |
| ED-064 | Material values and textures are changed with a live preview and saved | Should |
| ED-066 | Models are measured on import: size in metres, triangles, materials, missing textures | Could |

### 5.5 Undo, saving and recovery
| ID | Requirement | Priority |
|---|---|---|
| ED-080 | Every change of a file can be undone and redone, builders included; one drag or one brush stroke is one step | Must |
| ED-081 | At least 200 steps for each open file, within 256 MB for all of them | Must |
| ED-082 | Saving writes a new file and then swaps it in, so a crash leaves the old or the new one, never half of one | Must |
| ED-083 | Unsaved work is copied aside every minute and offered after a crash | Must |
| ED-084 | A file changed outside is taken over when nothing is unsaved, and asked about otherwise | Must |
| ED-085 | Saved text files differ in git only where something changed, one object to a line | Must |

### 5.6 Play mode
| ID | Requirement | Priority |
|---|---|---|
| ED-100 | One key plays the open map in the game; the same key goes back to the same view, selection and undo steps | Must |
| ED-101 | Playing can be paused and stepped, and objects looked at and changed while it runs. Changes made while playing are not saved | Must |
| ED-102 | A map can be played with unsaved changes, without saving | Should |
| ED-103 | Play from the place under the camera | Should |
| ED-104 | Values found while playing can be copied back to the map by a command | Could |
| ED-105 | One button builds, installs and starts the game, or the open map, on a connected phone or running emulator (was a Could; raised 2026-12-22) | Must |
| ED-106 | The whole game can be played from its first scene (added 2026-12-22, as 107 to 111) | Must |
| ED-107 | The scene can be looked at and edited while the game runs; an exception in the game leaves it as it is | Must |
| ED-108 | The game's window follows the game from scene to scene and names them; a command opens the played map | Should |
| ED-109 | A project has a start map, which can be played while another file is edited | Should |
| ED-110 | An object leads to another map and a place in it, chosen in the editor | Should |
| ED-111 | A check names exits whose map or place does not exist | Should |

### 5.7 Tile builder
| ID | Requirement | Priority |
|---|---|---|
| ED-120 | A tile set is a JSON file naming its cell size, storey height, models and rules; the editor makes and changes it with previews | Must |
| ED-121 | Tiles are painted, erased, filled, and drawn as lines and rectangles, and turned by quarter turns | Must |
| ED-122 | **Auto-tiling:** the user paints *floor* and *wall*; edges, inner and outer corners and ends choose themselves and follow later changes | Must |
| ED-123 | A chosen tile can be fixed by hand, and auto-tiling leaves it alone | Must |
| ED-124 | Storeys above each other, with stairs and ramps that join them; storeys above the one being edited are hidden | Must |
| ED-125 | Variants of a tile are chosen by weight, the same each time the map is loaded | Should |
| ED-126 | Tiles bring colliders or physics bodies, and are ground or walls for navmeshes | Must |
| ED-127 | A selection of cells can be copied, turned, and saved as a stamp to be used again | Should |
| ED-128 | Doors and windows sit in walls: the wall opens, and the door's prefab is placed | Should |

### 5.8 Dungeon builder
| ID | Requirement | Priority |
|---|---|---|
| ED-140 | By hand: rooms are drawn as rectangles or cell by cell, and joined by corridors, doors and stairs | Must |
| ED-141 | By seed: a layout is generated from rules (number and size of rooms, corridors' width, loops, storeys, roles such as start, boss and treasure) | Must |
| ED-142 | A generated layout becomes ordinary tiles and objects, edited by hand afterwards | Must |
| ED-143 | Rooms that are liked can be kept while the rest is generated again | Should |
| ED-144 | A check shows rooms that cannot be reached, keys behind their own doors, and rooms without a role that the rules ask for | Must |
| ED-145 | Rooms are filled from tables: enemies, loot and props by the room's role, seeded | Should |
| ED-146 | A game can call the same generator while it runs and gets the same dungeon for the same seed on every device | Must |
| ED-147 | A room can be a map or a glTF room made earlier (F3-035, F3-059) | Should |

### 5.9 Terrain builder
| ID | Requirement | Priority |
|---|---|---|
| ED-160 | A terrain is made with a size and a spacing of its points; up to 512 × 512 m at 1 m, heights in steps of 1 cm or finer | Must |
| ED-161 | Brushes: raise, lower, smooth, flatten to a height, set a height, noise, and ramp between two points | Must |
| ED-162 | Mountains, hills and valleys as stamps with a size, height, turn and seed; erosion that makes them look natural | Must; erosion Should |
| ED-163 | Heights can be read from and written to a 16-bit greyscale picture | Should |
| ED-164 | Layers (grass, rock, sand, path) are painted; at least 4 on a terrain; a rule may fill them by height and slope | Must |
| ED-165 | Prefabs are painted with a density, a mix, random turn and size, and limits of slope and height; each is an object that can be moved | Must |
| ED-166 | Grass is painted by density, and drawn as instances | Must |
| ED-167 | Trees are painted by kind and density and have colliders | Must |
| ED-168 | Water is placed as a flat sheet at a height, bounded by a shape or by the ground that rises out of it | Must |
| ED-169 | Holes in the terrain, for cellars and tunnels made of tiles or models | Should |
| ED-170 | Paths follow a line drawn on the terrain: the ground is levelled and the layer painted | Should |
| ED-171 | Terrain has collision for `ember-physics`, heights for the kit's characters, and is ground for navmeshes | Must |

Rivers that flow downhill are not asked for: the water shader draws level sheets.

### 5.10 Shader graph
| ID | Requirement | Priority |
|---|---|---|
| ED-200 | Nodes are joined into a surface shader: inputs (parameters, textures, UVs, position, normal, time), maths, noise, and outputs (colour, normal, roughness, glow, alpha, vertex offset) | Must |
| ED-201 | The graph writes an ordinary shader asset (ADR3-011), which games load without knowing the graph; the graph is kept in a file beside it | Must |
| ED-202 | The result is previewed on a ball, a cube or a model of the project while it is changed | Must |
| ED-203 | A mistake is shown at its node, and the last good shader stays in use | Must |
| ED-204 | Generated shaders keep the engine's lighting, shadows, fog and tiers, and run on OpenGL ES 3.0 | Must |
| ED-205 | Post effects as graphs: the picture, depth and time as inputs | Must |
| ED-206 | Groups of nodes saved to be used again | Could |

Hand-written shaders are not turned into graphs.

### 5.11 Particle system
Added 2026-12-22 at the developer's request ("a full fledged particle system including trails"); the details are
**proposed**. Today (F3-031, F3-074) an effect is one kind of camera-facing dot thrown from a point in a burst or a
steady stream, simulated on the CPU, plus weather round the camera. It cannot collide, start other effects, draw trails
or be edited in a tool.

**In games**
| ID | Requirement | Priority |
|---|---|---|
| ED-220 | An effect is made of several emitters with their own delay, length, loop and bursts, played, stopped and moved as one | Must |
| ED-221 | Particles start from a point, ball, half ball, cone, box, ring, line, or a model's surface, and move with their entity or stay in the world | Must |
| ED-222 | Curves and colour gradients over a particle's life for size, speed, turn, colour and alpha, with random ranges | Must |
| ED-223 | Forces: gravity, drag, wind, turbulence, swirl round an axis, pull to a point | Must |
| ED-224 | Drawn as camera-facing, stretched, flat on the ground or upright pictures, or as small models | Must |
| ED-225 | Animated pictures from a sheet of frames | Must |
| ED-226 | **Particle trails:** each particle draws a ribbon behind it, with its own width, colour and length over time | Must |
| ED-227 | **Trails of things:** a component draws a ribbon behind a moving entity or bone: bullets, dashes, tyres; and between two moving points of a blade: sword swings | Must |
| ED-228 | **Beams** between two points, straight or jagged: lasers, lightning | Should |
| ED-229 | Particles bounce, stop or die on the ground, colliders and physics bodies | Must |
| ED-230 | A particle's birth, hit or death starts another emitter, a decal or a sound | Must |
| ED-231 | Soft edges where particles meet the world, and alpha particles drawn from far to near | Must |
| ED-232 | Particles take the scene's light and fog; chosen ones are lights themselves, within the light limit | Should |
| ED-233 | Limits by quality tier; distant and unseen effects are simulated less or not at all; the least important end first when full | Must |
| ED-234 | Particles simulated on the GPU, for tens of thousands on desktop | Could |
| ED-235 | Effects and code of today work unchanged; a game step with running effects makes no garbage | Must |

**In the editor**
| ID | Requirement | Priority |
|---|---|---|
| ED-240 | An effect is made and changed with a live preview: play, pause, single steps, speed, a moving source for trails | Must |
| ED-241 | Emitters as a list with modules switched on and off; curves and gradients drawn with the mouse | Must |
| ED-242 | Effects are placed in maps and prefabs, and previewed there | Must |
| ED-243 | The preview shows particles alive, draw calls and milliseconds, with a warning over the phone's limit | Must |
| ED-244 | Ready effects to begin from: fire, smoke, sparks, explosion, muzzle flash, magic, dust, waterfall, sword swing, bullet trail, lightning | Must |

Proposed limits, measured in the first task: 2 000 particles and 30 trails in view within 2 ms of CPU a frame on the
phone; 20 000 particles and 200 trails within 2 ms on desktop.

### 5.12 Environment and post effects
Added 2026-12-22 at the developer's request; the details are **proposed**. Today sky, sun, ambient light, fog and
shadows are a file (`environments/<name>.env.json`, F3-072 and F3-073), and post effects are switched on in Java.

| ID | Requirement | Priority |
|---|---|---|
| ED-250 | An environment panel changes sky, sun, ambient light, distance and ground fog, shadows and exposure, contrast and saturation, seen at once and saved | Must |
| ED-251 | A map names its environment, chosen in the editor and seen there and in the game | Must |
| ED-252 | Point, spot and directional lights are placed as objects, with their range and cone shown, colour, strength, flicker and shadows | Must |
| ED-253 | **Post effects are a list in the environment:** added, ordered, switched on and off, with their values, and no Java | Must |
| ED-254 | Bloom that takes only what is bright, with a limit, strength and width; glow of chosen materials; vignette, colour grading, edges, pixelation, fade | Must |
| ED-255 | **Post effects of the game's own,** from a shader file or a graph (ED-205), appear in the same list with their parameters | Must |
| ED-256 | Areas in a map with an environment of their own, such as a cave or a swamp, blended over a distance | Should |
| ED-257 | A tier chooses which effects run; the panel shows each one's cost and what the phone leaves out | Must |
| ED-258 | A day and night cycle: environments on a line of time, blended | Could |

Depth of field, motion blur, SSAO, HDR tone mapping and image-based lighting stay in Phase 10 (desktop).

### 5.13 Viewports
Added 2026-12-22 at the developer's request; the details are **proposed**. The renderer draws one camera today.

| ID | Requirement | Priority |
|---|---|---|
| ED-270 | The editor shows one, two or four views of the open map, each with its own camera, direction and drawing (lit, unlit, wire) | Must |
| ED-271 | Selecting a camera shows its picture in a small view | Must |
| ED-272 | The game plays in a view of its own beside the scene view (F3-108; raised 2026-12-22) | Must |
| ED-273 | **In games:** several cameras draw one world, each to a part of the screen (split screen) | Should |
| ED-274 | **In games:** a camera draws into a texture that materials and the UI use: monitors, mirrors, portraits, a map from above | Should |
| ED-275 | Panels can be pulled out into windows of their own, on a second monitor | Could |

Each view draws the world again, so only the view under the pointer runs at full speed; the others follow changes. Split
screen and textures cost the same in a game: on the phone, one small extra view is the aim.

### 5.14 Navigation and rooms
| ID | Requirement | Priority |
|---|---|---|
| ED-180 | A map's navmesh, with its tiles and terrain, can be built and seen in the editor and baked with it | Should |
| ED-181 | `navLink`s are placed and moved by both ends | Should |
| ED-182 | Rooms for the world generator and hand-made places (04b, 05b) are edited as today, in the new program | Must |

### 5.15 Greybox
Raised and approved on 2026-12-26 (F3-170).
| ID | Requirement | Priority |
|---|---|---|
| ED-290 | Boxes, ramps, stairs, cylinders, arches and prisms are drawn in the scene with the mouse, in metres | Must |
| ED-291 | A room is drawn in one go: floor, walls and, if wanted, ceiling | Must |
| ED-292 | Walls get openings for doors and windows, which move with the wall and can be moved in it | Must |
| ED-293 | A shape's measures can be changed later, by handles and by numbers | Must |
| ED-294 | Faces, edges and corners can be moved; faces are pulled out, inset, cut and deleted | Must |
| ED-295 | Shapes are solid for physics, planar collision and navmeshes without another step | Must |
| ED-296 | Faces have materials; greybox materials show metres | Must |
| ED-297 | Shapes are ordinary objects of the map: groups, components, copies, undo | Must |
| ED-298 | A shape is replaced by a model or prefab at its place, or written as glTF for Blender | Must |
| ED-299 | The player's measures are at hand: how high it steps and jumps, how wide it is | Should |

### 5.16 Look, disk space and export
Ordered by the developer on 2026-12-26 (F3-171 to F3-173).
| ID | Requirement | Priority |
|---|---|---|
| ED-300 | The editor has several colour themes, light and dark, chosen in it and remembered | Must |
| ED-301 | Text can be read in every theme: a contrast of 4.5 to 1 | Must |
| ED-302 | Tools and objects have icons where the system has them | Should |
| ED-303 | Nothing has to be downloaded for the look | Must |
| ED-304 | The editor shows what takes disk space and cleans it with a button | Must |
| ED-305 | Old files that can be made again are removed when the editor closes; this can be switched off | Must |
| ED-306 | Cleaning never touches sources, unsaved work, exports or what the open editor needs | Must |
| ED-307 | A game is exported from the editor as a Windows program with an .exe that runs without Java | Must |
| ED-308 | A game is exported from the editor as an Android APK, and as a bundle for a store | Must |
| ED-309 | An export says where it is, how large it is, and what is missing before it can be published | Must |
| ED-310 | A new land is made from a size, or from a height picture that is cut into pieces | Must |
| ED-311 | An overview shows all pieces from above; a click opens one | Must |
| ED-312 | The neighbours of the open piece are seen in the scene view | Must |
| ED-313 | Brushes work over the edge into neighbours, and one undo takes all of it back | Must |
| ED-314 | One button makes the far view and the navmeshes of what has changed | Must |
| ED-315 | Checking finds edges that do not meet and things that reach over an edge | Must |

## 6. Quality
| ID | Requirement | Measured by |
|---|---|---|
| EQ-01 | 60 frames a second in the editor on the development PC, with 5 000 objects, or a terrain of 512 × 512 m | a scripted editor run |
| EQ-02 | A brush of 20 m changes what is seen within 33 ms | the same |
| EQ-03 | A map of 5 000 objects opens in 3 s and saves in 1 s | the same |
| EQ-04 | Playing starts within 3 s of the key, and comes back within 1 s. A project that is built already opens in 10 s | the same |
| EQ-05 | Nothing of the editor is in release or Android builds | the build's check |
| EQ-06 | Undo gives back exactly the same file, for every command | a test for each command |
| EQ-07 | Every requirement marked Must has a test without a window, or a scripted run | the specs |
| EQ-08 | Existing maps, prefabs, rooms and games load and play unchanged | the present tests and golden files |
| EQ-09 | Text is readable at Windows scales of 100 to 200% | by hand |

**On the phone,** what the editor makes must fit the low-poly tier. Spike S3-13 measured
the first two and both hold; the specs have the exact limits.

| | Proposed limit |
|---|---|
| A tile map of 10 000 cells | at most 60 draw calls in view, 1.5 ms of CPU a frame |
| A terrain of 256 × 256 m, with 4 layers | 60 frames a second with grass and water |
| Loading either, behind a loading screen | 5 s |
| Memory of a 512 × 512 m terrain | 32 MB |

## 7. Files
Each file has one writer (ADR3-013). Blender writes glTF; the editor writes everything below.

| File | Holds | Change |
|---|---|---|
| `maps/<name>.map.json` | objects; names its tile maps and terrain | parents added, a new version; older versions load |
| `prefabs/<name>.json` | components | children added; today's files are valid as they are |
| `tilesets/<name>.tileset.json` | models, cell size, rules | new |
| `tilemaps/<name>.tilemap.json` | cells, one row to a line, so git can merge them | new |
| `terrain/<name>.terrain` | heights and painted weights, binary with a version and a hash | new |
| `terrain/<name>.terrain.json` | size, layers, water, kinds of grass and trees | new |
| `effects/<name>.effect.json` | emitters, modules, trails | a new version; today's files load |
| `shaders/<name>.graph.json` | a shader graph, beside the shader it writes | new |
| The editor's layout and recovery copies | windows, last files | outside the assets, not in git |

The names are proposals; the specs settle them. A map is loaded with the same `LevelLoader` call as today, whatever it
contains.

## 8. Limits set by earlier decisions
- **Libraries:** only the registered ones. Docking, handles and drag and drop are in imgui-java 1.92.7.1, which is in
  use, as is its node editor for the shader graph. Nothing needs a download.
- **Modules:** a new desktop module, `ember-editor`, holds the editor. It may use every engine module and kit; none
  of them, and no game, depends on it. What games need at run time goes to `ember-core` and the kits, with no
  genre words in the core.
- **The Blender add-on** stays as it is, for shapes and for levels made there.
- **The sample assets** (`assests/prototype-synty`, 48 MB, from the developer) are Synty's. Synty's licence does not
  allow sharing its source files outside the team, and this repository is public. The folder and everything made from
  it (glTF, textures) are therefore kept out of git, and come into builds from the developer's PC only. What is in
  git, tests included, must work without them.
- **Generated ground** (Phase 5b) is not replaced. It is made by rules while playing; a terrain is made by hand.

## 9. Order of work
The task list with IDs is in `IMPLEMENTATION_PLAN.md`, Phase 7:
1. Two spikes: the editor program with docked panels and a loaded project, and tiles and terrain on the phone.
2. The core: program, workspace, undo and recovery, hierarchy, prefabs with children, assets, inspector, play mode.
3. Tiles: loading and drawing them, then the builder.
4. Dungeons: the generator, then the builder.
5. Terrain: loading and drawing it, sculpting, painting and water, then plants and prefabs.
6. Particles: the system, trails and beams, then their editor.
7. The shader graph.
8. The demo with one level of each kind, budgets, and guide chapter `07-editor.md`.

After step 3 the editor is already useful for the FPS (7b): tiles, prefabs with children and play mode.

## 10. Risks
- **It can grow without end.** Only what is listed here is built; anything else is a change of this document.
- **Prefabs with children** change what a prefab is: spawning, pools, saves and overrides all use it. It has a task of
  its own, before the builders depend on it.
- **Tiles in great number** may be too slow on the phone as single models. S3-13 compares merged meshes with instances.
- **Loading a project's code** into the editor's process is new here. S3-12 tries it before the first spec; the
  fallback is to start the editor again with the project's classes.
- **A hard crash of a native library** while playing takes the editor with it. Recovery (ED-083) limits the loss.
- **Two editors for a while:** F2 in the games stayed until the new program did all it does; it went with I3-1160. The
  F1 panels stay in the games.
- **Ease of use** is not proved by tests. The developer tries each step by hand before the next begins.

## 11. The developer's answers (2026-12-22)
1. **Inside the game or a separate application?** "Editor will be part of the engine, it will load the game or demos."
2. **How large is a terrain?** As proposed: up to 512 × 512 m on desktop, 256 × 256 m aimed at on the phone.
3. **Prefabs with children now?** As proposed: yes, in the core step.
4. **Dungeons in the editor or while playing?** As proposed: both, with one generator.
5. **A visual shader graph?** Yes (section 5.10).
6. **The sample levels' look?** The assets in `assests/prototype-synty`: the pack's building pieces of 1, 2 and 5 units
   (floors, walls, doors, stairs, ramps, roofs), props, trees and figures.
7. **Particles** (asked for later the same day): a full particle system with trails (section 5.11, its details
   proposed).
8. **Environment, post effects and viewports** (asked for later the same day): sections 5.12 and 5.13, details
   proposed.
