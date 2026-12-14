package dev.ember3d.buildlogic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppIconsTest {

    @TempDir
    Path tmp;

    /** A tall opaque red image like the logo's proportions (1199 x 1312). */
    private static BufferedImage tall() {
        BufferedImage image = new BufferedImage(1199, 1312, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                image.setRGB(x, y, 0xFFFF0000);
            }
        }
        return image;
    }

    @Test
    void fittingKeepsTheAspectCentresAndLeavesTheMarginTransparent() {
        BufferedImage icon = AppIcons.fit(tall(), 192, AppIcons.CONTENT);
        assertThat(icon.getWidth()).isEqualTo(192);
        assertThat(icon.getHeight()).isEqualTo(192);
        // the longer side (height) fills 92%: about 177 px, the width 1199/1312 of it: about 161 px
        int top = 0;
        while (alpha(icon, 96, top) == 0) {
            top++;
        }
        int left = 0;
        while (alpha(icon, left, 96) == 0) {
            left++;
        }
        assertThat(top).isBetween(6, 9);
        assertThat(left).isBetween(14, 18);
        assertThat(alpha(icon, 0, 0)).isZero();
        assertThat(icon.getRGB(96, 96)).isEqualTo(0xFFFF0000);
    }

    @Test
    void androidGetsFiveDensitiesRoundAndAdaptiveIcons() throws IOException {
        AppIcons.writeAndroid(tall(), tmp, new Color(0x1A, 0x1C, 0x26));
        int[] legacy = {48, 72, 96, 144, 192};
        int[] foreground = {108, 162, 216, 324, 432};
        for (int i = 0; i < AppIcons.DENSITIES.length; i++) {
            Path dir = tmp.resolve("mipmap-" + AppIcons.DENSITIES[i]);
            assertThat(size(dir.resolve("ic_launcher.png"))).isEqualTo(legacy[i]);
            assertThat(size(dir.resolve("ic_launcher_round.png"))).isEqualTo(legacy[i]);
            assertThat(size(dir.resolve("ic_launcher_foreground.png"))).isEqualTo(foreground[i]);
        }
        assertThat(tmp.resolve("mipmap-anydpi-v26/ic_launcher.xml")).content()
                .contains("@color/ember_icon_background", "@mipmap/ic_launcher_foreground");
        assertThat(tmp.resolve("mipmap-anydpi-v26/ic_launcher_round.xml")).exists();
        assertThat(tmp.resolve("values/ember_icon_colors.xml")).content().contains("#1A1C26");
    }

    @Test
    void desktopGetsTheWindowSizesAndOldFilesAreRemoved() throws IOException {
        Files.writeString(Files.createDirectories(tmp.resolve("old")).resolve("stale.txt"), "x");
        AppIcons.writeDesktop(tall(), tmp);
        for (int size : AppIcons.WINDOW_SIZES) {
            assertThat(size(tmp.resolve(AppIcons.WINDOW_FOLDER + "icon-" + size + ".png"))).isEqualTo(size);
        }
        assertThat(tmp.resolve("old")).doesNotExist();
    }

    @Test
    void aModulesOwnIconWinsOverTheDefault() throws IOException {
        File defaultIcon = tmp.resolve("default.png").toFile();
        File app = Files.createDirectories(tmp.resolve("my-game")).toFile();
        assertThat(AppIcons.sourceFor(app, defaultIcon)).isEqualTo(defaultIcon);
        Files.writeString(app.toPath().resolve(AppIcons.OVERRIDE), "png");
        assertThat(AppIcons.sourceFor(app, defaultIcon)).isEqualTo(new File(app, AppIcons.OVERRIDE));
    }

    @Test
    void aMissingOrUnreadableImageNamesTheFile() throws IOException {
        assertThatThrownBy(() -> AppIcons.read(tmp.resolve("none.png").toFile()))
                .hasMessageContaining("App icon not found").hasMessageContaining("none.png");
        Path bad = Files.writeString(tmp.resolve("icon.png"), "not a png");
        assertThatThrownBy(() -> AppIcons.read(bad.toFile()))
                .hasMessageContaining("not a readable image").hasMessageContaining("icon.png");
    }

    @Test
    void theDefaultLogoFitsIntoAllSizes() throws IOException {
        BufferedImage logo = AppIcons.read(new File("../assets-src/icons/ember3d.png"));
        assertThat(logo.getWidth()).isEqualTo(1199);
        assertThat(AppIcons.fit(logo, 16, AppIcons.CONTENT).getWidth()).isEqualTo(16);
        assertThat(alpha(AppIcons.fit(logo, 192, AppIcons.CONTENT), 0, 0)).as("transparent corner").isZero();
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }

    private static int size(Path png) throws IOException {
        BufferedImage image = ImageIO.read(png.toFile());
        assertThat(image.getHeight()).isEqualTo(image.getWidth());
        return image.getWidth();
    }
}
