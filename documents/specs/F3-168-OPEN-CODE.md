# F3-168 — From the editor to the code

- Status: Implemented 2026-12-25 (approved the same day with the proposed answers); the two buttons are still to be judged
  by the developer
- Phase: 7 (added after its gate, at the developer's request of 2026-12-25)
- Module / package: `ember-editor`, `ember-devtools` (editor package)
- Depends on: F3-102 (projects), F3-106 (asset browser), F3-107 (inspector), F3-118 (log links)
- Tasks: I3-1255
- Requirements: ED-014 to ED-017 (`EDITOR_REQUIREMENTS.md`, section 5.1)

## Goal
Whoever sees something in the editor gets to the code or file behind it in one or two clicks, at the right line, in the
code editor they use. The question that started this: "I found the player's prefab; where do I change its health, or the
code that uses it?"

**Requirements**
| ID | Requirement | Priority |
|---|---|---|
| ED-014 | A component's Java class, and the code that uses the component, open from the component | Must |
| ED-015 | Every open file and every asset that is text opens in the user's code editor | Must |
| ED-016 | A place in code that the editor names (build errors, the log, a game's error, uses) opens at its line | Must |
| ED-017 | The user chooses the code editor; an installed one is found without asking | Should |

## What there is today
- **The Log** makes links of file names (`LogLinks`, `SourceFiles`), but opens them with the program Windows has for the
  ending, without the line. It looks in the project's folder, the engine and the kits, so it misses `demos/fps-common`.
- **The Build panel** shows plain lines: an error of the compiler cannot be clicked.
- **A game's error** names `Class.method (File:12)` in the Scene panel, as plain text.
- ***Where it is used...*** in the asset browser lists code with its line, but opens only assets, and looks for code in
  the project's own folder only. `demo-fps-hd` and `demo-tps` have most of their code in `demos/fps-common`, so those
  uses are missing. Renaming and deleting an asset ask the same list, so they do not warn of them either.
- **Components** say nothing about their class.

## Scope
1. **Component > code.** Below the header of an open component, in the Components panel (prefabs) and the Object panel
   (maps), stand two small buttons, also in the header's right click menu:
   - **Code** opens the component's class, at the line of its declaration.
   - **Uses** opens the panel *Uses* with the Java code that uses the class.
2. **The panel *Uses*,** docked beside the Log: one line for each place, `LevelPlay.java:508` and the text of that line,
   in three groups, the likely ones first:
   - *This game*: the project's own sources.
   - *Shared code*: other modules the project is built from that are not engine or kit, such as `fps-common`.
   - *Engine and kits*, closed at first, with the note that a change there needs the editor to be started again.

   A click opens the place. A filter narrows the list. *Where it is used...* of an asset shows its uses here too, so
   there is one such list; a line of an asset opens the asset in the editor, as today.
3. **Files > code editor.** *Open in code editor* in the File menu (the file that is shown), in the right click menu of a
   tab, of the Open panel and of the asset browser. For text only: JSON, GLSL, `.gltf`, `.txt`, `.md`, `.properties`.
4. **Project > Open code** opens the repository's folder in the code editor, where a Gradle project can be read.
5. **Places become links:** the compiler's lines in the Build panel (`File.java:12: error: ...`), the place in a game's
   error, and the Log's file names, which now go to the line when one follows the name (`Player.java:12`).
6. **Code editor...** in the Project menu chooses the program: those that were found, or one chosen by its file.
7. **The asset index and the log's links read all sources of the project** (the `sources` of `classpath.json`), so
   *Where it is used...*, renaming, deleting and links see shared code. This repairs both gaps named above.

## Non-goals
- Writing Java inside the editor, making new component classes from it, or setting breakpoints.
- Building by itself when a Java file is saved: Ctrl + R stays the user's choice (F3-102).
- Finding what code *does* with a component beyond naming its class: no call graph, no search for a single field.
- The Entities and Inspector panels of the game that is played. They can follow if this proves useful.
- Installing or setting up a code editor or its extensions.

## User-facing behaviour
1. The developer opens `prefab.depot-player` in First-person demo HD, opens *Health* and changes `max`. No code needed.
2. They press **Uses**. *This game* has the lines of `Hud.java`; *Shared code* those of `LevelPlay.java` and `Pilot.java`.
3. They click `LevelPlay.java:508`. VS Code comes to the front with the repository open and the cursor on line 508.
4. They change it, save, and press Ctrl + R in the editor. A typing mistake shows as a link in the Build panel; a click
   goes to the line.
5. **Code** opens `Health.java`. It is in a kit, so the status line says: "Health is part of kit-gameplay: start the
   editor again after changing it".
6. With no code editor found, the first click opens *Code editor...* and carries on once one is chosen.

## API sketch
Nothing is public: the classes below belong to the editor program. The engine and the kits do not change.
```java
/** The user's code editor: which one, and how it is told a file and a line (F3-168). */
final class CodeEditor {
    enum Kind { VS_CODE, INTELLIJ, OTHER }
    record Choice(Kind kind, Path program, String arguments) { }   // arguments only for OTHER

    /** The programs on this computer, the best first. Looks at files only and starts nothing. */
    static List<Choice> find(Map<String, String> environment, List<Path> usualFolders);

    /** The command as a list, never one text for a shell; {@code line} counts from 1, 0 for none. */
    static List<String> command(Choice choice, Path repository, Path file, int line);
}

/** Java files of the project, by class and by what they use. Read on a thread, never in a frame. */
final class CodeIndex {
    record Place(Group group, Path file, int line, String text) { }
    enum Group { GAME, SHARED, ENGINE }

    static CodeIndex read(Path repository, Path project, List<Path> sources);
    /** The declaration of a class, or null. A nested class is looked for in the file of the outer one. */
    Place declaration(String className);
    /** Places that name the class, without comments, texts in quotes and import lines. */
    List<Place> uses(String className);
}

// ember-devtools: what the panels may ask of the program, beside open(id)
public interface OpenFiles {
    /** Opens the Java class of a component; does nothing in a game's own dev build. */
    void openCode(Class<?> component);
    /** Lists the code that uses it. */
    void showUses(Class<?> component);
}
```
`Schema.Component` gets the registered class, since a component may be registered under another name than its class.
`LogLinks.Link` gets the line. `AssetIndex.read` takes the list of source folders in place of the project's folder.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a click; the code editor is found without a question.
- **Names:** *Code*, *Uses* and *Open in code editor*; "script" is not used, because components here are Java classes.
- **Units and conventions:** lines count from 1, as in every code editor.
- **Per-frame calls:** the panels draw lists that were made before; nothing is read or searched in a frame.
- **Cost:** `CodeIndex.read` reads every Java file of the project, the kits and the engine once, on a thread.
- **Internal state:** the index never changes; a new one replaces it.
- **Misuse:** see "Error handling".

## Data model
`workspace.json` in the user's own editor folder gets `"codeEditor": {"kind": "vs_code", "program": "...",
"arguments": ""}`; without it the first one found is used. Its version stays 1.

**It is never read from `project.json` or any other file of the repository:** else opening someone's project could start a
program of their choice.

How each program is told the place (to be confirmed with the real programs before anything else is built):
| Program | Command |
|---|---|
| VS Code | `Code.exe <repository> --goto <file>:<line>` |
| IntelliJ IDEA, Android Studio | `idea64.exe <repository> --line <line> <file>` |
| Another | its arguments, with `{file}`, `{line}` and `{folder}` |

Looked for, in this order: VS Code by `PATH` (`code` stands in the `bin` of its folder) and its usual folders; IntelliJ
IDEA and Android Studio in their usual folders, the newest first.

**Which class is meant:** a class is found by its package and name together (`dev/ember3d/kit/common/Health.java`), not by its file name
alone. A file uses a class when it imports it, imports its package with `*`, is in its package, or writes its full name.

## Dependencies
None new. The JDK's `ProcessBuilder` starts the program; Gradle, the engine and the assets are as before.

## Lifecycle/resource ownership
- The index is read when a project is opened and after each Ctrl + R, together with the asset index. When *Uses* is
  asked for and a file has changed since, only that file is read again.
- The code editor is a program of the user: Ember3D starts it, does not wait for it, and never ends it.

## Error handling
- **Only files inside the repository open,** and only with the endings `SourceFiles` allows, so a line in the log
  cannot open or start anything else. The program gets its arguments as a list, without a shell, and its `.exe`
  directly, not `code.cmd`.
- **The program is gone:** "VS Code is not at C:\...: choose a code editor", and *Code editor...* opens.
- **No code editor, and none chosen:** *Open with Windows' own program* stays in the window, as the Log does today.
- **A class without a source,** such as one from a library: **Code** is grey, with the reason in its tooltip.
- **A line that has moved** because the file was changed since the index was read: the file is read again first; when it cannot be
  found, the file opens without a line.
- **A game's dev build** (F2, without the editor program) has no such buttons.

## Performance considerations
Desktop only; nothing changes in games.
- Reading the index: at most 1.5 s, on a thread, for the project with the most code beside the kits and the engine.
- *Uses* of one class: at most 50 ms after the index is there.
- The panels: no more than 0.2 ms a frame with 500 lines.
- From the click to the start of the program: at most 100 ms on the editor's side.

## Worked example
`Health` in `prefab.depot-player`: its class is `dev.ember3d.kit.common.Health`, so **Code** starts
```
C:\Softwares\VS Code\Code.exe D:\Code\AI\ember-3d --goto D:\Code\AI\ember-3d\kits\kit-gameplay\src\main\java\dev\ember3d\kit\common\Health.java:<line>
```
and **Uses** lists `Hud.java` under *This game*, `LevelPlay.java` and `Pilot.java` under *Shared code*, and
`HealthSystem.java` with others under *Engine and kits*.

## Acceptance criteria
1. In `demo-fps-hd`, **Code** on *Health* of `prefab.depot-player` opens `Health.java` at its declaration, and **Uses**
   lists `LevelPlay.java`, `Pilot.java` and `Hud.java` in their groups; a click opens the line.
2. Every component that a project of the repository registers has its class found, or a tooltip that says why not.
3. A compiler's error in the Build panel, a game's error in the Scene panel and `File.java:12` in the Log open at the line.
4. *Open in code editor* opens a prefab, a map, a material and a shader; it is grey for a model that is not text.
5. VS Code is found on the developer's PC without a question. IntelliJ is found too, and can be chosen.
6. *Where it is used...* for an asset of `fps-common` lists its uses in `fps-common`'s own code; renaming and deleting name them.
7. A path outside the repository, an ending that is not allowed, and a file name with `&`, `%`, `"` or spaces start nothing else than
   the chosen program with that one file.
8. The budgets above hold.
9. The guide has a page `editor/code.md` with a picture, and `inspector.md`, `prefabs.md`, `assets.md` and `projects.md`
   link to it.

## Tests
- `CodeEditorTest`: finding programs in made folders; the commands, with spaces and special characters in names.
- `CodeIndexTest`: declarations, nested classes, two classes of one name in two packages, comments and quotes left out,
  the three groups.
- `LogLinksTest`: a line after a file name; the compiler's form with a whole Windows path.
- `AssetIndexTest`, `RenameUsesTest`: uses in shared code.
- `EditorChecks`: the class of every registered component in every project; a stand-in program writes down what it was
  started with, so no code editor opens during checks.
- By hand: criteria 1, 3 and 5 with the real VS Code.

## Risks and open questions
1. **Which code editor first?** *Proposed:* VS Code. The IntelliJ on this PC is version 2022.1.3, from before Java 21,
   so it most likely cannot open this project; the editor offers it all the same, since a newer one works the same way.
2. **One window of VS Code or a new one?** *Proposed:* the window that has the repository open, else a new one. That is what the command is
   expected to do; it is tried first.
3. **Uses by name, not by meaning:** a class reached only through a helper is not listed. *Proposed:* accept it; VS Code's own
   *Find all references* starts from the opened class and is exact.
4. **Should Ctrl + R run by itself when a Java file is saved?** *Proposed:* no, since it ends the running game. It can be
   asked for later as a setting.
5. **Two buttons in every open component** take a line of the panel. *Proposed:* keep them, because a right click menu alone is
   not found; to be judged by the developer in the first build.

## Implementation notes (I3-1255, 2026-12-25)
**Built:** `CodeEditor` (finding and starting), `CodeIndex` (classes and uses), `CodeTools` (index on a thread, opening,
the panel *Uses*, the question for the code editor); buttons in `PrefabPanel`; links with lines in `LogLinks`, drawn by
`LogPanel` for the log, the Build panel and errors. The guide's page is `guide/editor/code.md`.

**Measured** on the developer's PC
| What | Budget | Measured |
|---|---|---|
| Reading the index, 1,162 to 1,243 files | 1.5 s | 34 to 517 ms in the editor, 100 ms in the test |
| *Uses* of `Health`, 64 places | 50 ms | 50 ms the first time, 47 ms after that |
| Looking for changed files before it | - | 9 ms |
| *Uses*, from the click to the list, frames included | - | 82 to 165 ms |
| **Code**, from the click to the start of the program | 100 ms | 49 to 65 ms |
| The panel, 412 lines | 0.2 ms a frame | 0.11 to 0.18 ms |

**Criteria**
- 1: editor check `code`, with real clicks on **Code**; `Hud.java:67` and `97`, `LevelPlay.java:508`, `Pilot.java:88`.
- 2: editor check `code-projects`: 22 projects with 41 to 98 components each, every class found.
- 3: the compiler's and the game's error in `code`; the log in `LogLinksTest`.
- 4: a prefab in `code`; the other kinds go the same way, by the ending of the file (`SourceFiles.isText`).
- 5: both were found on this PC, VS Code first. The command was tried with the real VS Code 1.104 and 1.151:
  `LevelPlay.java:508` opened in the window that had the repository open, with the cursor on line 508. IntelliJ was not started.
- 6: `AssetIndexTest`, and `prefab.shield` in `code`, which only `ShieldBearers.java` of `fps-common` names.
- 7: `CodeEditorTest`, `LogLinksTest`; `code` tries a file outside the repository and a `.bat`.
- 8: the table above. 9: done.
- The editor and Gradle end while a program the editor started still runs (tried with a program that runs on).

**Deviations**
- `OpenFiles` takes the class's name, not its `Class`: holding a game's class would keep its old classes after Ctrl + R.
  It also has `codeProblem`, `isText` and `openInCodeEditor`.
- `AssetIndex.read` keeps the project's folder and takes the shared sources beside it.
- `CodeEditor.Kind` has `SYSTEM`, the program Windows has for the file.
- A file of the assets that names an asset many times is one line in *Uses*, with "and 17 more".
- When a build fails, the Build panel comes to the front, since *Uses* or the log would hide the links.
- The first field of an open component stands one line lower; the check that drops a model on a field was moved with it.
- An error's line in the Build panel has to be scrolled to: Gradle's last words stand below it.

**Tests:** `CodeEditorTest` (4), `CodeIndexTest` (4), two more in `LogLinksTest`, one more in `AssetIndexTest`; editor checks
`code` and `code-projects` (`gradlew :ember-editor:runChecks -Ppart=code`), and
`assets`, the asset browser's checks alone. The default run: `EditorChecks` still fails "5000 objects at 60 fps" (two checks,
known on this PC) and starts `map.dock` of `demo-tps` in 3.06 to 3.13 s instead of 3 s, which this task does not touch.
