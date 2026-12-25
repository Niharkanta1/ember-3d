package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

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

    /** A file that is open beside the shown one, or null (F3-114). */
    Document<?> document(String id);

    /**
     * Asks for a file with the system's own window (F3-114); {@code then} gets it later, unless the user gives up.
     *
     * @param save the name that is proposed for a file to write, or null to choose one that is there
     * @param endings without dots
     */
    void chooseFile(String title, String save, List<String> endings, Consumer<Path> then);

    /** What was hidden and locked in a map when it was last open (F3-107). */
    ObjectMarks marks(String id);

    /** Keeps it in the editor's own files. */
    void keepMarks(String id, ObjectMarks marks);

    /** How things are placed by what they touch (F3-169); always the same object. */
    CollideSettings collide();

    /** What the greybox builder is set to (F3-170); always the same object. */
    GreyboxSettings greybox();

    /** Draws an asset's picture this large with ImGui; false when there is none, or not yet (F3-107). */
    boolean picture(String id, float size);

    /** What the Open panel remembers of this project (F3-125); always the same object. */
    OpenList openList();

    /** The map the project opens with when nothing else was open; null for none. */
    String startMap();

    /** Makes a map the project's start map. */
    void setStartMap(String id);

    /** Whether an asset is a text that {@link #openInCodeEditor} can open (F3-168). */
    boolean isText(String id);

    /** Opens an asset's file in the user's code editor. */
    void openInCodeEditor(String id);

    /** Why the Java file of a class cannot be opened, or null; {@code className} as {@link Class#getName()} gives it. */
    String codeProblem(String className);

    /** Opens the Java file of a class at its declaration. */
    void openCode(String className);

    /** Lists the code that uses a class. */
    void showUses(String className);

    /** Where the undo steps of all open files count together. */
    UndoMemory undoMemory();
}
