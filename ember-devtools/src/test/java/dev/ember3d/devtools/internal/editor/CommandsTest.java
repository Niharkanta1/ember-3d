package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Input.Keys;
import dev.ember3d.devtools.internal.editor.Command.Context;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Commands with their keys, contexts and search (F3-118). */
class CommandsTest {

    private final Commands commands = new Commands();
    private boolean allowed = true;

    private Command add(String id, String name, Context context, Key... keys) {
        Command c = new Command(id, "Menu", name, "What it does", List.of(keys), context, () -> allowed, null,
                () -> { });
        commands.add(c);
        return c;
    }

    private Command press(Key key, Context... active) {
        return commands.pressed(key::equals, List.of(active)::contains);
    }

    @Test
    void twoCommandsWithTheSameKeyAndContextAreRefusedWithBothNames() {
        add("scene.grid", "Grid", Context.SCENE, Key.of(Keys.G));
        assertThatThrownBy(() -> add("scene.grab", "Grab", Context.SCENE, Key.of(Keys.G)))
                .hasMessageContaining("scene.grid").hasMessageContaining("scene.grab");
        assertThatThrownBy(() -> add("scene.grid", "Other", Context.SCENE)).hasMessageContaining("scene.grid");
        add("panels.go", "Go", Context.PANELS, Key.of(Keys.G));   // another context
    }

    @Test
    void aKeyWorksOnlyWhereItsContextIsActiveAndTheNarrowestWins() {
        Command grid = add("scene.grid", "Grid", Context.SCENE, Key.of(Keys.G));
        assertThat(press(Key.of(Keys.G), Context.EVERYWHERE, Context.TYPING)).as("typing a G").isNull();
        assertThat(press(Key.of(Keys.G), Context.PANELS, Context.SCENE)).isSameAs(grid);
        Command go = add("panels.go", "Go", Context.PANELS, Key.of(Keys.G));
        assertThat(press(Key.of(Keys.G), Context.PANELS, Context.SCENE)).isSameAs(grid);
        assertThat(press(Key.of(Keys.G), Context.PANELS)).isSameAs(go);
        assertThat(press(Key.ctrl(Keys.G), Context.PANELS, Context.SCENE)).as("other modifiers").isNull();
        allowed = false;
        assertThat(press(Key.of(Keys.G), Context.PANELS, Context.SCENE)).isNull();
    }

    @Test
    void theUsersKeysTakeThePlaceOfTheStandardOnes() {
        Command undo = add("edit.undo", "Undo", Context.PANELS, Key.ctrl(Keys.Z));
        Command redo = add("edit.redo", "Redo", Context.PANELS, Key.ctrl(Keys.Y));
        assertThat(commands.change("edit.redo", List.of(Key.ctrl(Keys.Z)))).contains("Undo");
        assertThat(commands.change("edit.redo", List.of(Key.of(Keys.F9)))).isNull();
        assertThat(press(Key.of(Keys.F9), Context.PANELS)).isSameAs(redo);
        assertThat(press(Key.ctrl(Keys.Y), Context.PANELS)).isNull();
        assertThat(commands.change("edit.undo", List.of(Key.ctrl(Keys.Y)))).isNull();
        assertThat(commands.change("edit.redo", null)).as("its standard key is taken now").contains("Undo");
        assertThat(commands.change("edit.undo", List.of())).isNull();
        assertThat(commands.keyText(undo)).isEmpty();
        assertThat(commands.change("edit.redo", null)).isNull();
        assertThat(commands.changes()).containsOnlyKeys("edit.undo");
    }

    @Test
    void changesReadTogetherMayExchangeKeysAndConflictsAreLeftOut() {
        Command a = add("a", "A", Context.PANELS, Key.of(Keys.A));
        Command b = add("b", "B", Context.PANELS, Key.of(Keys.B));
        assertThat(commands.changeAll(Map.of("a", List.of(Key.of(Keys.B)), "b", List.of(Key.of(Keys.A))))).isEmpty();
        assertThat(commands.keyText(a)).isEqualTo("B");
        assertThat(commands.keyText(b)).isEqualTo("A");
        assertThat(commands.changeAll(Map.of("a", List.of(Key.of(Keys.B)), "gone", List.of()))).hasSize(2);
        assertThat(commands.keyText(a)).isEqualTo("A");
    }

    @Test
    void everyCommandOfTheEditorIsFoundByAPartOfItsNameAndNoKeysConflict() {
        Editor.commands(() -> null).forEach(commands::add);
        for (Command c : commands.all()) {
            String part = c.name().substring(c.name().length() / 2).toUpperCase(java.util.Locale.ROOT);
            assertThat(commands.search(part)).as(part).contains(c);
            assertThat(c.allowed().getAsBoolean()).as("no game runs").isFalse();
        }
        assertThat(commands.search("und").get(0).id()).isEqualTo("edit.undo");
        assertThat(commands.search("nothing like this")).isEmpty();
    }

    @Test
    void keysAreWrittenAndReadAsText() {
        for (Key key : List.of(Key.of(Keys.G), Key.ctrl(Keys.EQUALS), Key.ctrlShift(Keys.TAB), Key.of(Keys.F5),
                Key.of(Keys.FORWARD_DEL), Key.of(Keys.DEL), Key.ctrl(Keys.PLUS), Key.of(Keys.PAGE_UP),
                new Key(false, false, true, Keys.NUM_1), Key.ctrl(Keys.NUM_0))) {
            assertThat(Key.parse(key.toString())).as(key.toString()).isEqualTo(key);
        }
        assertThat(Key.parse("ctrl + shift + z")).isEqualTo(Key.ctrlShift(Keys.Z));
        assertThatThrownBy(() -> Key.parse("Ctrl+Nonsense")).hasMessageContaining("Nonsense");
    }
}
