package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Keys;
import dev.ember3d.devtools.internal.editor.Commands;
import dev.ember3d.devtools.internal.editor.Key;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The user's keys (F3-118), with the program's real commands. */
class KeysFileTest {

    @TempDir
    Path dir;
    private Path file;
    private KeysFile keys;

    @BeforeEach
    void setUp() {
        file = dir.resolve("keys.json");
        keys = new KeysFile(file);
    }

    private Commands commands() {
        return new EditorProgram(dir, new ProjectList(dir, dir.resolve("projects.json")), new Workspace(dir), null)
                .commands();
    }

    @Test
    void theProgramsCommandsHaveNoConflictAndKeepTheUsersKeys() {
        Commands first = commands();
        assertThat(first.change("scene.grid", List.of(Key.of(Keys.F9)))).isNull();
        assertThat(first.change("file.close", List.of())).isNull();
        keys.write(first);
        Commands second = commands();
        keys.readInto(second);
        assertThat(second.changes()).isEqualTo(first.changes()).hasSize(2);
        assertThat(second.keyText(second.find("scene.grid"))).isEqualTo("F9");
    }

    @Test
    void whatCannotBeUsedIsLeftOutAndTheRestHolds() throws IOException {
        Files.writeString(file, "{\"version\": 1, \"keys\": {\"scene.grid\": \"F9\", \"edit.undo\": [\"Nonsense\"],"
                + " \"no.such\": [\"F8\"], \"edit.redo\": [\"Ctrl+Z\"]}}");
        Commands commands = commands();
        keys.readInto(commands);
        assertThat(commands.changes()).containsOnlyKeys("scene.grid");
        assertThat(file).as("it is still the user's").exists();
    }

    @Test
    void aBrokenFileIsSetAside() throws IOException {
        Files.writeString(file, "{ not json");
        Commands commands = commands();
        keys.readInto(commands);
        assertThat(commands.changes()).isEmpty();
        assertThat(file).doesNotExist();
        assertThat(dir.resolve("keys.json.broken")).hasContent("{ not json");
    }
}
