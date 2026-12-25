package dev.ember3d.buildlogic;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Names, versions and the icon of an exported program (F3-173). */
class ExportDesktopTest {

    @Test
    void namesAreForEverySystem() {
        assertThat(ExportDesktop.fileName("Tumble Valley")).isEqualTo("Tumble Valley");
        assertThat(ExportDesktop.fileName("Who? Me: a/b \\ \"c\".")).isEqualTo("Who Me a b c");
        assertThat(ExportDesktop.fileName("...")).isEqualTo("Game");
    }

    @Test
    void versionsAreNumbersOnly() {
        assertThat(ExportDesktop.numbers("1.2.0-SNAPSHOT")).isEqualTo("1.2.0");
        assertThat(ExportDesktop.numbers("2.1")).isEqualTo("2.1");
        assertThat(ExportDesktop.numbers("beta")).isEqualTo("1.0.0");
    }

    @Test
    void theIconHasAllSizes(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("icon.ico");
        AppIcons.writeIco(new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB), file);
        byte[] all = Files.readAllBytes(file);
        ByteBuffer in = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(in.getShort(2)).isEqualTo((short) 1);
        assertThat(in.getShort(4)).isEqualTo((short) AppIcons.WINDOW_SIZES.length);
        for (int i = 0; i < AppIcons.WINDOW_SIZES.length; i++) {
            int entry = 6 + 16 * i;
            assertThat(in.get(entry) & 255).isEqualTo(AppIcons.WINDOW_SIZES[i] & 255);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(all, in.getInt(entry + 12), in.getInt(entry + 8)));
            assertThat(image.getWidth()).isEqualTo(AppIcons.WINDOW_SIZES[i]);
        }
    }
}
