package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Undo and redo (F3-055). Knows nothing of ImGui, the world or files. */
final class EditHistory {

    private final int limit;
    private final List<Edit> edits = new ArrayList<>();
    /** How many of {@link #edits} are applied; the rest can be redone. */
    private int applied;
    /** Applied edits dropped because of the limit; they can no longer be undone. */
    private int dropped;
    private Edit lastDropped;
    /** The last applied edit when the document was saved; null when that was before every edit. */
    private Edit saved;

    EditHistory(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be >= 1 (was " + limit + ")");
        }
        this.limit = limit;
    }

    /** Applies an edit and adds it; edits that could be redone are forgotten. */
    void run(Edit edit) {
        edit.apply();
        record(edit);
    }

    /** Adds an edit whose change is already made (a drag that has ended). */
    void record(Edit edit) {
        Objects.requireNonNull(edit, "edit");
        edits.subList(applied, edits.size()).clear();
        edits.add(edit);
        if (edits.size() > limit) {
            lastDropped = edits.remove(0);
            dropped++;
        }
        applied = edits.size();
    }

    boolean undo() {
        if (applied == 0) {
            return false;
        }
        edits.get(--applied).revert();
        return true;
    }

    boolean redo() {
        if (applied == edits.size()) {
            return false;
        }
        edits.get(applied++).apply();
        return true;
    }

    /** What {@link #undo()} would take back, or null. */
    String undoLabel() {
        return applied == 0 ? null : edits.get(applied - 1).label();
    }

    /** What {@link #redo()} would do again, or null. */
    String redoLabel() {
        return applied == edits.size() ? null : edits.get(applied).label();
    }

    /** Edits between what was opened and what is shown now; 0 when everything is undone. */
    int changesSinceOpen() {
        return dropped + applied;
    }

    /** What is shown now is what the file holds. */
    void markSaved() {
        saved = top();
    }

    /** Whether what is shown differs from what was opened or last saved. */
    boolean unsaved() {
        return top() != saved;
    }

    private Edit top() {
        return applied == 0 ? lastDropped : edits.get(applied - 1);
    }

    void clear() {
        lastDropped = null;
        saved = null;
        edits.clear();
        applied = 0;
        dropped = 0;
    }
}
