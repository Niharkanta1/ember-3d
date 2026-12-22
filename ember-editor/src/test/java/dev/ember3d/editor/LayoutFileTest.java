package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The remembered layout (F3-118). */
class LayoutFileTest {

    private static final String INI = """
            [Window][Scene###scene]
            Pos=304,20
            Size=880,650
            Collapsed=0
            DockId=0x00000001,0

            [Table][0x1234,4]
            Column 0  Weight=1.0000

            [Docking][Data]
            DockSpace     ID=0x08BD597D Window=0x1BBC0F80 Pos=0,20 Size=1600,860 Split=X
              DockNode    ID=0x00000001 Parent=0x08BD597D SizeRef=304,860
            """;

    @TempDir
    Path dir;
    private Path file;
    private LayoutFile layout;

    @BeforeEach
    void setUp() {
        file = dir.resolve("layout.ini");
        layout = new LayoutFile(file);
    }

    @Test
    void readsWhatItWrote() {
        assertThat(layout.read()).as("the first start").isNull();
        layout.write(INI);
        assertThat(layout.read()).endsWith(INI);
    }

    @Test
    void aBrokenOneIsSetAside() throws IOException {
        for (String broken : new String[] {"", "garbage", "; Ember3D editor layout 1\n[Window][A]\n\u0000\u0001\n",
                "; Ember3D editor layout 1\n[Window][A]\nPos=1,2\n"}) {
            Files.writeString(file, broken);
            assertThat(layout.read()).isNull();
            assertThat(file).doesNotExist();
            assertThat(dir.resolve("layout.ini.broken")).hasContent(broken);
        }
    }

    @Test
    void oneOfAnotherVersionIsNotUsedAndNotBroken() throws IOException {
        Files.writeString(file, "; Ember3D editor layout 0\n" + INI);
        assertThat(layout.read()).isNull();
        assertThat(file).exists();
    }
}
