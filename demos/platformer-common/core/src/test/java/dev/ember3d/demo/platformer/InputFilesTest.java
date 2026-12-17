package dev.ember3d.demo.platformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.TouchControlsConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The demos' input files have what their scenes ask for (F3-070, F3-071). A scene that shows or hides an on-screen
 * button the file does not have ends the game.
 */
class InputFilesTest {

    @Test
    void theSideViewHasItsButtons() throws Exception {
        assertThat(buttons("input-side-view.json")).containsExactlyInAnyOrder("jump", "call", "pause");
    }

    @Test
    void theThirdPersonViewHasItsButtons() throws Exception {
        assertThat(buttons("input-third-person.json")).containsExactlyInAnyOrder("jump", "call", "pause", "drop");
    }

    /** Reads a file as the game does, which refuses unknown keys. */
    private static List<String> buttons(String file) throws Exception {
        String text = Files.readString(Path.of("assets", file), StandardCharsets.UTF_8);
        InputBindings bindings = InputBindings.parse(new JsonReader().parse(text), file);
        assertThat(bindings.actions()).contains("jump", "drop", "call", "pause", "ui_confirm", "ui_back");
        return bindings.touchControls().buttons().stream().map(TouchControlsConfig.Button::action).toList();
    }
}
