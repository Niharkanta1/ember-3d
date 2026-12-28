package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Finding classes and the code that uses them (F3-168, ED-014). */
class CodeIndexTest {

    @TempDir
    Path repo;

    private Path write(String path, String text) throws IOException {
        Path file = repo.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    @BeforeEach
    void repository() throws IOException {
        write("kits/kit-a/src/main/java/kit/common/Health.java", """
                package kit.common;

                /** The class Health of a thing. */
                public final class Health {
                    public static final class Bar { }
                    Health copy() { return new Health(); }
                }
                """);
        write("kits/kit-a/src/main/java/kit/common/HealthSystem.java", """
                package kit.common;
                class HealthSystem { Health h; }
                """);
        write("demos/shared/core/src/main/java/s/Play.java", """
                package s;

                import kit.common.Health;

                class Play {
                    // Health in a comment
                    /* and Health
                       here */
                    String a = "Health \\" Health";
                    String b = \"""
                        Health " in a block
                        \""";
                    char c = '"';
                    Health h = new Health();
                    Health.Bar bar;
                    HealthSystem no;
                    Object x = this.Health;
                }
                """);
        write("demos/game/core/src/main/java/g/Hud.java", """
                package g;
                import kit.common.*;
                class Hud { Health h; }
                """);
        write("demos/game/core/src/main/java/g/Whole.java", """
                package g;
                class Whole {
                    kit.common.Health h;
                    Health notOurs;
                }
                """);
        write("demos/game/core/src/main/java/g/Other.java", """
                package g;
                import kit.common.*;
                import other.Health;
                class Other { Health h; }
                """);
        write("demos/game/core/src/main/java/other/Health.java", "package other;\nclass Health { }\n");
        write("demos/game/core/src/test/java/g/HudTest.java", "package g;\nimport kit.common.Health;\nclass T { Health h; }");
        write("demos/game/core/build/gen/g/Made.java", "package g;\nimport kit.common.Health;\nclass Made { Health h; }");
    }

    private CodeIndex read() {
        return CodeIndex.read(repo, repo.resolve("demos/game"), List.of(repo.resolve("demos/shared/core/src/main"),
                repo.resolve("demos/game/core/src/main")));
    }

    private static List<String> names(List<CodeIndex.Place> places) {
        return places.stream().map(p -> p.group() + " " + p.file().getFileName() + ":" + p.line()).toList();
    }

    @Test
    void usesAreInGroupsWithoutCommentsQuotesImportsAndTheClassItself() {
        assertThat(names(read().uses("kit.common.Health"))).containsExactly("GAME Hud.java:3", "GAME Whole.java:3",
                "SHARED Play.java:14", "SHARED Play.java:15", "ENGINE HealthSystem.java:2");
        assertThat(names(read().uses("other.Health"))).containsExactly("GAME Other.java:4");
        assertThat(names(read().uses("kit.common.Health$Bar"))).containsExactly("SHARED Play.java:15");
        assertThat(read().uses("kit.common.Health").get(2).text()).isEqualTo("Health h = new Health();");
    }

    @Test
    void aClassIsFoundByItsPackageAndAlsoInsideAnother() {
        CodeIndex index = read();
        assertThat(index.declaration("kit.common.Health").line()).as("not the comment").isEqualTo(4);
        assertThat(index.declaration("kit.common.Health$Bar").line()).isEqualTo(5);
        assertThat(index.declaration("other.Health").file()).endsWith(Path.of("other/Health.java"));
        assertThat(index.has("kit.common.Health$Bar")).isTrue();
        assertThat(index.has("java.lang.String")).isFalse();
        assertThat(index.declaration("java.lang.String")).isNull();
        assertThat(index.has("g.HudTest")).isFalse();
        assertThat(index.has("g.Made")).isFalse();
    }

    @Test
    void aChangedFileIsReadAgainAndAMovedLineIsFollowed() throws IOException {
        CodeIndex index = read();
        assertThat(index.refreshed()).isSameAs(index);
        CodeIndex.Place place = index.uses("kit.common.Health").get(0);
        Path hud = write("demos/game/core/src/main/java/g/Hud.java",
                "package g;\n\n\nimport kit.common.*;\nclass Hud { Health h; }\n");
        Files.setLastModifiedTime(hud, FileTime.fromMillis(Files.getLastModifiedTime(hud).toMillis() + 5000));
        assertThat(CodeIndex.lineNow(place)).isEqualTo(5);
        assertThat(names(index.refreshed().uses("kit.common.Health"))).startsWith("GAME Hud.java:5");
        write("demos/game/core/src/main/java/g/Hud.java", "package g;\n");
        assertThat(CodeIndex.lineNow(place)).as("gone").isZero();
    }

    /** The whole repository, as the editor reads it: budgets of F3-168. */
    @Test
    @Tag("timing")
    void theRepositoryIsReadInTime() {
        Path real = Path.of(System.getProperty("ember.repo"));
        long start = System.nanoTime();
        CodeIndex index = CodeIndex.read(real, real.resolve("demos/demo-fps-hd"),
                List.of(real.resolve("demos/fps-common/core/src/main")));
        long read = System.nanoTime();
        List<String> uses = names(index.uses("dev.ember3d.kit.common.Health"));
        long asked = System.nanoTime();
        index.refreshed();
        long refreshed = System.nanoTime();
        index.uses("dev.ember3d.kit.common.Health");
        long again = System.nanoTime();
        System.out.printf("%d files read in %d ms; uses of Health in %d ms, a second time %d ms; looking for changed files"
                + " %d ms%n", index.size(), (read - start) / 1_000_000, (asked - read) / 1_000_000,
                (again - refreshed) / 1_000_000, (refreshed - asked) / 1_000_000);
        assertThat(uses).anyMatch(u -> u.startsWith("GAME Hud.java")).anyMatch(u -> u.startsWith("SHARED LevelPlay.java"))
                .anyMatch(u -> u.startsWith("SHARED Pilot.java")).anyMatch(u -> u.startsWith("ENGINE HealthSystem.java"));
        assertThat(read - start).as("with room for a busy computer").isLessThan(10_000_000_000L);
    }
}
