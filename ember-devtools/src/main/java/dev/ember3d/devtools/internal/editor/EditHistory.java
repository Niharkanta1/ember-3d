package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Undo and redo of one document (F3-055, F3-103). Knows nothing of ImGui, the world or files. */
final class EditHistory {

    /** Stands for a file that has something no step here leads to. */
    private static final Step NOWHERE = new Step(null, 0, 0);

    /** An edit, and the steps of other documents that belong to the same change. */
    private static final class Step {
        final Edit edit;
        final long bytes;
        long number;   // the order over all documents
        final Map<EditHistory, Step> others = new LinkedHashMap<>();

        Step(Edit edit, long bytes, long number) {
            this.edit = edit;
            this.bytes = bytes;
            this.number = number;
        }
    }

    private final int limit;
    private final String name;
    private UndoMemory memory;
    private final List<Step> steps = new ArrayList<>();
    /** How many of {@link #steps} are applied; the rest can be redone. */
    private int applied;
    /** Applied steps dropped because of a limit; they can no longer be undone. */
    private int dropped;
    private Step lastDropped;
    /** The last applied step when the document was saved; null when that was before every step. */
    private Step saved;
    private long bytes;

    EditHistory(int limit) {
        this(limit, "another file");
    }

    /** @param name what the history belongs to, for messages */
    EditHistory(int limit, String name) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be >= 1 (was " + limit + ")");
        }
        this.limit = limit;
        this.name = Objects.requireNonNull(name, "name");
        share(new UndoMemory());
    }

    /** Shares the limit on memory with the histories of other documents. */
    void share(UndoMemory with) {
        if (with != memory) {
            memory = with;
            with.add(this);
            steps.forEach(step -> step.number = with.nextNumber());
        }
    }

    /** Applies an edit and adds it; edits that could be redone are forgotten. */
    void run(Edit edit) {
        edit.apply();
        record(edit);
    }

    /** Adds an edit whose change is already made (a drag that has ended). */
    void record(Edit edit) {
        add(edit);
        memory.trim();
    }

    /** Applies one change to several documents; undo and redo in any of them do it in all. */
    static void runTogether(Map<EditHistory, Edit> parts) {
        parts.values().forEach(Edit::apply);
        Map<EditHistory, Step> made = new LinkedHashMap<>();
        parts.forEach((history, edit) -> made.put(history, history.add(edit)));
        made.forEach((history, step) -> made.forEach((other, its) -> {
            if (other != history) {
                step.others.put(other, its);
            }
        }));
        made.keySet().forEach(history -> history.memory.trim());
    }

    private Step add(Edit edit) {
        Objects.requireNonNull(edit, "edit");
        forgetFrom(applied);
        Step step = new Step(edit, edit.bytes(), memory.nextNumber());
        steps.add(step);
        bytes += step.bytes;
        applied = steps.size();
        if (steps.size() > limit) {
            dropOldest();
        }
        return step;
    }

    /** Forgets steps that could be redone, in the other documents too: half of a change must not come back. */
    private void forgetFrom(int first) {
        while (steps.size() > first) {
            Step step = steps.remove(steps.size() - 1);
            bytes -= step.bytes;
            step.others.forEach((other, its) -> {
                int at = other.steps.indexOf(its);
                if (at >= other.applied) {
                    other.forgetFrom(at);
                }
            });
        }
    }

    /** Lets the oldest step go. The rest of its change can then only be undone for itself. */
    void dropOldest() {
        if (applied == 0) {
            forgetFrom(0);
            return;
        }
        lastDropped = steps.remove(0);
        bytes -= lastDropped.bytes;
        unlink(lastDropped);
        applied--;
        dropped++;
    }

    private void unlink(Step step) {
        step.others.values().forEach(its -> its.others.remove(this));
        step.others.clear();
    }

    /** The document is closed: changes it shares with others are theirs alone from now on. */
    void close() {
        steps.forEach(this::unlink);
        clear();
    }

    /** False when there is nothing to undo, or {@link #undoBlockedBy()} says why it cannot. */
    boolean undo() {
        if (applied == 0 || undoBlockedBy() != null) {
            return false;
        }
        Step step = steps.get(applied - 1);
        takeBack();
        step.others.keySet().forEach(EditHistory::takeBack);
        return true;
    }

    private void takeBack() {
        steps.get(--applied).edit.revert();
    }

    boolean redo() {
        if (applied == steps.size() || redoBlockedBy() != null) {
            return false;
        }
        Step step = steps.get(applied);
        doAgain();
        step.others.keySet().forEach(EditHistory::doAgain);
        return true;
    }

    private void doAgain() {
        steps.get(applied++).edit.apply();
    }

    /** The document whose later changes must be undone before the next undo here, or null. */
    String undoBlockedBy() {
        if (applied > 0) {
            for (Map.Entry<EditHistory, Step> other : steps.get(applied - 1).others.entrySet()) {
                if (other.getKey().top() != other.getValue()) {
                    return other.getKey().name;
                }
            }
        }
        return null;
    }

    /** The document whose earlier changes must be redone before the next redo here, or null. */
    String redoBlockedBy() {
        if (applied < steps.size()) {
            for (Map.Entry<EditHistory, Step> other : steps.get(applied).others.entrySet()) {
                EditHistory its = other.getKey();
                if (its.applied == its.steps.size() || its.steps.get(its.applied) != other.getValue()) {
                    return its.name;
                }
            }
        }
        return null;
    }

    /** What {@link #undo()} would take back, or null. */
    String undoLabel() {
        return applied == 0 ? null : steps.get(applied - 1).edit.label();
    }

    /** What {@link #redo()} would do again, or null. */
    String redoLabel() {
        return applied == steps.size() ? null : steps.get(applied).edit.label();
    }

    /** Edits between what was opened and what is shown now; 0 when everything is undone. */
    int changesSinceOpen() {
        return dropped + applied;
    }

    /** What is shown now is what the file holds. */
    void markSaved() {
        saved = top();
    }

    /** The file holds something else than any step here: only {@link #markSaved()} makes this saved again. */
    void forgetSaved() {
        saved = NOWHERE;
    }

    /** Whether what is shown differs from what was opened or last saved. */
    boolean unsaved() {
        return top() != saved;
    }

    private Step top() {
        return applied == 0 ? lastDropped : steps.get(applied - 1);
    }

    long bytes() {
        return bytes;
    }

    /** The number of the oldest step, counted over all documents; 0 for none. */
    long oldestNumber() {
        return steps.isEmpty() ? 0 : steps.get(0).number;
    }

    void clear() {
        lastDropped = null;
        saved = null;
        steps.clear();
        applied = 0;
        dropped = 0;
        bytes = 0;
    }
}
