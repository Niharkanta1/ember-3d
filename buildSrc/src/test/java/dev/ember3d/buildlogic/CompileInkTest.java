package dev.ember3d.buildlogic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What becomes of inklecate's output (F3-132). */
class CompileInkTest {

    @TempDir
    Path folder;

    @Test
    void theByteOrderMarkGoes() throws IOException {
        Path story = Files.writeString(folder.resolve("a.ink.json"), "\uFEFF{\"inkVersion\":21}");
        CompileInk.tidy(story);
        assertThat(Files.readString(story)).isEqualTo("{\"inkVersion\":21}");
        CompileInk.tidy(story);
        assertThat(Files.readString(story)).isEqualTo("{\"inkVersion\":21}");
    }

    @Test
    void somethingElseIsRefused() throws IOException {
        Path other = Files.writeString(folder.resolve("b.ink.json"), "{}");
        assertThatThrownBy(() -> CompileInk.tidy(other)).hasMessageContaining("no compiled Ink story");
    }
}
