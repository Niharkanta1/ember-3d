package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.PanelFlags;
import dev.ember3d.devtools.internal.editor.Command;
import org.junit.jupiter.api.Test;

/** Every command is in a menu that is shown (F3-125). The scripted checks look at the program's own as well. */
class MenusTest {

    @Test
    void everyCommandOfTheToolsHasAMenu() {
        for (Command c : EmbeddedTools.commands(() -> null, new PanelFlags())) {
            assertThat(EditorProgram.MENUS).as(c.id()).contains(c.menu());
        }
    }
}
