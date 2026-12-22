package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.files.FileHandle;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The libGDX a game sees in the editor, without a window: the real services are stand-ins that note their calls. */
class GameHostTest {

    @TempDir
    Path dir;
    private final List<String> calls = new ArrayList<>();
    private final Application app = Gdx.app;
    private final Graphics graphics = Gdx.graphics;
    private final Input input = Gdx.input;
    private final Files files = Gdx.files;
    private ProjectFile file;
    private GameHost host;

    @BeforeEach
    void realServices() {
        Gdx.app = real(Application.class, Map.of());
        Gdx.graphics = real(Graphics.class, Map.of("getWidth", 1600, "getHeight", 900, "getDeltaTime", 0.1f));
        Gdx.input = real(Input.class, Map.of("getX", 500, "getY", 300));
        Gdx.files = real(Files.class, Map.of());
        file = new ProjectFile(dir, "Test", ":t:core", "p.Test", dir.resolve("assets"), null);
        host = new GameHost(file, file.saves(), 640, 360);
        host.left = 200;
        host.top = 100;
    }

    @AfterEach
    void putBack() {
        Gdx.app = app;
        Gdx.graphics = graphics;
        Gdx.input = input;
        Gdx.files = files;
    }

    private <T> T real(Class<T> type, Map<String, Object> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, args) -> {
            calls.add(m.getName());
            if (m.getName().equals("absolute")) {
                return new FileHandle((String) args[0]);
            }
            Object answer = answers.get(m.getName());
            Class<?> r = m.getReturnType();
            return answer != null ? answer : r == boolean.class ? (Object) false : r == int.class ? (Object) 0
                    : r == float.class ? (Object) 0f : r == long.class ? (Object) 0L : null;
        }));
    }

    @Test
    void theWindowIsThePanelOnlyWhileTheGameRuns() {
        Graphics before = Gdx.graphics;
        host.inside(() -> {
            assertThat(Gdx.graphics.getWidth()).isEqualTo(640);
            assertThat(Gdx.graphics.getBackBufferHeight()).isEqualTo(360);
            assertThat(Gdx.graphics.getDeltaTime()).isEqualTo(0.1f);
            assertThat(Gdx.input.getX()).isEqualTo(300);
            assertThat(Gdx.input.getY()).isEqualTo(200);
            assertThat(Gdx.app.getGraphics()).isSameAs(Gdx.graphics);
            assertThat(Gdx.graphics.setWindowedMode(10, 10)).isFalse();
            Gdx.graphics.setTitle("mine");
        });
        assertThat(Gdx.graphics).isSameAs(before);
        assertThat(calls).doesNotContain("setTitle", "setWindowedMode");
    }

    @Test
    void anExceptionPutsLibgdxBackToo() {
        Graphics before = Gdx.graphics;
        assertThatThrownBy(() -> host.inside(() -> {
            throw new IllegalStateException("broken");
        })).hasMessage("broken");
        assertThat(Gdx.graphics).isSameAs(before);
    }

    @Test
    void quitOnlyAsksAndSavesStayInTheProject() {
        host.inside(() -> {
            Gdx.app.exit();
            assertThat(Gdx.files.external(".ember3d/my-game/a.json").file().toPath())
                    .isEqualTo(dir.resolve("build/editor/saves/.ember3d/my-game/a.json"));
        });
        assertThat(host.exitAsked()).isTrue();
        assertThat(calls).doesNotContain("exit", "external");
    }

    /** Two copies run at once: what is done in one must not reach the other (F3-108). */
    @Test
    void onlyTheChosenCopySeesKeysAndHoldsTheMouse() {
        Gdx.input = real(Input.class, Map.of("isKeyPressed", true, "isButtonPressed", true, "getDeltaX", 7));
        GameHost game = new GameHost(file, file.saves(), 640, 360);
        game.keys(false);
        game.pointer = false;
        game.inside(() -> {
            assertThat(Gdx.input.isKeyPressed(Input.Keys.W)).isFalse();
            assertThat(Gdx.input.isButtonPressed(0)).isFalse();
            assertThat(Gdx.input.getDeltaX()).isZero();
            Gdx.input.setCursorCatched(true);
            assertThat(Gdx.input.isCursorCatched()).as("the game believes so").isTrue();
        });
        assertThat(calls).doesNotContain("setCursorCatched");
        assertThat(game.holdsCursor()).isFalse();
        game.keys(true);
        game.pointer = true;
        assertThat(game.holdsCursor()).isTrue();
        assertThat(calls.stream().filter("setCursorCatched"::equals)).hasSize(1);
        game.inside(() -> {
            assertThat(Gdx.input.isKeyPressed(Input.Keys.W)).isTrue();
            assertThat(Gdx.input.isButtonPressed(0)).isTrue();
            assertThat(Gdx.input.getDeltaX()).isEqualTo(7);
        });
        game.keys(false);   // Shift + F1
        assertThat(game.holdsCursor()).isFalse();
        game.keys(true);
        game.close();
        assertThat(game.holdsCursor()).as("a copy that ends lets go").isFalse();
    }

    /** The gamepad backend posts itself again each time it runs: that must not hold the frame up. */
    @Test
    void whatPostsItselfAgainRunsOnceAFrame() {
        int[] runs = new int[1];
        host.inside(() -> Gdx.app.postRunnable(new Runnable() {
            @Override
            public void run() {
                runs[0]++;
                Gdx.app.postRunnable(this);
            }
        }));
        host.inside(host::runPosted);
        host.inside(host::runPosted);
        assertThat(runs[0]).isEqualTo(2);
        host.inside(() -> assertThat(Map.of(Gdx.app, 1)).containsKey(Gdx.app));
    }

    @Test
    void eventsReachTheGamesOwnProcessorInside() {
        assertThat(host.deliver(p -> p.keyDown(1))).as("no processor yet").isFalse();
        int[] seen = new int[1];
        host.inside(() -> Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean keyDown(int key) {
                seen[0] = Gdx.graphics.getHeight();   // as the UI does
                return true;
            }
        }));
        assertThat(host.deliver(p -> p.keyDown(1))).isTrue();
        assertThat(seen[0]).isEqualTo(360);
        assertThat(calls).doesNotContain("setInputProcessor");
    }

    @Test
    void aMissingOrWrongProjectClassIsNamed() throws Exception {
        ClasspathFile classpath = new ClasspathFile(dir, List.of(dir), List.of(), List.of());
        assertThatThrownBy(() -> host.open(classpath, null, null, null, null, null)).isInstanceOf(IOException.class)
                .hasMessageContaining("p.Test").hasMessageContaining("project.json");
        assertThat(host.close()).isNotNull();
        ProjectFile wrong = new ProjectFile(dir, "Test", ":t:core", "java.lang.String", dir, null);
        GameHost other = new GameHost(wrong, wrong.saves(), 1, 1);
        assertThatThrownBy(() -> other.open(classpath, null, null, null, null, null))
                .hasMessageContaining("must implement");
        other.close();
    }

    /** Changed classes are taken by the next loader, and problems name the project's own line. */
    @Test
    void changedClassesAndProblemsWithTheirPlace() throws Exception {
        assertThat(problem("return 1 / 0;")).contains("ArithmeticException").contains("p.Broken.run (Broken.java:4)");
        assertThat(problem("throw new IllegalStateException(\"second\");")).contains("second")
                .contains("(Broken.java:4)");
    }

    private String problem(String line) throws Exception {
        Path source = dir.resolve("Broken.java");
        java.nio.file.Files.writeString(source,
                "package p;\npublic class Broken implements java.util.concurrent.Callable"
                + "<Object> {\npublic Object call() { return run(); } static int run() {\n" + line + "\n}}\n");
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", dir.toString(), source.toString()))
                .isZero();
        try (URLClassLoader loader = new URLClassLoader("project t", new URL[] {dir.toUri().toURL()},
                getClass().getClassLoader())) {
            Object made = loader.loadClass("p.Broken").getDeclaredConstructor().newInstance();
            try {
                ((java.util.concurrent.Callable<?>) made).call();
                return "";
            } catch (Exception e) {
                return GameHost.describe(new RuntimeException("while playing", e), "t");
            }
        }
    }
}
