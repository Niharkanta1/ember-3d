package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.editor.Export.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Which exports there are, what is missing for them, and what they made (F3-173). */
class ExportTest {

    @TempDir
    Path repo;

    private ProjectFile project() {
        Path folder = repo.resolve("games/a");
        return new ProjectFile(folder, "A", ":games:a:core", "x.A", folder.resolve("core/assets"), null);
    }

    @Test
    void eachHasItsTask() {
        assertThat(Export.task(project(), Target.PROGRAM)).isEqualTo(":games:a:desktop:exportDesktop");
        assertThat(Export.task(project(), Target.APK)).isEqualTo(":games:a:android:exportApk");
        assertThat(Export.task(project(), Target.BUNDLE)).isEqualTo(":games:a:android:exportBundle");
        assertThat(Target.PROGRAM.title("Windows 11")).contains(".exe");
        assertThat(Target.PROGRAM.title("Mac OS X")).contains(".app");
    }

    @Test
    void whatIsMissingIsSaid() throws Exception {
        assertThat(Export.problem(repo, project(), Target.PROGRAM, null)).contains("no desktop module");
        for (String module : List.of("desktop", "android")) {
            Files.createDirectories(repo.resolve("games/a/" + module));
            Files.writeString(repo.resolve("games/a/" + module + "/build.gradle"), "");
        }
        assertThat(Export.problem(repo, project(), Target.PROGRAM, null)).isNull();
        assertThat(Export.problem(repo, project(), Target.APK, null)).contains("Android SDK");
        assertThat(Export.problem(repo, project(), Target.APK, "D:/Sdk")).isNull();
        Files.writeString(repo.resolve("local.properties"), "# mine\nsdk.dir=D:/Sdk\n");
        assertThat(Export.problem(repo, project(), Target.BUNDLE, null)).isNull();
    }

    @Test
    void whatWasMadeIsReadFromTheBuild() throws Exception {
        Path exe = Files.createDirectories(repo.resolve("exports/A game")).resolve("A game.exe");
        Files.write(exe, new byte[10]);
        Files.write(exe.resolveSibling("more.dll"), new byte[30]);
        Path apk = repo.resolve("exports/A 1.0 test-key.apk");
        Files.write(apk, new byte[7]);
        assertThat(Export.made(List.of("> gradlew x", "Exported: " + exe, "warning: Exported: nothing",
                "Exported: " + apk, "Exported: " + repo.resolve("gone.zip"), "Exported: \0", "Done")))
                .containsExactly(new Export.Made(exe, 40L, false), new Export.Made(apk, 7L, true));
        assertThat(new Export.Made(exe, 0, false).isProgram()).isTrue();
    }

    /** Every game of this repository can be exported for computers; so can the template of a new one. */
    @Test
    void everyDesktopModuleHasTheTask() throws Exception {
        Path root = Path.of(System.getProperty("ember.repo"));
        assertThat(Files.readString(root.resolve("gradle/ember-desktop-app.gradle"))).contains("'exportDesktop'");
        assertThat(Files.readString(root.resolve("gradle/ember-android-app.gradle"))).contains("exportApk:")
                .contains("exportBundle:");
        assertThat(Files.readString(root.resolve("games/tumble-valley/desktop/build.gradle")))
                .contains("ember-desktop-app.gradle");
    }
}
