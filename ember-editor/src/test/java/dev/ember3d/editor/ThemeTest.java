package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The colours of the editor (F3-171). */
class ThemeTest {

    @TempDir
    Path dir;

    /** 4.5 to 1 is what WCAG asks for small letters, 3 for what can be seen without reading. */
    @Test
    void wordsCanBeReadInEveryTheme() {
        for (Theme t : Theme.ALL) {
            for (int ground : new int[] {t.panel(), t.back(), t.raised(), t.field(), t.button(), t.chosen()}) {
                assertThat(Theme.contrast(t.text(), ground)).as("%s: text on %06x", t.id(), ground)
                        .isGreaterThan(4.5);
            }
            for (int ground : new int[] {t.panel(), t.back(), t.raised(), t.field()}) {
                assertThat(Theme.contrast(t.muted(), ground)).as("%s: quiet text on %06x", t.id(), ground)
                        .isGreaterThan(3.5);
            }
            assertThat(Theme.contrast(t.onAccent(), t.accent())).as("%s: on the accent", t.id()).isGreaterThan(2.9);
            assertThat(Theme.contrast(t.accent(), t.panel())).as("%s: the accent", t.id()).isGreaterThan(2.9);
        }
        assertThat(Theme.contrast(0x000000, 0xFFFFFF)).isEqualTo(21.0);
        assertThat(Theme.ALL).extracting(Theme::id).doesNotHaveDuplicates();
    }

    @Test
    void theChoiceIsRemembered() {
        Workspace first = new Workspace(dir);
        assertThat(first.theme).isEqualTo("ember");
        first.theme = "daylight";
        first.systemLetters = false;
        first.greybox.sides[0] = 24;
        first.greybox.material = "material.brick";
        first.greybox.numbers().get(0)[0] = 0.5f;
        first.saveChanges();
        Workspace next = new Workspace(dir);
        assertThat(next.theme).isEqualTo("daylight");
        assertThat(next.systemLetters).isFalse();
        assertThat(next.greybox.sides[0]).isEqualTo(24);
        assertThat(next.greybox.material).isEqualTo("material.brick");
        assertThat(next.greybox.numbers().get(0)[0]).isEqualTo(0.5f);
    }

    @Test
    void anUnknownThemeIsTheFirst() throws Exception {
        Files.writeString(dir.resolve("workspace.json"), "{ \"theme\": \"of-the-future\" }");
        assertThat(new Workspace(dir).theme).isEqualTo("ember");
    }

    @Test
    void lettersAreFoundOrNot() throws Exception {
        Path font = Files.createDirectories(dir.resolve("Windows/Fonts")).resolve("a.ttf");
        Files.writeString(font, "");
        assertThat(Look.found(List.of("Windows/Fonts/none.ttf", "Windows/Fonts/a.ttf"), dir.toString()))
                .isEqualTo(font);
        assertThat(Look.found(List.of("/no/such/font.ttf"), dir.toString())).isNull();
    }
}
