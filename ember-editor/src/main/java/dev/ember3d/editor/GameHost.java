package dev.ember3d.editor;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.LifecycleListener;
import com.badlogic.gdx.graphics.Cubemap;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureArray;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Clipboard;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.GameProject;
import dev.ember3d.assets.AssetWatcher;
import dev.ember3d.core.Log;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import dev.ember3d.devtools.internal.EmbeddedTools;
import dev.ember3d.devtools.internal.PanelFlags;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryUtil;

/**
 * One game running inside the editor (F3-102): its class loader, its {@link EmberGame}, and the libGDX it sees. The
 * game's window is the panel's size, the pointer is counted from the panel's corner, its saves go to the project's build
 * folder, and {@code Gdx.app.exit()} only asks the editor to end the game. All of this holds only while the game's code
 * runs, so <b>every</b> call into it goes through {@link #inside}.
 */
final class GameHost {

    private static final Log LOG = Log.get("editor");

    /** What the game drew last lies in the window's lower left corner, this large. */
    private int width;
    private int height;
    /** Where the panel's picture begins, in the window. */
    int left;
    int top;

    private final ProjectFile file;
    private final Path saves;
    private final Queue<Runnable> posted = new ArrayDeque<>();
    private final List<LifecycleListener> listeners = new ArrayList<>();
    private URLClassLoader loader;
    private boolean ownsLoader;     // else another copy of the same project does, and outlives this one
    private EmberGame game;
    private EmbeddedTools tools;
    private InputProcessor processor;
    private boolean exitAsked;
    private boolean keys = true;        // may see which keys are down, and hold the mouse
    private boolean wantsCursor;
    private boolean holdsCursor;
    /** Whether the game sees the mouse move and which buttons are down; else they belong to the other copy. */
    boolean pointer = true;
    /** Changed files this copy does not hear of, by their path in the assets folder. */
    Predicate<String> ignored = path -> false;

    private final Application realApp = Gdx.app;
    private final Graphics realGraphics = Gdx.graphics;
    private final Input realInput = Gdx.input;
    private final Files realFiles = Gdx.files;
    private final Graphics graphics = standIn(Graphics.class, realGraphics, (name, args) -> switch (name) {
        case "getWidth", "getBackBufferWidth" -> width;
        case "getHeight", "getBackBufferHeight" -> height;
        case "getBackBufferScale" -> 1f;
        // The window is the editor's.
        case "setFullscreenMode", "setWindowedMode" -> false;
        case "setTitle", "setUndecorated", "setResizable", "setVSync", "setForegroundFPS" -> NOTHING;
        default -> null;
    });
    private final Input input = standIn(Input.class, realInput, (name, args) -> switch (name) {
        case "getX" -> args.length == 0 ? realInput.getX() - left : null;
        case "getY" -> args.length == 0 ? realInput.getY() - top : null;
        case "isKeyPressed", "isKeyJustPressed" -> keys ? null : false;
        case "isButtonPressed", "isButtonJustPressed", "isTouched", "justTouched" -> pointer ? null : false;
        case "getDeltaX", "getDeltaY" -> pointer ? null : 0;
        case "setCursorCatched" -> {
            wantsCursor = (boolean) args[0];
            followCursor();
            yield NOTHING;
        }
        case "isCursorCatched" -> wantsCursor;
        case "getInputProcessor" -> processor == null ? NOTHING : processor;
        case "setInputProcessor" -> {
            processor = (InputProcessor) args[0];
            yield NOTHING;
        }
        default -> null;
    });
    private final Files files = standIn(Files.class, realFiles, (name, args) -> switch (name) {
        case "external" -> realFiles.absolute(saves().resolve((String) args[0]).toString());
        case "getExternalStoragePath" -> saves() + "/";
        default -> null;
    });
    private final Application app = standIn(Application.class, realApp, (name, args) -> switch (name) {
        case "exit" -> {
            exitAsked = true;
            yield NOTHING;
        }
        case "postRunnable" -> {
            synchronized (posted) {
                posted.add((Runnable) args[0]);
            }
            yield NOTHING;
        }
        case "addLifecycleListener" -> {
            listeners.add((LifecycleListener) args[0]);
            yield NOTHING;
        }
        case "removeLifecycleListener" -> {
            listeners.remove((LifecycleListener) args[0]);
            yield NOTHING;
        }
        case "getGraphics" -> graphics();
        case "getInput" -> input();
        case "getFiles" -> files();
        case "getClipboard" -> CLIPBOARD;
        default -> null;
    });

    /** @param saves where the game's saves go */
    GameHost(ProjectFile file, Path saves, int width, int height) {
        this.file = file;
        this.saves = saves;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
    }

    // The stand-ins refer to each other; methods, because the fields are not set yet where they are written down.
    private Graphics graphics() {
        return graphics;
    }

    private Input input() {
        return input;
    }

    private Files files() {
        return files;
    }

    private Path saves() {
        return saves;
    }

    /**
     * Loads the project's classes and starts the game up to its first scene. After an exception, {@link #close} still
     * has to be called.
     *
     * @param beside a copy of the same project that runs already and gives its classes; or null
     * @param panels which panels are open
     * @param files the program's tabs; null for a copy that is only played
     * @param change last changes to the configuration
     */
    void open(ClasspathFile classpath, GameHost beside, EmbeddedTools.PanelView view, PanelFlags panels,
            OpenFiles files, BiConsumer<GameProject, EngineConfig> change) throws Exception {
        // One loader for both copies: native libraries can be loaded by one only (F3-108).
        ownsLoader = beside == null;
        loader = ownsLoader ? new URLClassLoader(loaderName(), classpath.urls(), GameHost.class.getClassLoader())
                : beside.loader;
        AssetWatcher[] watcher = new AssetWatcher[1];
        try {
            GameProject[] project = new GameProject[1];
            Class<?> type;
            try {
                type = loader.loadClass(file.project());
            } catch (ClassNotFoundException e) {
                throw new IOException("There is no class " + file.project() + ", which " + ProjectFile.NAME
                        + " names", e);
            }
            if (!GameProject.class.isAssignableFrom(type)) {
                throw new IOException(file.project() + " must implement " + GameProject.class.getName());
            }
            inside(() -> {
                project[0] = make(type);
                EngineConfig config = project[0].config(true);
                config.devMode = true;
                config.wireframe = DesktopGraphics::drawEdges;
                config.multisample = DesktopGraphics::allocateSamples;
                config.assetsDir = file.assets().toString();
                watcher[0] = DevTools.watch(watchFiles());
                config.assetWatcher = watcher[0];
                change.accept(project[0], config);
                EmberGame next = new EmberGame(config);
                next.create();
                game = next;
                next.resize(width, height);
                tools = new EmbeddedTools(next, project[0], view, panels, files);
            });
        } catch (Exception | LinkageError e) {
            if (game == null && watcher[0] != null) {
                watcher[0].close();   // a game that runs closes it itself
            }
            throw e;
        }
    }

    private AssetWatcher watchFiles() {
        AssetWatcher all = new DirectoryWatcher(file.assets());
        return new AssetWatcher() {
            @Override
            public void drainChanges(Consumer<String> changedPath) {
                all.drainChanges(path -> {
                    if (!ignored.test(path)) {
                        changedPath.accept(path);
                    }
                });
            }

            @Override
            public void close() {
                all.close();
            }
        };
    }

    private GameProject make(Class<?> type) {
        try {
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (GameProject) constructor.newInstance();
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException problem) {
                throw problem;
            }
            throw new IllegalStateException(type.getName() + " cannot be made: " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getName() + " needs a constructor without arguments", e);
        }
    }

    /** Whether the project can play a map by itself. */
    boolean playsMaps() {
        try {
            return loader.loadClass(file.project()).getMethod("mapScene", String.class).getDeclaringClass()
                    != GameProject.class;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    /** Whether the keyboard, and the mouse if the game wants to hold it, are this copy's now. */
    void keys(boolean on) {
        keys = on;
        followCursor();
    }

    /** Whether the game holds the mouse now. */
    boolean holdsCursor() {
        return holdsCursor;
    }

    private void followCursor() {
        if (holdsCursor != (wantsCursor && keys)) {
            holdsCursor = !holdsCursor;
            realInput.setCursorCatched(holdsCursor);
        }
    }

    ProjectFile file() {
        return file;
    }

    EmberGame game() {
        return game;
    }

    /** The panels around the game; only to be used {@link #inside}. */
    EmbeddedTools tools() {
        return tools;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** Whether the game has asked to end since it was opened. */
    boolean exitAsked() {
        return exitAsked;
    }

    void size(int newWidth, int newHeight) {
        int w = Math.max(1, newWidth);
        int h = Math.max(1, newHeight);
        if (w != width || h != height) {
            width = w;
            height = h;
            inside(() -> game.resize(w, h));
        }
    }

    /** One frame of the game. */
    void render() {
        inside(() -> {
            long start = System.nanoTime();
            runPosted();
            game.render();
            tools.frame(realGraphics.getDeltaTime() * 1000f, (System.nanoTime() - start) / 1e6f);
        });
    }

    /** The game drew into the window's lower left corner; returns a copy of that, in {@code old} if it fits. */
    Texture copyPicture(Texture old) {
        Texture to = old;
        if (to == null || to.getWidth() != width || to.getHeight() != height) {
            if (to != null) {
                to.dispose();
            }
            to = new Texture(width, height, Pixmap.Format.RGB888);
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        to.bind(0);
        Gdx.gl.glCopyTexSubImage2D(GL20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        return to;
    }

    /** What was posted up to now; what these post again waits a frame (the gamepad backend does so for ever). */
    void runPosted() {
        List<Runnable> now;
        synchronized (posted) {
            now = List.copyOf(posted);
            posted.clear();
        }
        now.forEach(Runnable::run);
    }

    /** Hands an event to the game's input processor, if it has one. */
    boolean deliver(Predicate<InputProcessor> event) {
        boolean[] taken = new boolean[1];
        if (processor != null) {
            inside(() -> taken[0] = event.test(processor));
        }
        return taken[0];
    }

    /** Runs code that may reach the game's classes, with the libGDX the game sees. */
    void inside(Runnable code) {
        Thread thread = Thread.currentThread();
        ClassLoader before = thread.getContextClassLoader();
        Application appBefore = Gdx.app;
        Graphics graphicsBefore = Gdx.graphics;
        Input inputBefore = Gdx.input;
        Files filesBefore = Gdx.files;
        Gdx.app = app;
        Gdx.graphics = graphics;
        Gdx.input = input;
        Gdx.files = files;
        thread.setContextClassLoader(loader);
        try {
            code.run();
        } finally {
            thread.setContextClassLoader(before);
            Gdx.app = appBefore;
            Gdx.graphics = graphicsBefore;
            Gdx.input = inputBefore;
            Gdx.files = filesBefore;
        }
    }

    /**
     * Ends the game and lets its classes go. Never throws: a game that fails while it ends is only logged.
     *
     * @return tells whether the classes are gone, for tests; null when they were not loaded
     */
    WeakReference<ClassLoader> close() {
        try {
            if (tools != null) {
                inside(tools::dispose);
            }
            if (game != null) {
                inside(game::dispose);
            }
            for (LifecycleListener listener : List.copyOf(listeners)) {
                inside(listener::dispose);
            }
            inside(GameHost::forgetApplication);
        } catch (RuntimeException | LinkageError e) {
            LOG.error(file.name() + " failed while it was closed", e);
        }
        listeners.clear();
        posted.clear();
        tools = null;
        game = null;
        processor = null;
        wantsCursor = false;
        followCursor();
        if (loader == null || !ownsLoader) {
            loader = null;
            return null;
        }
        try {
            loader.close();
        } catch (IOException e) {
            LOG.warn("Cannot close the classes of " + file.name() + ": " + e.getMessage());
        }
        WeakReference<ClassLoader> gone = new WeakReference<>(loader);
        loader = null;
        return gone;
    }

    /** libGDX keeps lists for each application, also when it has ended. */
    private static void forgetApplication() {
        Mesh.clearAllMeshes(Gdx.app);
        Texture.clearAllTextures(Gdx.app);
        Cubemap.clearAllCubemaps(Gdx.app);
        TextureArray.clearAllTextureArrays(Gdx.app);
        ShaderProgram.clearAllShaderPrograms(Gdx.app);
        GLFrameBuffer.clearAllFrameBuffers(Gdx.app);
    }

    private String loaderName() {
        return "project " + file.id();
    }

    /** The problem, with its place in the project's own code when it has one: {@code Class.method (File:12)}. */
    static String describe(Throwable problem, String projectId) {
        Throwable cause = problem;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        StringBuilder out = new StringBuilder();
        for (Throwable t : problem == cause ? List.of(problem) : List.of(problem, cause)) {
            out.append(out.isEmpty() ? "" : "\nbecause of ").append(t.getClass().getSimpleName());
            if (t.getMessage() != null) {
                out.append(": ").append(t.getMessage());
            }
        }
        for (Throwable t : List.of(cause, problem)) {
            for (StackTraceElement at : t.getStackTrace()) {
                if (("project " + projectId).equals(at.getClassLoaderName())) {
                    return out.append("\nat ").append(at.getClassName()).append('.').append(at.getMethodName())
                            .append(" (").append(at.getFileName()).append(':').append(at.getLineNumber()).append(')')
                            .toString();
                }
            }
        }
        return out.toString();
    }

    // ---- Stand-ins for libGDX's services ----

    /** libGDX's own asks {@code Gdx.graphics} for its window, which is a stand-in while a game runs. */
    private static final Clipboard CLIPBOARD = new Clipboard() {
        @Override
        public boolean hasContents() {
            String text = getContents();
            return text != null && !text.isEmpty();
        }

        @Override
        public String getContents() {
            return GLFW.glfwGetClipboardString(MemoryUtil.NULL);
        }

        @Override
        public void setContents(String text) {
            GLFW.glfwSetClipboardString(MemoryUtil.NULL, text);
        }
    };

    /** An answer that means: do nothing and return nothing. */
    private static final Object NOTHING = new Object();

    private interface Answer {
        /** Null: ask the real one. */
        Object of(String method, Object[] arguments);
    }

    private static <T> T standIn(Class<T> type, T real, Answer answer) {
        Object[] none = {};
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {   // libGDX keeps its gamepads in a map by Gdx.app
                return switch (method.getName()) {
                    case "equals" -> p == args[0];
                    case "hashCode" -> System.identityHashCode(p);
                    default -> "the editor's " + type.getSimpleName();
                };
            }
            Object own = answer.of(method.getName(), args == null ? none : args);
            if (own != null) {
                return own == NOTHING ? null : own;
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
    }
}
