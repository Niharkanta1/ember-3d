package dev.ember3d.devtools.internal.editor;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Something the user can do in the editor (F3-118); menus, toolbar, keys and the search all read these.
 *
 * @param id never changes, since the user's keys file names it, such as {@code edit.undo}
 * @param menu the menu it is in
 * @param keys the standard keys; the first is shown
 * @param allowed whether it can run now
 * @param checked whether what it switches is on; null when it switches nothing
 * @param now what the menu shows in place of the name, such as {@code Undo Move crate-1}; null for the name
 */
public record Command(String id, String menu, String name, String tooltip, List<Key> keys, Context context,
        BooleanSupplier allowed, BooleanSupplier checked, Runnable run, Supplier<String> now) {

    /** Where a command's keys work, from the widest to the narrowest; the narrowest wins when two have the same key. */
    public enum Context {
        /** Also while the running game has the keyboard. */
        EVERYWHERE,
        /** Also while a text field has it. */
        TYPING,
        /** Unless text is typed. */
        PANELS,
        /** Only while the mouse is on the scene. */
        SCENE,
        /** The same while a tile map is open, whose tools have keys of their own (F3-110). */
        TILES,
        /** The same while a terrain is open (F3-114). */
        TERRAIN,
        /** The same while a greybox shape is open for editing (F3-170). */
        SHAPE
    }

    public Command(String id, String menu, String name, String tooltip, List<Key> keys, Context context,
            BooleanSupplier allowed, BooleanSupplier checked, Runnable run) {
        this(id, menu, name, tooltip, keys, context, allowed, checked, run, null);
    }

    public Command {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(menu, "menu");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(tooltip, "tooltip");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(allowed, "allowed");
        Objects.requireNonNull(run, "run");
        keys = List.copyOf(keys);
    }

    /** The same command, run by something that prepares for it. */
    public Command through(Consumer<Runnable> runner) {
        return new Command(id, menu, name, tooltip, keys, context, allowed, checked,
                () -> runner.accept(run), now);
    }

    /** The same command with another text in the menu. */
    public Command showing(Supplier<String> now) {
        return new Command(id, menu, name, tooltip, keys, context, allowed, checked, run, now);
    }

    /** What the menu shows. */
    public String label() {
        return now == null ? name : now.get();
    }
}
