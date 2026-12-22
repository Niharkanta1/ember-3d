# F3-103 — Undo, saving and recovery

- Status: Approved 2026-12-22
- Phase: 7
- Module / package: `ember-editor`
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
