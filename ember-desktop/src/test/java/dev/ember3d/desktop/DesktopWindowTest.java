package dev.ember3d.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** DesktopWindow.setIcons (F3-054): the generated icons are set when present, nothing breaks when they are not. */
class DesktopWindowTest {

    @TempDir
    Path tmp;

    @Test
    void theGeneratedIconsAreSetFromTheClasspath() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve(DesktopWindow.ICON_FOLDER));
        for (int size : DesktopWindow.ICON_SIZES) {
            Files.write(folder.resolve("icon-" + size + ".png"), new byte[] {1});
        }
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {tmp.toUri().toURL()}, null)) {
            assertThat(DesktopWindow.setIcons(window, loader)).isEqualTo(5);
        }
        assertThat(DesktopGraphicsTest.field(window, "windowIconFileType")).isEqualTo(FileType.Classpath);
        assertThat((String[]) DesktopGraphicsTest.field(window, "windowIconPaths"))
                .containsExactly("ember/app-icons/icon-16.png", "ember/app-icons/icon-32.png",
                        "ember/app-icons/icon-48.png", "ember/app-icons/icon-128.png", "ember/app-icons/icon-256.png");
    }

    @Test
    void withoutGeneratedIconsTheSystemIconStays() throws Exception {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {tmp.toUri().toURL()}, null)) {
            assertThat(DesktopWindow.setIcons(window, loader)).isZero();
        }
        assertThat(DesktopGraphicsTest.field(window, "windowIconPaths")).isNull();
    }
}
