package dev.ember3d.editor;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.desktop.DesktopWindow;
import dev.ember3d.desktop.StartupHelper;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Starts the editor (F3-102): {@code gradlew editor}, or {@code gradlew editor -Pgame=demo-physics} to open a game or
 * demo at once.
 */
public final class EditorMain {

    private EditorMain() {
    }

    public static void main(String[] args) {
        if (StartupHelper.startNewJvmIfRequired()) {
            return;
        }
        String game = null;
        for (String arg : args) {
            if (arg.startsWith("--game=")) {
                game = arg.substring("--game=".length());
            } else {
                throw new IllegalArgumentException("Unknown option " + arg + " (use --game=<folder name>)");
            }
        }
        DesktopLogging.configure(true, "ember-editor");
        try {
            Path repo = Path.of(System.getProperty("ember.repo", "")).toAbsolutePath();
            Path own = Path.of(System.getProperty("user.home"), ".ember3d", "editor");
            ProjectList projects = new ProjectList(repo, own.resolve("projects.json"));
            Workspace workspace = new Workspace(own);
            open(new EditorProgram(repo, projects, workspace, game), true);
            DiskPanel.atEnd(repo, workspace);
        } finally {
            Log.get("editor").info("Exited");
            DesktopLogging.shutdown();
        }
    }

    /** Runs the program in a window until it is closed. */
    static void open(EditorProgram program, boolean vsync) {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setTitle(EditorProgram.TITLE);
        DesktopWindow.setIcons(window);
        window.useVsync(vsync);
        window.setForegroundFPS(vsync ? Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate + 1 : 0);
        window.setWindowedMode(program.workspace().width, program.workspace().height);
        window.setMaximized(program.workspace().maximised);
        window.setInitialVisible(!Boolean.getBoolean("ember.editor.hidden"));   // for the checks: nobody can minimise it
        DesktopGraphics.configure(window, new EngineConfig());
        window.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public boolean closeRequested() {
                return program.closeRequested();
            }

            @Override
            public void filesDropped(String[] files) {
                program.filesDropped(Arrays.stream(files).map(Path::of).toList());
            }
        });
        new Lwjgl3Application(program, window);
    }
}
