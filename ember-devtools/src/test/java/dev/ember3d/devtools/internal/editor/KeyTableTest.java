package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.editor.Command.Context;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Blender's keys (EDITOR_REQUIREMENTS 5.2) mean the right commands while the pointer is in the scene (F3-107). */
class KeyTableTest {

    private final Commands commands = new Commands();

    @BeforeEach
    void add() {
        Editor.commands(() -> null).forEach(commands::add);
    }

    @ParameterizedTest
    @CsvSource({"Numpad 1, view.front", "Numpad 3, view.right", "Numpad 7, view.top", "Ctrl+Numpad 1, view.back",
        "Ctrl+Numpad 3, view.left", "Ctrl+Numpad 7, view.bottom", "1, view.front", "Numpad 5, view.perspective",
        "Numpad 0, view.game", "Numpad ., scene.frame", "Home, scene.frameAll", "Shift+`, view.fly",
        "B, edit.selectBox", "A, edit.selectAll", "Alt+A, edit.selectNone", "G, transform.move",
        "R, transform.rotate", "S, transform.scale", "Alt+G, transform.resetMove", "Alt+R, transform.resetRotate",
        "Alt+S, transform.resetScale", "Shift+D, edit.duplicate", "Shift+A, edit.add", "X, edit.delete",
        "Delete, edit.delete", "H, edit.hide", "Alt+H, edit.showAll", "Shift+H, edit.hideOthers",
        "Ctrl+P, edit.parent", "Alt+P, edit.clearParent", "N, view.panel", "T, view.toolbar", "Ctrl+Z, edit.undo",
        "Ctrl+Shift+Z, edit.redo", "., transform.each", "End, transform.fall"})
    void aKeyOfTheTableHasItsCommand(String key, String id) {
        Key pressed = Key.parse(key);
        List<Command> found = commands.all().stream().filter(c -> commands.keys(c).contains(pressed)
                && (c.context() == Context.TILES) == id.startsWith("tiles.")
                && (c.context() == Context.TERRAIN) == id.startsWith("terrain.")
                && (c.context() == Context.SHAPE) == id.startsWith("shape.")).toList();
        assertThat(found).extracting(Command::id).containsExactly(id);
    }

    /** Painting has keys of its own, which go before those of the scene (F3-110). */
    @ParameterizedTest
    @CsvSource({"B, tiles.brush", "L, tiles.line", "R, tiles.rectangle", "Shift+R, tiles.room", "F, tiles.fill",
        "I, tiles.pick", "C, tiles.select", "Q, tiles.turnLeft", "E, tiles.turnRight", "M, tiles.mirror",
        "Page Up, tiles.storeyUp", "Page Down, tiles.storeyDown", "G, tiles.move", "Shift+D, tiles.duplicate",
        "Ctrl+V, tiles.paste", "X, tiles.delete", "Escape, tiles.stop"})
    void aKeyOfTheTileBuilderHasItsCommand(String key, String id) {
        aKeyOfTheTableHasItsCommand(key, id);
    }

    /** So has editing a greybox shape (F3-170). */
    @ParameterizedTest
    @CsvSource({"1, shape.corners", "2, shape.edges", "3, shape.faces", "E, shape.extrude", "I, shape.inset",
        "K, shape.cut", "X, shape.delete", "Delete, shape.delete", "F, shape.fill", "M, shape.merge",
        "A, shape.all"})
    void aKeyOfShapeEditingHasItsCommand(String key, String id) {
        aKeyOfTheTableHasItsCommand(key, id);
    }

    /** So has sculpting (F3-114). */
    @ParameterizedTest
    @CsvSource({"R, terrain.raise", "S, terrain.smooth", "L, terrain.level", "U, terrain.rough", "E, terrain.erase",
        "P, terrain.ramp", "M, terrain.stamp", "W, terrain.rain", "O, terrain.hole", "F, terrain.size",
        "Shift+F, terrain.strength", "Q, terrain.turnLeft", "Shift+Q, terrain.turnRight", "Escape, terrain.stop",
        "B, terrain.paint", "T, terrain.path", "K, terrain.water", "X, terrain.delete", "G, terrain.grass",
        "Y, terrain.trees", "J, terrain.objects"})
    void aKeyOfSculptingHasItsCommand(String key, String id) {
        aKeyOfTheTableHasItsCommand(key, id);
    }

    @Test
    void theKeysAreWrittenAsTheyAreRead() {
        for (Command c : commands.all()) {
            for (Key key : c.keys()) {
                assertThat(Key.parse(key.toString())).as(c.id()).isEqualTo(key);
            }
        }
    }

    /** A letter without Ctrl must not work while text is typed. */
    @Test
    void lettersNeverWorkWhileTyping() {
        for (Command c : commands.all()) {
            for (Key key : c.keys()) {
                if (!key.ctrl() && !key.alt() && key.toString().replace("Shift+", "").length() == 1) {
                    assertThat(c.context()).as(c.id()).isGreaterThanOrEqualTo(Context.PANELS);
                }
            }
        }
    }
}
