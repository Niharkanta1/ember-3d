# The workspace: panels, tabs, commands, keys and the log

![A map with a wall selected](img/look-ember.png)

Other pictures of this guide show the older look; the panels are the same.

## The window
| Part | What it is |
|---|---|
| Menu bar | Every command, with its key. Rest the mouse on one to read what it does |
| **Scene**, in the middle | The map or prefab you edit |
| **Game**, beside it while you play | The running game, with its own buttons ([Playing](play.md)); or [on a phone](play-on-device.md) |
| Tabs in the Scene | The open maps, prefabs and models. A dot means changes that are not saved |
| Toolbar in the Scene | The commands used most, as icons; rest the mouse on one for its name and key. A tinted one is switched on. The small bar over the picture has the snap steps |
| Left | **[Hierarchy](hierarchy.md)** and **Map** (or **Objects**), and **Open**. While the Game panel is chosen: **Entities** and **Time** |
| Right | What is selected: **Object**, **Components** or **Inspector**; and **Place**, to add things to a map |
| Below | **Log**, **Assets**, **Build**, and **Uses** once you [ask for it](code.md) |
| Status line | What the mouse does now, how many files are not saved, frames a second |

## Arrange it
- **Move a panel:** drag it by its tab. Blue squares show where it can go; beside another panel, or onto it as a tab.
- **Close it** with its cross. **Open it** in the *Window* menu, where a tick marks the open ones.
- **Text size:** Ctrl + = and Ctrl + -, from 80 to 200%; Ctrl + 0 is the size the display asks for.
- **Back to the start:** *Window > Reset layout* puts every panel back and opens the standard ones.

The panels, the text size and the size of the window are the same at the next start, for all projects.

## Colours and letters
![Graphite, Midnight, Forest and Daylight](img/look-themes.png)

1. Open *Window > Theme* and click a theme. There are six; **High contrast** is for tired eyes and bad screens.
2. Or press **F3** and type `theme`.

The editor uses your system's letters. Switch *Window > Letters of the system* off for the narrow ones of before. Icons come from Windows;
on macOS and Linux the toolbar has words.

## The Open panel
Everything you can edit is here in groups: **Recent** (the last 8), **Maps**, **Prefabs**, **Materials** and **Models**.
The number is how many files a group has.

![The groups of a game, and the same panel with a filter](img/open-groups.png)

1. Click a group to open or close it. The project remembers how you leave them.
2. Click a file to open it. Rest the mouse on it to see its whole ID and its file.
3. Type in **filter** to see only the names with those letters, with their groups open. Clear it, and the groups are as
   before.

- **Folders** in `prefabs/`, `models/` and so on are groups as well.
- **Three or more files that begin with the same word,** such as `prefab.item.scrap` and `prefab.item.shield-cell`,
  stand together under *item*. The tick beside the filter turns this off.
- **The start map** is what the project opens with. Right click a map and choose *Set as start map*.

## Several files at once
1. Choose a map, prefab or model in the **Open** panel. It gets a tab.
2. Choose another. The first one stays open, with its changes and its undo steps.
3. Click a tab, or press **Ctrl + Tab**, to go between them. Each remembers its own camera.
4. **Ctrl + S** saves the file in front, **Ctrl + Shift + S** all of them. **Ctrl + W** closes the tab, and asks first
   if it has changes.

Playing never asks and never saves: the files stay open. The editor asks about every file with changes when
you close the project or the window. The files of a project are open again when you open it next time. Undo steps do not
outlast the program. More in [Undo, saving and recovery](saving.md).

A model or glTF level has a tab too, but its test moves are lost when you leave it; the editor asks.

## Find anything: F3
Press **F3** and type a part of a name. It finds commands, objects of the open map, and assets.

![The search with one command found](img/workspace-search.png)

Up and Down choose, Enter does it, Escape closes. Grey entries cannot be done now.

## Keys
| Key | Does | Works |
|---|---|---|
| **F3** | Search | also while typing |
| **Ctrl + Tab**, **Ctrl + Shift + Tab** | Next file, previous file | also while typing |
| **Ctrl + S**, **Ctrl + Shift + S** | Save, save all | also while typing |
| **Ctrl + W** | Close file | also while typing |
| **Ctrl + R** | Reload changed code | everywhere |
| **F5** | Play the map, or stop | everywhere |
| **Shift + F5** | Play the whole game | everywhere |
| **Pause**, **.** | Pause the game; one step of it (in the Game panel) | everywhere |
| **Shift + F1** | The game gives the keys back | everywhere |
| **Ctrl + =**, **Ctrl + -**, **Ctrl + 0** | Larger, smaller, standard text | also while typing |
| G, R, S, B, the number pad ... | [Move, turn, scale, choose, look round](scene-view.md) | only with the mouse over the scene |
| **Ctrl + G**, **Ctrl + P**, **Alt + P** | [Group, set and clear the parent](hierarchy.md) | unless you type |
| **Ctrl + C**, **Ctrl + X**, **Ctrl + V** | Copy, cut and paste objects | unless you type |
| The others of [the scene view](scene-view.md) | Undo, duplicate, delete, hide ... | unless you type |

While the game runs and has the keyboard, only the keys that work everywhere are the editor's; the rest are the game's.

**Change a key:** *Window > Keys* lists every command. Click its key, then press the new one; Escape leaves it. **None**
takes the key away, **Standard** brings the first one back. A key that is taken is refused, with the name of its
command.

![The Keys panel](img/workspace-keys.png)

Keys go by their place on a US keyboard: on a German one, the key for Z is the one marked Y.

## The log
Choose how much it shows (**Errors**, **Warnings**, **Info**, **All**) and type to filter. An exception stays together
with its lines. **Copy** puts what is shown on the clipboard.

Underlined words can be clicked:
| Click | What happens |
|---|---|
| A map, prefab or model, such as `map.yard` | It opens in a tab |
| An object: `map.yard, object "crate-1"` | Its map opens, the object is selected and the camera goes to it |
| A file such as `Player.java:12` | It opens in [your code editor](code.md), at that line |
| Another asset | It opens in the program your computer uses for such files |

## Where it is kept
In `.ember3d/editor` in your user folder: `layout.ini` (panels), `workspace.json` (open panels, text size, window, code editor),
`open-files.json` (files of each project), `keys.json` (only the keys you changed), `marks.json`
(what is hidden and locked in each map), `projects.json` (last projects).
```json
{ "version": 1, "keys": { "scene.grid": ["Shift+G"], "file.close": [] } }
```
Deleting a file brings the standard back. One that cannot be read is renamed to `....broken`, with a warning in the log.

## If something does not work
| You see | Reason and remedy |
|---|---|
| A panel is gone | *Window* menu; or *Window > Reset layout* |
| G, R or S does nothing | The mouse is not over the scene, or a text field has the keyboard: click into the scene |
| Keys act in the game, not in the editor | The game has the keyboard. Press Shift + F1, or click the scene |
| "This panel failed: ..." | An error in that panel only. **Try again**, and report the lines in the log |
| Buttons are cut off in a side panel | Make the panel wider or the text smaller |
| A key you changed is not used | The log's warnings say why: another command has it |
