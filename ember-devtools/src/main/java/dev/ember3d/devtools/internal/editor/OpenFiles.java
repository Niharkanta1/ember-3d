package dev.ember3d.devtools.internal.editor;

/**
 * Keeps several maps and prefabs open beside the one the editor shows (F3-118): the editor program's tabs. Without it,
 * as in a game's dev build, the editor holds one file and asks before it lets go of changes.
 */
public interface OpenFiles {

    /** The user chose an asset to open. */
    void open(String id);

    /** The editor is about to show something else than this file, which may have changes. */
    void leaving(KeptFile file);

    /** Whether a file that is open beside the shown one has changes that are not saved. */
    boolean hasUnsaved(String id);

    /** The game is about to play in place of the editor, and may end the program with it. */
    void beforePlaying();

    /** What was hidden and locked in a map when it was last open (F3-107). */
    ObjectMarks marks(String id);

    /** Keeps it in the editor's own files. */
    void keepMarks(String id, ObjectMarks marks);

    /** Draws an asset's picture this large with ImGui; false when there is none, or not yet (F3-107). */
    boolean picture(String id, float size);

    /** What the Open panel remembers of this project (F3-125); always the same object. */
    OpenList openList();

    /** The map the project opens with when nothing else was open; null for none. */
    String startMap();

    /** Makes a map the project's start map. */
    void setStartMap(String id);

    /** Where the undo steps of all open files count together. */
    UndoMemory undoMemory();
}
