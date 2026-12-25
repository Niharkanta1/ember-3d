# From the editor to the code

One or two clicks from what you see in the editor to its Java code or its file, in the code editor you use.

![The player's Health with its buttons Code and Uses, and the list of the code that uses it](img/code-uses.png)

## A value or code?
Most of what a prefab does is a value. **To change the player's health, no code is needed:** open the prefab, open
`Health` in the **Components** panel, change `max`, press **Ctrl + S**.

For what the values cannot say, each open component has two small buttons, also in its header's right click menu:

| Button | What it does |
|---|---|
| **Code** | Opens the component's Java class in your code editor |
| **Uses** | Lists the code that uses the class, in the panel **Uses** beside the log |

## Change what the code does
**Example:** what happens in the first-person demo when the player is hurt.
1. Open `prefab.depot-player` and its `Health`. Press **Uses**.
2. Click a line, such as `LevelPlay.java:508`. Your code editor opens the repository with the cursor on that line.
3. Change it and save.
4. Back in Ember3D's editor press **Ctrl + R**. It builds and loads the new code
   ([what stays](projects.md#change-code-while-the-editor-is-open)).
5. If there is a mistake, the **Build** panel comes to the front. Scroll up to the line with `error:` and click the file.

| Group in Uses | What is in it | After a change |
|---|---|---|
| **This game's code** | The project's own Java files | **Ctrl + R** |
| **Shared code** | Modules it shares with other games, such as `fps-common`; a change shows in those too | **Ctrl + R** |
| **Engine and kits**, closed at first | `ember-*` and `kits/` | Close the editor and start it again |

- **The filter** narrows the list, by file name or by what is in the line.
- **Uses finds the class by its name.** Code that reaches it only through another class is not listed. In your code
  editor, *Find all references* on the opened class is exact.

## Everything else that opens
| Where | What |
|---|---|
| **File > Open in code editor**, or right click a tab | The file you edit, as text |
| Right click in the **Open** panel or the [asset browser](assets.md) | Any asset that is text: maps, prefabs, materials, shaders, `.gltf` |
| **Project > Open code** | The whole repository |
| **Build** panel, an error in the **Scene** or **Game** panel, the **Log** | Click the file name; it opens at the line that follows it |
| Asset browser > **Where it is used...** | The panel **Uses** with the files and the code that name the asset |

A file you change as text is [taken over](saving.md) by the editor when you save it there.

## Choose the code editor
The first one found is used: VS Code, then IntelliJ IDEA, then Android Studio. **Project > Code editor...** shows those
on your computer and chooses another:
- **Choose a program...** takes any `.exe`. Tell it the place with `{file}`, `{line}` and `{folder}` (the repository); for
  Notepad++ that is `-n{line} {file}`.
- **The program your computer has for each kind of file** opens the file, but not at a line.

The choice is yours alone: it is kept in your user folder ([workspace.json](workspace.md#where-it-is-kept)) and never read from a project.

## If something does not work
| You see | Reason and remedy |
|---|---|
| **Code** and **Uses** are grey | Rest the mouse on them. The class comes from a library, or the Java files are still being read, which takes less than a second |
| "... is not at ... any more" | The program was moved or removed. Choose it again |
| VS Code opens a second window | The repository was not open in the first. Open its folder there once |
| A change in a kit does nothing | Close the editor and start it again; Ctrl + R builds only the game |
