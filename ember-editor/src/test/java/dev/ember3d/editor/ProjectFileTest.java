package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectFileTest {

    @TempDir
    Path repo;

    private Path project(String path, String json) throws IOException {
        Path folder = Files.createDirectories(repo.resolve(path));
        Files.writeString(folder.resolve("project.json"), json);
        return folder;
    }

    private static String json(String name) {
        return "{ \"version\": 1, \"name\": \"" + name + "\", \"core\": \":games:x:core\", \"project\": \"a.B\" }";
    }

    @Test
    void readsAFileAndPutsAssetsWhereTheCoreHasThem() throws IOException {
        ProjectFile file = ProjectFile.read(project("games/one", json("One")));
        assertThat(file.name()).isEqualTo("One");
        assertThat(file.id()).isEqualTo("one");
        assertThat(file.assets()).isEqualTo(repo.resolve("games/one/core/assets"));
        assertThat(file.saves()).startsWithRaw(repo.resolve("games/one/build"));
    }

    @Test
    void theStartMapIsWrittenAndNothingElseChanges() throws IOException {
        Path folder = project("demos/one", json("One"));
        ProjectFile file = ProjectFile.read(folder);
        assertThat(file.startMap()).isNull();
        assertThat(file.isGame()).isFalse();
        assertThat(file.withStartMap("map.a").startMap()).isEqualTo("map.a");
        String once = Files.readString(folder.resolve("project.json"));
        assertThat(once).startsWith(json("One").replace(" }", ",")).contains("\"startMap\": \"map.a\"");
        ProjectFile again = ProjectFile.read(folder).withStartMap("map.b");
        assertThat(again).isEqualTo(new ProjectFile(folder, "One", file.core(), "a.B", file.assets(), "map.b"));
        assertThat(Files.readString(folder.resolve("project.json"))).isEqualTo(once.replace("map.a", "map.b"));
    }

    @Test
    void wrongFilesSayWhatIsWrong() throws IOException {
        assertThatThrownBy(() -> ProjectFile.read(project("a", "{ nonsense"))).hasMessageContaining("not JSON");
        assertThatThrownBy(() -> ProjectFile.read(project("b", "{ \"version\": 2 }"))).hasMessageContaining("version");
        assertThatThrownBy(() -> ProjectFile.read(project("c", json("C").replace("\"core\"", "\"kore\""))))
                .hasMessageContaining("kore");
        assertThatThrownBy(() -> ProjectFile.read(project("d", json("D").replace(":games:x:core", "x; rm"))))
                .hasMessageContaining("Gradle path");
        assertThatThrownBy(() -> ProjectFile.read(project("e", json("E").replace("a.B", ""))))
                .hasMessageContaining("project");
    }

    @Test
    void theLastOpenedComesFirstAlsoInTheNextRun() throws IOException {
        project("games/one", json("One"));
        project("demos/two", json("Two"));
        project("demos/three", json("Three"));
        project("demos/broken", "[]");
        Files.createDirectories(repo.resolve("demos/no-project"));
        Path recent = repo.resolve("home/editor/projects.json");
        ProjectList list = new ProjectList(repo, recent);
        assertThat(list.projects()).extracting(ProjectFile::name).containsExactly("One", "Three", "Two");
        assertThat(list.problems()).singleElement().asString().contains("broken");
        list.opened(list.find("two"));
        list.opened(list.find("three"));
        assertThat(new ProjectList(repo, recent).projects()).extracting(ProjectFile::name)
                .containsExactly("Three", "Two", "One");
    }

    @Test
    void everyGameAndDemoOfTheRepositoryIsAProject() throws IOException {
        Path real = Path.of(System.getProperty("ember.repo"));
        ProjectList list = new ProjectList(real, repo.resolve("none.json"));
        assertThat(list.problems()).isEmpty();
        assertThat(list.projects()).hasSizeGreaterThanOrEqualTo(13);
        for (ProjectFile file : list.projects()) {
            assertThat(file.assets().resolve("manifest.json")).as(file.name()).exists();
            String source = "core/src/main/java/" + file.project().replace('.', '/') + ".java";
            assertThat(file.folder().resolve(source)).exists();
            assertThat(file.core())
                    .isEqualTo(":" + file.folder().getParent().getFileName() + ":" + file.id() + ":core");
        }
        for (String parent : List.of("games", "demos")) {
            try (var folders = Files.list(real.resolve(parent))) {
                folders.map(f -> f.getFileName().toString())
                        .filter(n -> parent.equals("games") || n.startsWith("demo-"))
                        .filter(n -> Files.isDirectory(real.resolve(parent).resolve(n).resolve("core/src")))
                        .forEach(n -> assertThat(list.find(n)).as(n).isNotNull());
            }
        }
    }

    @Test
    void newGamesTakeOnlyPlainNames() {
        assertThat(EditorProgram.newGameProblem("my-game", "My Game 2", "com.example.mygame")).isNull();
        assertThat(EditorProgram.newGameProblem("My Game", "My Game", "com.example")).isNotNull();
        assertThat(EditorProgram.newGameProblem("my-game", "A & del", "com.example")).isNotNull();
        assertThat(EditorProgram.newGameProblem("my-game", "", "com.example")).isNotNull();
        assertThat(EditorProgram.newGameProblem("my-game", "My Game", "game")).isNotNull();
    }
}
