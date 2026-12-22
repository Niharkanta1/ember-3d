package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;

/**
 * Keeps several maps and prefabs open beside the one the editor shows (F3-118): the editor program's tabs. Without it,
 * as in a game's dev build, the editor holds one file and asks before it lets go of changes.
 */
public interface OpenFiles {

    /** The user chose an asset to open. */
    void open(String id);

    /** The same, and selects one of its objects; null for none (F3-126). */
    void open(String id, String object);

    /** The editor is about to show something else than this file, which may have changes. */
    void leaving(KeptFile file);

    /** Whether a file that is open beside the shown one has changes that are not saved. */
    boolean hasUnsaved(String id);

    /** What a file that is open beside the shown one says with its changes; null when it has none (F3-110). */
    JsonValue changed(String id);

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
