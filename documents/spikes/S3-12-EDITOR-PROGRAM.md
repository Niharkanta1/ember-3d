# S3-12 — Can one editor program load any game, in docked panels?

- Time box: one session
- Phase: 7
- Related spec/ADR: ADR3-014, `EDITOR_REQUIREMENTS.md` (ED-001, 002, 003, 009, 010, 060, EQ-09)

## Question
Can one desktop program load a game or demo, show it in the middle of docked panels, take over its changed code and go
to another project, without starting again?

## Approach
`demos/spike-s3-12`, throwaway, desktop only. The engine, the kits and the native libraries are on the program's class
path; a project's own classes are read from its `build/classes` by a class loader of their own. A scripted run does all
of this in one window and writes numbers and pictures:
1. **Load** demo-physics, demo-navmesh, demo-platformer3d (whose shared code is in a second folder), Tumble Valley and
   Ember Shooter, one after the other.
2. **Open a map** of a project in a scene of the editor's, with the project's components, without starting the game.
3. **Reload** one project after its code was changed, and ten times more; are the old classes let go?
4. **An error** in the project's code: does the program go on?
5. **Docking:** panels round the view, moved, saved and brought back; the view drawn at the panel's size and place, and
   the pointer in it right.
6. **Thumbnails** of models: cost each.
7. **Text** at 100, 150 and 200%.

Yes, if 1 to 5 work without changing an engine module, or with small changes that can be named.

## Out of scope
Editing, saving, Blender's keys, the start page, building a project from the program.

## Finding
- **Accepted** with the approval of F3-102, which builds on it (2026-12-22).
- **Answer: yes,** without a change to an engine module. The first choice of ADR3-014 works, so the fallback (starting
  the program again) is not needed.
- **Evidence** (run 2026-12-22 on the development PC, Windows 11; one run, median frames of some seconds):

| What | Result |
|---|---|
| The program from its start to its first frame | 0.8 to 1.4 s |
| Opening a project, to its first frame | 0.1 to 0.8 s; 1.7 s for the first one, with the physics library |
| Reloading demo-physics | 0.20 to 0.25 s, and 0.56 s for compiling its changed class |
| After 11 reloads | heap 17 MB (19 before), the same 18 meshes, 5 shaders and 12 textures; the old classes let go each time |
| Closed while played: the Tower with its nav worker, Tumble Valley with physics | the old classes let go |
| A map of a project in the program's own scene | works, with the project's components, no game started |
| An error in a scene, and one in the setup | shown with class and line; the next project opens |
| Taking the game's picture into its panel | 0.01 to 0.15 ms a frame |
| Thumbnails of 128 x 128 | 11 to 13 ms to load, 7 to 12 ms to draw, 60 ms at worst |
| Panels | docked, dragged by a tab, saved as 1 100 characters of text and brought back |
| Text | sharp at 100, 150 and 200%, with ImGui's vector font |

![Two games played in the panel; the Assets panel dragged and brought back](S3-12-desktop.png)

- **How it works:**
  - The engine, the kits and the natives are on the program's class path. A `URLClassLoader` over the project's
    `build/classes` folders, engine first, is made for each opening and closed after `EmberGame.dispose`.
  - The game sees its own `Gdx.graphics` (the panel's size) and `Gdx.input` (positions in the panel). It draws into
    the window's lower left corner, which is copied into a texture for the panel.
- **Surprises:**
  - **Every call into the game must be made with its own `Gdx.graphics`,** events too. Clicks missed the buttons until
    pointer events were handed over that way, since the UI asks for the window's height.
  - After the drag the saved text was not the same as the first, though the panels stood where they had been.
- **Not tried:** panels in windows of their own, a real display scale (the text's size was set by hand), macOS and
  Linux, a project with libraries of its own, a hard crash in a native library. The pointer was moved by a script.

## Consequences
- **ADR3-014, decision 1:** the class loader, not the restart.
- **I3-1100** (the program and projects) must also:
  - answer `Gdx.app.exit()` for the game, or its Quit button closes the editor;
  - ask Gradle for a project's folders and libraries, and build them, in place of this spike's fixed list;
  - find the setup in one way: the `config` methods have two forms today, with and without options;
  - never use the player's save folder.
- **I3-1140** (assets): thumbnails are made one a frame and kept on disk; a big folder takes a second or two at first.
- The spike's code, `demos/spike-s3-12`, is not merged into a module and can be deleted once I3-1100 is done.
