package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * What stays of the editor when its game ends (F3-102): the open document with its undo steps, and the camera. After
 * {@link #forgetGame} it holds nothing of the game's classes, so they can be let go and loaded again.
 */
public final class KeptFile {

    Document<?> document;      // null: neither a map nor a prefab was open
    List<Integer> selected = List.of();
    List<Integer> opened = List.of();   // in the hierarchy
    boolean editing;
    boolean frame;             // the camera has no place yet: it looks at everything
    final FlyCamera fly = new FlyCamera();
    SceneViews.Kept views;     // the parts of the scene (F3-123); null when it was never shown

    KeptFile() {
    }

    /** The open map or prefab, or null. */
    public Document<?> document() {
        return document;
    }

    /** The open map's or prefab's ID, or null. */
    public String id() {
        return document == null ? null : document.id();
    }

    public boolean isMap() {
        return document instanceof MapDocument;
    }

    /** What the file says with its changes; null when it has none that are not saved (F3-110). */
    public JsonValue changed() {
        return unsaved() ? new JsonReader().parse(document.whole().get()) : null;
    }

    /** Whether the editor was open, not the game playing. */
    public boolean editing() {
        return editing;
    }

    /** Whether the editor opens at once in the game loaded next. */
    public void setEditing(boolean editing) {
        this.editing = editing;
    }

    /** Lets go of what knows the game's classes. */
    public void forgetGame() {
        if (document != null) {
            document.forgetGame();
        }
    }

    /** How many steps can be undone. */
    public int steps() {
        return document == null ? 0 : document.history.changesSinceOpen();
    }

    /** Whether something would be lost without {@link #save}. */
    public boolean unsaved() {
        return document != null && document.unsaved();
    }

    /**
     * Writes the file, for when no game runs that could do it.
     *
     * @throws IOException also when the file was changed by something else since it was opened
     */
    public void save(Path assetsDir) throws IOException {
        document.save(assetsDir);
    }
}
