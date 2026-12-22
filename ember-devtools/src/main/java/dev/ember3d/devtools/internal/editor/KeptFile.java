package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * What stays of the editor when its game ends (F3-102): the open map with its undo steps, or the open prefab's data,
 * and the camera. After {@link #forgetGame} it holds nothing of the game's classes, so they can be let go and loaded
 * again.
 */
public final class KeptFile {

    String id;                 // null: neither a map nor a prefab was open
    String path;
    boolean isNew;
    String manifest;           // the game's asset manifest, relative to its assets
    String onDisk;
    MapDocument map;
    EditHistory history;
    List<Integer> selected = List.of();
    JsonValue prefab;
    boolean prefabChanged;
    PrefabDocument openPrefab;   // with the history, while the game that made them runs; its steps know its classes
    boolean editing;
    final FlyCamera fly = new FlyCamera();

    KeptFile() {
    }

    /** The open map's or prefab's ID, or null. */
    public String id() {
        return id;
    }

    /** Whether the editor was open, not the game playing. */
    public boolean editing() {
        return editing;
    }

    /** Whether the editor opens at once in the game loaded next. */
    public void setEditing(boolean editing) {
        this.editing = editing;
    }

    /** Lets go of what knows the game's classes: a prefab's undo steps. */
    public void forgetGame() {
        if (prefab != null) {
            prefabChanged = unsaved() && !isNew;
            openPrefab = null;
            history = null;
        }
    }

    /** How many steps can be undone; 0 for a prefab whose game has ended, which keeps only its last state. */
    public int steps() {
        return history == null ? 0 : history.changesSinceOpen();
    }

    /** Whether something would be lost without {@link #save}. */
    public boolean unsaved() {
        return id != null && (isNew || prefabChanged || history != null && history.unsaved());
    }

    /**
     * Writes the file, for when no game runs that could do it.
     *
     * @throws IOException also when the file was changed by something else since it was opened
     */
    public void save(Path assetsDir) throws IOException {
        if (!Objects.equals(PrefabFiles.read(assetsDir, path), onDisk)) {
            throw new IOException(path + " was changed on disk since you opened it");
        }
        onDisk = PrefabFiles.save(assetsDir, path,
                map != null ? MapFiles.text(map.json()) : PrefabFiles.text(prefab));
        if (isNew) {
            PrefabFiles.addToManifest(assetsDir, manifest, id, path, map != null ? "json" : "prefab");
            isNew = false;
        }
        prefabChanged = false;
        if (history != null) {
            history.markSaved();
        }
    }
}
