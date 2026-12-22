# F3-103 — Undo, saving and recovery

- Status: Implemented 2026-12-22
- Phase: 7
- Module / package: `ember-devtools` (`internal.editor`), `ember-editor`
- Depends on: F3-118; replaces the history of F3-055
- Tasks: I3-1110
- Requirements: ED-080 to 085, EQ-06

## Goal
No change is lost, and every change can be taken back.

## Scope
- **`Document`:** file, content, history, listeners. One for each kind: map, prefab, tile set, tile map, terrain,
  effect, material, environment, graph.
- **`Edit`:** what changed, with `apply` and `revert`, its size in bytes, and a name shown in the menu ("Undo Move 3
  objects"). It holds only the changed part: fields, cells, or a block of heights.
- **Joining:** the edits of one drag, stroke or typed number become one step when the mouse or key is let go.
- **History:** at least 200 steps for a document and 256 MB for all; the oldest go first. The saved step is marked, so
  undoing back to it clears the unsaved mark.
- **Several files in one step:** a prefab made from map objects changes two documents. Such a step is undone in both.
- **Saving:** to a temporary file beside the target, then swapped in. The manifest follows in the same way.
- **Recovery:** every 60 s, and before playing, each unsaved document is written to `build/editor/recovery/`. After a
  crash the next start offers them, with their times. A normal end removes them.
- **Changes from outside:** with nothing unsaved the file is taken over; else the user is asked: keep mine, take theirs.
- **Text files:** one object to a line, keys in a fixed order, numbers as short as they are exact.

## Non-goals
Keeping undo steps after closing; comparing two versions; git commands.

## Design sketch
```java
interface Edit { String name(); void apply(); void revert(); long bytes(); }
abstract class Document {
    void perform(Edit e); void beginStep(String name); void endStep();
    boolean undo(); boolean redo(); boolean unsaved(); void save() throws IOException;
}
```

## Errors
A file that cannot be written: message with the reason, the document stays unsaved, the old file is whole. `endStep`
without a begin, and a change outside an edit, fail in tests.

## Performance
Writing recovery copies takes at most 5 ms of a frame; larger documents (terrain) are copied and written on a thread.

## Acceptance criteria
1. For every edit class: apply, revert and apply give the same file, byte for byte.
2. A drag of 100 frames is one step.
3. A write that fails half way leaves the old file.
4. The editor killed with unsaved changes offers them at the next start, at most 60 s old.
5. Saving an unchanged file changes no byte; moving one object changes one line.

## Tests
`EditRoundTripTest` runs over every registered edit (new ones join by themselves), `HistoryTest`, `StepAcrossFilesTest`,
`SafeWriteTest`, `RecoveryTest`, `OutsideChangeTest`.

## Risks and open questions
Phase 4b's map undo keeps whole states. Its document is changed to edits here, and its tests stay as they are.

## Implementation notes (2026-12-22)
**Delivered:** in `ember-devtools` `Document`, `ListChange`, `UndoMemory`, `SafeWrite`, `Recovery`; `Edit`,
`EditHistory`, `KeptFile`, `MapDocument`, `PrefabDocument`, `Editor` changed; in `ember-editor` the question after a
crash. Guide: `guide/editor/saving.md`.

**How it works**
- `Document<S>` has the file, the steps, saving and what happens after a change from outside; its content `S` is never
  changed, only replaced. A new kind of file says how to read, write and compare its content.
- Map and prefab edits hold a `ListChange`: the objects or components that differ, with their places.
- A change needs a step: `beginStep`, `change`, `endStep`. Without one it throws, in tests and in the editor. A step
  in which nothing is different is not added.
- A step over several files is one edit in each history. It is undone in all or not at all: when another file has
  later changes, the editor says which. The first tool to use it is I3-1130.
- Taking over a file from outside is a step too. Map objects keep their number by their name.
- Recovery copies are made and written on a thread; a frame only hands over the content. A lock file keeps two editors
  of one project apart. Copies stay until the restored file is saved, so a second crash loses nothing.
- Prefabs now keep their undo steps over Ctrl + R, since edits hold no classes of the game.

**Checked**
- `EditRoundTripTest` finds every class of edits by itself and fails for one without examples; `HistoryTest`,
  `StepAcrossFilesTest`, `SafeWriteTest`, `RecoveryTest`, `OutsideChangeTest`. Phase 4b's `MapDocumentTest`,
  `PrefabDocumentTest` and `EditHistoryTest` are unchanged. 5000 objects are handed over in less than 5 ms (test).
- `gradlew :ember-editor:runChecks`: a second editor process changes a map, writes its copy and halts at once; the next
  start offers it, restores it unsaved with one step, and a normal end leaves no copies.
- By a throwaway script in the real editor: a save reaches the running game, undo and save give back the same bytes, a
  change from outside is taken over, or asked about with *Take theirs* and undo after it; F2 inside demo-physics.

**Deviations**
- The classes are in `ember-devtools`, where the map and prefab editor is; F2 inside a game uses them too, but keeps no
  recovery copies.
- `Edit` keeps Phase 4b's name `label()` for the sketch's `name()`.
- glTF levels and models are no documents: their test moves keep their own steps and are not copied.
- 107 of the repository's 174 maps and prefabs have the editor's layout. The others, written by scripts, are laid out
  anew with their first change; "one object changes one line" holds from then on.

**Not checked:** a real power failure (files are forced to the disk before the swap), a full disk, macOS and Linux.
