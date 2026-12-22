package dev.ember3d.tools.newgame;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.tools.newgame.NewGame.GeneratorException;
import dev.ember3d.tools.newgame.NewGame.Options;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NewGameTest {

    private static final Path REPO = Path.of(System.getProperty("ember.repo", "../.."));

    @TempDir
    Path target;

    // ------------------------------------------------------------------------------------------------
    // Options (ported from Ember2D)
    // ------------------------------------------------------------------------------------------------

    @Test
    void defaultsComeFromTheName() {
        Options options = Options.of("forest-run", "com.example.forest", null, null);
        assertThat(options.problems()).isEmpty();
        assertThat(options.title()).isEqualTo("Forest Run");
        assertThat(options.template()).isEqualTo("blank");
        assertThat(options.className()).isEqualTo("ForestRunGame");
        assertThat(options.componentsClassName()).isEqualTo("ForestRunComponents");
    }

    @Test
    void aNameEndingInGameIsNotDoubled() {
        Options options = Options.of("space-game", "com.example.space", "", "");
        assertThat(options.className()).isEqualTo("SpaceGame");
        assertThat(options.componentsClassName()).isEqualTo("SpaceGameComponents");
    }

    @ParameterizedTest
    @ValueSource(strings = {"My-Game", "my_game", "1game", "my--game", "game-", "-game",
            "a-very-long-name-that-goes-on-and-on-and-on"})
    void badNamesAreRefused(String name) {
        assertThat(Options.of(name, "com.example.game", "Title", "blank").problems())
                .anySatisfy(p -> assertThat(p).contains("gameName"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"game", "com.Example.game", "com.example.class", "com..game", "com.example.2d",
            "dev.ember3d.game", "dev.ember3d", "dev.ember3d.games", "dev.ember3d.gamesx.mine",
            "com.example-x.game"})
    void badPackagesAreRefused(String pkg) {
        assertThat(Options.of("my-game", pkg, "Title", "blank").problems())
                .anySatisfy(p -> assertThat(p).contains("gamePackage"));
    }

    @Test
    void demoPackagesAreAllowedButNotTheTemplatesOwn() {
        assertThat(Options.of("my-game", "dev.ember3d.demo.mine", null, "blank").problems()).isEmpty();
        assertThat(Options.of("my-game", "dev.ember3d.games.mine", null, "blank").problems()).isEmpty();
        assertThat(Options.of("my-game", "dev.ember3d.demo.empty", null, "blank").problems())
                .anySatisfy(p -> assertThat(p).contains("template's own package"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Say \"hi\"", "Bob's Game", "A & B", "Back\\slash", "<b>", "Two\nlines"})
    void titlesThatBreakFilesAreRefused(String title) {
        assertThat(Options.of("my-game", "com.example.game", title, "blank").problems())
                .anySatisfy(p -> assertThat(p).contains("gameTitle"));
    }

    @Test
    void unknownTemplatesAreRefusedAndEveryProblemIsListed() {
        List<String> problems = Options.of("Bad", "bad", "x\"", "racing").problems();
        assertThat(problems).hasSize(4);
        assertThat(problems.get(3)).contains("racing").contains("use one of blank");
    }

    // ------------------------------------------------------------------------------------------------
    // Generating
    // ------------------------------------------------------------------------------------------------

    @Test
    void theBlankTemplateHasAMinimalCoreAndDemoEmptysLaunchers() throws Exception {
        writeSettings();
        List<Path> written = NewGame.generate(REPO, target,
                Options.of("my-game", "com.example.mygame", "My Game", "blank"));
        Path game = target.resolve("games/my-game");

        Path src = game.resolve("core/src/main/java/com/example/mygame");
        try (Stream<Path> files = Files.list(src)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("MyGame.java", "MyGameComponents.java", "MainScene.java",
                            "MyGameProject.java");
        }
        assertThat(game.resolve("core/src/test/java/com/example/mygame/ArchitectureTest.java")).isRegularFile();
        assertThat(game.resolve("core/assets/manifest.json")).isRegularFile();
        assertThat(game.resolve("core/assets/input.json")).isRegularFile();
        assertThat(game.resolve("core/assets/ART-CREDITS.txt")).isRegularFile();
        assertThat(game.resolve("desktop/src/main/java/com/example/mygame/desktop/DesktopLauncher.java"))
                .isRegularFile();
        assertThat(game.resolve("desktop/src/dev/java/com/example/mygame/desktop/DevLauncher.java")).isRegularFile();
        assertThat(game.resolve("android/src/main/java/com/example/mygame/android/AndroidLauncher.java"))
                .isRegularFile();
        assertThat(game.resolve("android/src/main/AndroidManifest.xml")).isRegularFile();
        assertThat(game.resolve("android/proguard-rules.pro")).isRegularFile();
        assertThat(game.resolve("desktop/logs")).doesNotExist();

        assertThat(read(game.resolve("core/build.gradle")))
                .doesNotContainPattern("(?m)^\\s*api project\\(':kits").contains("api project(':ember-core')")
                .doesNotContain("tiledTypes");
        assertThat(read(src.resolve("MyGame.java")))
                .contains("public static final String NAME = \"my-game\";")
                .contains("public static EngineConfig config(boolean devMode)");
        assertThat(read(src.resolve("MainScene.java")))
                .contains("package com.example.mygame;").contains("\"My Game - \"");

        assertThat(read(game.resolve("desktop/build.gradle")))
                .contains("project(':games:my-game:core')")
                .contains("rootProject.file('games/my-game/core/assets')")
                .contains("'com.example.mygame.desktop.DesktopLauncher'")
                .contains("'Implementation-Title': 'My Game'");
        assertThat(read(game.resolve("desktop/src/main/java/com/example/mygame/desktop/DesktopLauncher.java")))
                .contains("import com.example.mygame.MyGame;").contains("MyGame.config(devMode)")
                .contains("window.setTitle(\"My Game \" + version)")
                .contains("DesktopWindow.setIcons(window);");
        assertThat(read(game.resolve("desktop/build.gradle")))
                .contains("apply from: rootProject.file('gradle/ember-desktop-app.gradle')");
        assertThat(read(game.resolve("android/src/main/AndroidManifest.xml")))
                .contains("android:icon=\"@mipmap/ic_launcher\"")
                .contains("android:roundIcon=\"@mipmap/ic_launcher_round\"");
        assertThat(read(game.resolve("android/build.gradle")))
                .contains("namespace    : 'com.example.mygame.android'")
                .contains("applicationId: 'com.example.mygame'")
                .contains("core         : ':games:my-game:core'")
                .contains("components   : 'com.example.mygame.MyGameComponents'")
                .contains("assets       : 'games/my-game/core/assets'");
        assertThat(read(game.resolve("android/src/main/res/values/strings.xml"))).contains(">My Game</string>");

        for (Path file : textFiles(game)) {
            String content = read(file);
            assertThat(content).as(file.toString())
                    .doesNotContain("demo-empty").doesNotContain("EmptyDemo").doesNotContain("DemoComponents")
                    .doesNotContain("dev.ember3d.demo").doesNotContain("Empty Scene")
                    .doesNotContain("@PACKAGE@").doesNotContain("@GAME@").doesNotContain("@COMPONENTS@")
                    .doesNotContain("@TITLE@").doesNotContain("@NAME@");
            assertThat(content.toLowerCase(Locale.ROOT)).as(file.toString()).doesNotContain("demo");
        }
        try (Stream<Path> all = Files.walk(game)) {
            assertThat(all.map(p -> p.toString().replace('\\', '/')))
                    .noneMatch(p -> p.contains("dev/ember3d") || p.endsWith(".tmpl") || p.contains("_package_"));
        }

        assertThat(read(target.resolve("settings.gradle")))
                .contains("include 'games:my-game:core'")
                .contains("include 'games:my-game:desktop'")
                .contains("include 'games:my-game:android'");
        assertThat(written).contains(Path.of("settings.gradle"));
    }

    @Test
    void anExistingGameIsRefusedWithoutWritingAnything() throws Exception {
        writeSettings();
        Files.createDirectories(target.resolve("games/my-game"));
        String before = read(target.resolve("settings.gradle"));
        assertThatThrownBy(() -> NewGame.generate(REPO, target, Options.of("my-game", "com.example.g", null, null)))
                .isInstanceOf(GeneratorException.class).hasMessageContaining("games/my-game already exists");
        assertThat(read(target.resolve("settings.gradle"))).isEqualTo(before);
        try (Stream<Path> files = Files.list(target.resolve("games/my-game"))) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void aGameAlreadyInSettingsIsRefused() throws Exception {
        Files.writeString(target.resolve("settings.gradle"), "include 'games:my-game:core'\n");
        assertThatThrownBy(() -> NewGame.generate(REPO, target, Options.of("my-game", "com.example.g", null, null)))
                .isInstanceOf(GeneratorException.class).hasMessageContaining("already includes");
        assertThat(target.resolve("games")).doesNotExist();
    }

    @Test
    void invalidOptionsAreRefusedBeforeAnythingIsWritten() throws Exception {
        writeSettings();
        assertThatThrownBy(() -> NewGame.generate(REPO, target, Options.of("Bad Name", "x", null, null)))
                .isInstanceOf(GeneratorException.class)
                .satisfies(e -> assertThat(((GeneratorException) e).problems()).hasSize(2));
        assertThat(target.resolve("games")).doesNotExist();
    }

    @Test
    void aMissingLauncherDemoIsRefused() throws Exception {
        writeSettings();
        Path emptyRepo = Files.createDirectories(target.resolve("empty-repo"));
        assertThatThrownBy(() -> NewGame.generate(emptyRepo, target,
                Options.of("my-game", "com.example.g", null, null)))
                .isInstanceOf(GeneratorException.class).hasMessageContaining("demo-empty");
        assertThat(target.resolve("games")).doesNotExist();
    }

    @Test
    void buildFoldersAndIdeFilesAreSkipped() {
        assertThat(NewGame.skipped(Path.of("core/build/classes/A.class"))).isTrue();
        assertThat(NewGame.skipped(Path.of(".project"))).isTrue();
        assertThat(NewGame.skipped(Path.of("core/.settings/x.prefs"))).isTrue();
        assertThat(NewGame.skipped(Path.of("core/bin/main/A.class"))).isTrue();
        assertThat(NewGame.skipped(Path.of("desktop/logs/game.log"))).isTrue();
        assertThat(NewGame.skipped(Path.of("core/assets/models/crate.glb"))).isFalse();
    }

    private void writeSettings() throws IOException {
        Files.writeString(target.resolve("settings.gradle"), "rootProject.name = 'test'\n");
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static List<Path> textFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).filter(NewGame::isText).toList();
        }
    }
}
