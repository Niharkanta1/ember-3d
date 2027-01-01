package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * A file that is open for editing (F3-103): its content, its undo steps and how it is written. Each kind of file has
 * its own class. Outlives the game it was opened in, so it holds none of the game's classes after {@link #forgetGame}.
 *
 * @param <S> the content at one moment; never changed, every change makes another
 */
public abstract class Document<S> {

    static final int UNDO_STEPS = 200;

    final String id;
    final EditHistory history;
    /** Relative to the assets folder. */
    String path;
    /** Its file or its manifest entry is not written yet. */
    boolean isNew;
    /** The asset manifest, relative to the assets folder. */
    String manifest;
    /** The file's text when it was opened or saved; null when there was none. */
    String onDisk;

    /** The {@link #parts} as they were opened or saved, by path. */
    private final Map<String, byte[]> partsOnDisk = new HashMap<>();
    private int revision;
    private String stepName;   // of the step that is being made; null for none
    private S stepStart;

    Document(String id) {
        this.id = Objects.requireNonNull(id, "id");
        history = new EditHistory(UNDO_STEPS, id);
    }

    /** The asset's ID. */
    public final String id() {
        return id;
    }

    /** Counts its undo steps together with those of the other open files. */
    public final void share(UndoMemory memory) {
        history.share(memory);
    }

    // ---- What each kind of file says about itself ----

    abstract S content();

    /** Puts other content in place of the present one, without a step: for edits. */
    abstract void put(S content);

    /** The content of a file, matched to the present one so that things in both stay the same things. */
    abstract S read(JsonValue json);

    /** The change from one content to another; it holds only what differs. */
    abstract Edit edit(S before, S after, String label);

    /** What makes the file's text. It may run on another thread, while this changes. */
    abstract Supplier<String> text();

    /** The same with everything that {@link #parts} has: for copies, and for showing it elsewhere. */
    Supplier<String> whole() {
        return text();
    }

    /** Another file that belongs to it and is saved with it. @param id of its manifest entry */
    record Part(String id, String path, String type, byte[] bytes, String group) {

        Part(String id, String path, String type, byte[] bytes) {
            this(id, path, type, bytes, PrefabFiles.GLOBAL);
        }
    }

    /** The other files it consists of, as they would be saved now; most have none. */
    List<Part> parts() {
        return List.of();
    }

    /** The parts are on disk like this. */
    final void opened(List<Part> parts) {
        parts.forEach(part -> partsOnDisk.put(part.path(), part.bytes()));
    }

    /** Whether the game knows its file; if not, only its {@link #parts} are in the manifest. */
    boolean isListed() {
        return true;
    }

    /** Whether the manifest does not know a part yet: that of a new file, or one that came with a change. */
    final boolean isAdded(Part part) {
        return isNew || !partsOnDisk.containsKey(part.path());
    }

    /** The type of its manifest entry. */
    abstract String type();

    /** Lets go of what knows the game's classes. */
    void forgetGame() {
    }

    // ---- Changes ----

    /** Counts changes, so that views know when to follow. */
    final int revision() {
        return revision;
    }

    final void show(S content) {
        put(Objects.requireNonNull(content, "content"));
        revision++;
    }

    /** Applies an edit as one step. */
    final void perform(Edit edit) {
        if (stepName != null) {
            throw new IllegalStateException("\"" + stepName + "\" has not ended");
        }
        history.run(edit);
    }

    /** What {@link #change} shows until {@link #endStep} becomes one step: a drag, a stroke, a number being typed. */
    final void beginStep(String name) {
        if (stepName != null) {
            throw new IllegalStateException("\"" + stepName + "\" has not ended");
        }
        stepName = Objects.requireNonNull(name, "name");
        stepStart = content();
    }

    /** The content when the step began. */
    final S stepStart() {
        if (stepName == null) {
            throw new IllegalStateException("a change to " + id + " outside of a step");
        }
        return stepStart;
    }

    /** The same, or this when no step is being made. */
    final S stepStartOr(S other) {
        return stepName == null ? other : stepStart;
    }

    /** Shows other content as part of the step. */
    final void change(S content) {
        stepStart();
        show(content);
    }

    /** Adds the step, unless nothing is different. */
    final void endStep() {
        Edit edit = takeStep();
        if (edit != null) {
            history.record(edit);
        }
    }

    /** Ends the step without adding it to the history: the edit, or null when nothing is different. */
    final Edit takeStep() {
        Edit edit = edit(stepStart(), content(), stepName);
        stepName = null;
        stepStart = null;
        return edit.changesNothing() ? null : edit;
    }

    // ---- The file ----

    /** Whether something would be lost without {@link #save}. */
    public final boolean unsaved() {
        return isNew || history.unsaved() || stepName != null;
    }

    /**
     * Writes the file, and the manifest for a new one. Does nothing when there are no changes.
     *
     * @throws IOException also when the file was changed by something else since it was opened; the file is whole then
     *                     and the changes are still unsaved
     */
    final void save(Path assetsDir) throws IOException {
        if (!unsaved()) {
            return;
        }
        if (!Objects.equals(PrefabFiles.read(assetsDir, path), onDisk)) {
            throw new IOException(path + " was changed on disk since you opened it");
        }
        List<Part> parts = parts();
        List<Part> added = parts.stream().filter(this::isAdded).toList();
        Map<Path, byte[]> changed = new LinkedHashMap<>();
        for (Part part : parts) {
            if (isChanged(assetsDir, part)) {
                changed.put(PrefabFiles.inside(assetsDir, part.path()), part.bytes());
            }
        }
        SafeWrite.writeAll(changed);   // all or none: neighbours in a land have to fit
        opened(parts);
        onDisk = PrefabFiles.save(assetsDir, path, text().get());
        for (Part part : added) {
            PrefabFiles.addToManifest(assetsDir, manifest, part.id(), part.path(), part.type(), part.group());
        }
        if (isNew && isListed()) {
            PrefabFiles.addToManifest(assetsDir, manifest, id, path, type());
        }
        isNew = false;
        history.markSaved();
    }

    private boolean isChanged(Path assetsDir, Part part) throws IOException {
        byte[] now = PrefabFiles.readBytes(assetsDir, part.path());
        byte[] known = partsOnDisk.put(part.path(), now);
        if (now != null && known != null && !Arrays.equals(now, known) && !Arrays.equals(now, part.bytes())) {
            throw new IOException(part.path() + " was changed on disk since you opened it; saving once more writes "
                    + "over it");
        }
        return !Arrays.equals(now, part.bytes());
    }

    /** Something else changed the file, and the content here goes over it with the next save. */
    final void keepMine(String theirs) {
        onDisk = theirs;
        history.forgetSaved();
    }

    /**
     * Something else changed the file: shows its content, as a step that can be undone.
     *
     * @throws RuntimeException when the text cannot be used; nothing is changed then
     */
    final void takeTheirs(String theirs) {
        Edit edit = edit(content(), read(new JsonReader().parse(theirs)), "Changes from outside");
        if (!edit.changesNothing()) {
            perform(edit);
        }
        onDisk = theirs;
        isNew = false;
        history.markSaved();
    }
}
