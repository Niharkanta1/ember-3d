package dev.ember3d.spike.s312;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.render.QualityTier;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** One loaded game: its class loader, its EmberGame, and the Gdx.graphics and Gdx.input it sees (spike S3-12). */
final class Project {

    /** @param folders module folders with build/classes; the first one's assets are the project's */
    record Entry(String name, String setup, List<String> folders, String assets) {
    }

    final Entry entry;
    /** The part of the window the game believes to be the whole window, from the top left. */
    int width = 640;
    int height = 360;
    int mouseOffsetX;
    int mouseOffsetY;
    InputProcessor processor;

    private URLClassLoader loader;
    private EmberGame game;
    private final Graphics realGraphics = Gdx.graphics;
    private final Input realInput = Gdx.input;
    private final Graphics graphics = proxy(Graphics.class, realGraphics, (name, args) -> switch (name) {
        case "getWidth", "getBackBufferWidth" -> width;
        case "getHeight", "getBackBufferHeight" -> height;
        case "getBackBufferScale" -> 1f;
        default -> null;
    });
    private final Input input = proxy(Input.class, realInput, (name, args) -> switch (name) {
        case "getX" -> realInput.getX() - mouseOffsetX;
        case "getY" -> realInput.getY() - mouseOffsetY;
        case "getInputProcessor" -> processor;
        case "setInputProcessor" -> {
            processor = (InputProcessor) args[0];
            yield Boolean.TRUE;
        }
        default -> null;
    });

    Project(Entry entry) {
        this.entry = entry;
    }

    /** Loads the classes, the changed ones in {@code patches} first, and starts the game in this window. */
    void open(File root, File patches, Supplier<Scene> scene) throws Exception {
        List<URL> urls = new ArrayList<>();
        if (patches != null) {
            urls.add(patches.toURI().toURL());
        }
        for (String folder : entry.folders()) {
            for (String part : List.of("build/classes/java/main/", "build/resources/main/")) {
                File f = new File(root, folder + "/" + part);
                if (f.isDirectory()) {
                    urls.add(f.toURI().toURL());
                }
            }
        }
        loader = new URLClassLoader(entry.name(), urls.toArray(new URL[0]), EditorSpike.class.getClassLoader());
        try {
            EngineConfig config = config(loader.loadClass(entry.setup()));
            config.qualityTier = QualityTier.SEMIREALISTIC;
            config.assetsDir = new File(root, entry.assets()).getAbsolutePath();
            if (config.saveFolder != null) {
                config.saveFolder = "spike-s3-12";   // never the player's own saves
            }
            if (scene != null) {
                config.firstScene = scene;
            }
            game = new EmberGame(config);
            inside(game::create);
            inside(() -> game.resize(width, height));
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static EngineConfig config(Class<?> setup) throws Exception {
        for (Method m : setup.getDeclaredMethods()) {
            if (m.getName().equals("config") && m.getParameterCount() == 1) {
                m.setAccessible(true);
                return (EngineConfig) m.invoke(null, true);
            }
        }
        for (Method m : setup.getDeclaredMethods()) {
            if (m.getName().equals("config")) {
                m.setAccessible(true);
                Object options = m.getParameterTypes()[1].getDeclaredConstructor().newInstance();
                return (EngineConfig) m.invoke(null, true, options);
            }
        }
        throw new IllegalStateException(setup + " has no config method");
    }

    void size(int newWidth, int newHeight) {
        if (newWidth != width || newHeight != height) {
            width = newWidth;
            height = newHeight;
            inside(() -> game.resize(width, height));
        }
    }

    void render() {
        inside(game::render);
    }

    /** Pointer and keys must arrive inside too: the UI turns them into its own units with the window's height. */
    boolean deliver(Predicate<InputProcessor> event) {
        boolean[] taken = new boolean[1];
        if (processor != null) {
            inside(() -> taken[0] = event.test(processor));
        }
        return taken[0];
    }

    EmberGame game() {
        return game;
    }

    /** Ends the game and closes the loader; the reference tells whether the classes are let go. */
    WeakReference<ClassLoader> close() throws Exception {
        try {
            if (game != null) {
                inside(game::dispose);
            }
        } finally {
            game = null;
            processor = null;
            loader.close();
        }
        WeakReference<ClassLoader> gone = new WeakReference<>(loader);
        loader = null;
        return gone;
    }

    private void inside(Runnable code) {
        Thread thread = Thread.currentThread();
        ClassLoader before = thread.getContextClassLoader();
        Gdx.graphics = graphics;
        Gdx.input = input;
        thread.setContextClassLoader(loader);
        try {
            code.run();
        } finally {
            thread.setContextClassLoader(before);
            Gdx.graphics = realGraphics;
            Gdx.input = realInput;
        }
    }

    private interface Answer {
        /** Null: ask the real one. */
        Object of(String method, Object[] args);
    }

    private static <T> T proxy(Class<T> type, T real, Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, args) -> {
            boolean plain = args == null || args.length == 0 || m.getName().equals("setInputProcessor");
            Object own = plain ? answer.of(m.getName(), args) : null;
            if (own != null) {
                return m.getReturnType() == void.class ? null : own;
            }
            try {
                return m.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
    }
}
