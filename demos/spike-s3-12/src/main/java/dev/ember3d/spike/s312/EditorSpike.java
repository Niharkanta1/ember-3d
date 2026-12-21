package dev.ember3d.spike.s312;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.render.QualityTier;
import dev.ember3d.scene3d.LevelLoader;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec2;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiDir;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.type.ImInt;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import net.mgsx.gltf.loaders.gltf.GLTFLoader;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneManager;

/**
 * Spike S3-12 (throwaway): one window with docked panels that loads games one after the other. Started with a script
 * of what to try; writes numbers to the console and pictures to build/spike.
 */
public final class EditorSpike extends ApplicationAdapter {

    private static final List<Project.Entry> PROJECTS = List.of(
            entry("demo-physics", "dev.ember3d.demo.physics.PhysicsDemo", "demos/demo-physics/core"),
            entry("demo-navmesh", "dev.ember3d.demo.navmesh.NavMeshDemo", "demos/demo-navmesh/core"),
            new Project.Entry("demo-platformer3d", "dev.ember3d.demo.platformer3d.Platformer3dDemo",
                    List.of("demos/demo-platformer3d/core", "demos/platformer-common/core"),
                    "demos/platformer-common/core/assets"),
            entry("tumble-valley", "dev.ember3d.games.tumble.TumbleGame", "games/tumble-valley/core"),
            entry("ember-shooter", "dev.ember3d.games.shooter.ShooterGame", "games/ember-shooter/core"));

    private static Project.Entry entry(String name, String setup, String folder) {
        return new Project.Entry(name, setup, List.of(folder), folder + "/assets");
    }

    private final File root = new File(System.getProperty("spike.root"));
    private final File out = new File(root, "demos/spike-s3-12/build/spike");
    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final List<Runnable> steps = new ArrayList<>();
    private final List<Texture> thumbnails = new ArrayList<>();
    private final List<FrameBuffer> buffers = new ArrayList<>();
    private final float[] frames = new float[4096];
    private final boolean interactive;
    private final boolean pointer;
    private String layout;
    private boolean forced;   // the script's pointer counts as over the view
    private float dragX = -1f;
    private float dragY;
    private boolean dragDown;
    private float tabX;
    private float tabY;
    private float treeX;
    private float treeY;

    private Project project;
    private String error;
    private Texture view;
    private boolean viewHovered;
    private boolean newLayout = true;
    private int frameCount;
    private int wait;
    private int step;
    private String picture;
    private long copyNanos;
    private int copies;
    private int seenX = -1;
    private int seenY = -1;

    private EditorSpike(boolean interactive, boolean pointer) {
        this.pointer = pointer;
        this.interactive = interactive;
    }

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setTitle("Ember3D editor spike S3-12");
        window.useVsync(false);
        window.setForegroundFPS(Arrays.asList(args).contains("--pointer") ? 60 : 0);
        window.setWindowedMode(1600, 900);
        EngineConfig config = new EngineConfig();
        config.qualityTier = QualityTier.SEMIREALISTIC;
        DesktopGraphics.configure(window, config);
        new Lwjgl3Application(new EditorSpike(Arrays.asList(args).contains("--hand"), Arrays.asList(args).contains("--pointer")), window);
    }

    // ---- The script --------------------------------------------------------------------------------------------

    @Override
    public void create() {
        out.mkdirs();
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        io.getFonts().addFontDefaultVector();
        glfw.init(((Lwjgl3Graphics) Gdx.graphics).getWindow().getWindowHandle(), true);
        gl3.init("#version 150");
        Gdx.input.setInputProcessor(new ToView());
        say("first frame of the program after %d ms",
                System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().getStartTime());
        if (interactive) {
            open(PROJECTS.get(0), null, null);
            return;
        }
        if (pointer) {
            pointerScript();
            return;
        }
        for (Project.Entry e : PROJECTS) {
            steps.add(() -> open(e, null, null));
            pictureAfter(120, e.name());
        }
        Project.Entry physics = PROJECTS.get(0);
        steps.add(() -> open(physics, null, () -> new MapScene("map.works")));
        pictureAfter(60, "map-in-editor-scene");
        steps.add(this::reloadChanged);
        pictureAfter(60, "reloaded-with-changed-code");
        steps.add(this::manyReloads);
        steps.add(() -> open(physics, broken("config.firstScene = HeapScene::new;",
                "config.firstScene = () -> new Scene() { protected void enter(dev.ember3d.app.EngineContext c) { } "
                        + "protected void update(float d) { throw new IllegalStateException(\"broken\"); } };"), null));
        pictureAfter(20, "error-while-playing");
        steps.add(() -> open(physics, broken("config.devMode = devMode;",
                "if (devMode) { throw new IllegalStateException(\"broken setup\"); }"), null));
        steps.add(() -> open(physics, null, null));
        steps.add(this::makeThumbnails);
        pictureAfter(30, "thumbnails");
        steps.add(this::layouts);
        pictureAfter(20, "layout-brought-back");
        for (float scale : new float[] {1.5f, 2f}) {
            steps.add(() -> {
                ImGui.getStyle().scaleAllSizes(1.33f);
                ImGui.getStyle().setFontScaleDpi(scale);
            });
            pictureAfter(20, "text-" + (int) (scale * 100));
        }
        steps.add(Gdx.app::exit);
    }

    /** Clicks in the games' own menus through the panel, plays, closes while playing; drags a panel by its tab. */
    private void pointerScript() {
        steps.add(() -> open(PROJECTS.get(1), null, null));
        steps.add(() -> wait = 60);
        click(-20);
        pictureAfter(240, "clicked-tower");
        steps.add(() -> open(PROJECTS.get(3), null, null));
        steps.add(() -> wait = 60);
        click(-8);
        pictureAfter(600, "clicked-new-game");
        steps.add(() -> open(PROJECTS.get(0), null, null));
        steps.add(() -> open(PROJECTS.get(0), null, null));
        steps.add(this::makeThumbnails);
        steps.add(() -> layout = ImGui.saveIniSettingsToMemory());
        for (float part : new float[] {0f, 0f, 0.02f, 0.05f, 0.2f, 0.5f, 0.8f, 1f, 1f, 1f, 1f}) {
            steps.add(() -> {
                dragX = tabX + (treeX - tabX) * part;
                dragY = tabY + (treeY - tabY) * part;
                dragDown = part > 0f || dragDown || step % 2 == 0;
                wait = 6;
            });
        }
        steps.add(() -> {
            dragDown = false;
            wait = 5;
        });
        steps.add(() -> dragX = -1f);
        pictureAfter(20, "assets-dragged");
        steps.add(() -> {
            say("after the drag the layout is %s", same() ? "THE SAME" : "another");
            ImGui.loadIniSettingsFromMemory(layout);
        });
        pictureAfter(20, "layout-back");
        steps.add(() -> say("after loading the layout is %s", same() ? "the first again" : "NOT the first"));
        steps.add(Gdx.app::exit);
    }

    private boolean same() {
        return layout.equals(ImGui.saveIniSettingsToMemory());
    }

    /** Clicks this far below the middle of the game's view. */
    private void click(int below) {
        int[] at = new int[2];
        steps.add(() -> {
            forced = true;
            at[0] = project.mouseOffsetX + project.width / 2;
            at[1] = project.mouseOffsetY + project.height / 2 + below;
            Gdx.input.getInputProcessor().touchDown(at[0], at[1], 0, 0);
            wait = 8;
        });
        steps.add(() -> {
            Gdx.input.getInputProcessor().touchUp(at[0], at[1], 0, 0);
            forced = false;
        });
    }

    private void pictureAfter(int framesToWait, String name) {
        steps.add(() -> wait = framesToWait);
        steps.add(() -> {
            float[] sorted = Arrays.copyOf(frames, Math.min(frameCount, frames.length));
            Arrays.sort(sorted);
            say("%s: %d x %d view, frame %.2f ms median, copy %.3f ms", name, project == null ? 0 : project.width,
                    project == null ? 0 : project.height, sorted.length == 0 ? 0 : sorted[sorted.length / 2],
                    copies == 0 ? 0 : copyNanos / 1e6 / copies);
            picture = name;
        });
    }

    private void open(Project.Entry e, File patches, Supplier<Scene> scene) {
        WeakReference<ClassLoader> old = close();
        long start = System.nanoTime();
        error = null;
        Project next = new Project(e);
        if (project != null) {
            throw new IllegalStateException("still open");
        }
        try {
            next.open(root, patches, scene);
            project = next;
            next.render();
        } catch (Exception | LinkageError problem) {
            failed(problem);
        }
        frameCount = 0;
        copies = 0;
        copyNanos = 0;
        say("%s: open and first frame %d ms%s%s", e.name(), (System.nanoTime() - start) / 1_000_000,
                error == null ? "" : ", error: " + error,
                old == null ? "" : ", last classes " + (gone(old) ? "let go" : "KEPT"));
    }

    private WeakReference<ClassLoader> close() {
        if (project == null) {
            return null;
        }
        Project last = project;
        project = null;
        try {
            return last.close();
        } catch (Exception problem) {
            say("closing failed: %s", problem);
            return null;
        }
    }

    private void failed(Throwable problem) {
        StackTraceElement at = problem.getStackTrace().length == 0 ? null : problem.getStackTrace()[0];
        error = problem + (at == null ? "" : " at " + at);
        if (project != null) {
            try {
                project.close();
            } catch (Exception second) {
                say("closing after the error failed: %s", second);
            }
            project = null;
        }
    }

    private static boolean gone(WeakReference<ClassLoader> loader) {
        for (int i = 0; i < 10 && loader.get() != null; i++) {
            System.gc();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return loader.get() == null;
    }

    private void reloadChanged() {
        long start = System.nanoTime();
        File patches = broken("backgroundColor.set(0.20f, 0.24f, 0.30f, 1f)", "backgroundColor.set(0.7f, 0.2f, 0.5f, 1f)");
        say("one changed class compiled in %d ms", (System.nanoTime() - start) / 1_000_000);
        open(PROJECTS.get(0), patches, null);
    }

    /** The demo's setup class, compiled with a change, in a folder of its own; the demo's files stay as they are. */
    private File broken(String find, String replace) {
        try {
            File core = new File(root, "demos/demo-physics/core");
            String text = Files.readString(core.toPath().resolve("src/main/java/dev/ember3d/demo/physics/PhysicsDemo.java"));
            if (!text.contains(find)) {
                throw new IllegalStateException("not in the source: " + find);
            }
            Path dir = Files.createTempDirectory(out.toPath(), "patch");
            Path source = dir.resolve("PhysicsDemo.java");
            Files.writeString(source, text.replace(find, replace));
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            int result = compiler.run(null, null, null, "-nowarn", "-d", dir.toString(), "-cp",
                    System.getProperty("java.class.path") + File.pathSeparator + new File(core, "build/classes/java/main"),
                    source.toString());
            if (result != 0) {
                throw new IllegalStateException("javac " + result);
            }
            return dir.toFile();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private void manyReloads() {
        for (int i = 0; i < 11; i++) {
            open(PROJECTS.get(0), null, null);
            if (i == 0 || i == 10) {
                System.gc();
                Runtime r = Runtime.getRuntime();
                say("after reload %d: heap %d MB; %s %s textures %d", i, (r.totalMemory() - r.freeMemory()) >> 20,
                        Mesh.getManagedStatus().trim(), ShaderProgram.getManagedStatus().trim(),
                        Texture.getNumManagedTextures());
            }
        }
    }

    /** Draws every model of a game once into a picture of 128 x 128, with gdx-gltf alone. */
    private void makeThumbnails() {
        File[] files = new File(root, "games/ember-shooter/core/assets/models").listFiles((d, n) -> n.endsWith(".gltf"));
        int count = Math.min(files.length, 40);
        SceneManager scenes = new SceneManager(0);
        PerspectiveCamera camera = new PerspectiveCamera(30, 128, 128);
        scenes.setCamera(camera);
        scenes.setAmbientLight(0.6f);
        scenes.environment.add(new DirectionalLight().set(1f, 1f, 1f, -0.5f, -1f, -0.7f));
        BoundingBox box = new BoundingBox();
        Vector3 middle = new Vector3();
        long load = 0;
        long draw = 0;
        long worst = 0;
        for (int i = 0; i < count; i++) {
            long a = System.nanoTime();
            SceneAsset asset = new GLTFLoader().load(Gdx.files.absolute(files[i].getAbsolutePath()));
            net.mgsx.gltf.scene3d.scene.Scene scene = new net.mgsx.gltf.scene3d.scene.Scene(asset.scene);
            long b = System.nanoTime();
            scene.modelInstance.calculateBoundingBox(box);
            float far = Math.max(0.1f, box.getDimensions(new Vector3()).len());
            box.getCenter(middle);
            camera.near = far / 50f;
            camera.far = far * 10f;
            camera.position.set(middle).add(far, far * 0.8f, far * 1.3f);
            camera.up.set(Vector3.Y);
            camera.lookAt(middle);
            camera.update();
            scenes.addScene(scene);
            FrameBuffer buffer = new FrameBuffer(Pixmap.Format.RGBA8888, 128, 128, true);
            buffer.begin();
            Gdx.gl.glClearColor(0.25f, 0.27f, 0.3f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
            scenes.update(0f);
            scenes.render();
            Gdx.gl.glFinish();
            buffer.end();
            scenes.removeScene(scene);
            asset.dispose();
            buffers.add(buffer);
            thumbnails.add(buffer.getColorBufferTexture());
            long c = System.nanoTime();
            load += b - a;
            draw += c - b;
            worst = Math.max(worst, c - a);
        }
        scenes.dispose();
        say("%d thumbnails: load %.1f ms, draw %.1f ms each, worst %.1f ms", count, load / 1e6 / count,
                draw / 1e6 / count, worst / 1e6);
    }

    private void layouts() {
        String saved = ImGui.saveIniSettingsToMemory();
        newLayout = false;
        ImGui.loadIniSettingsFromMemory(saved);
        say("layout of %d characters saved and brought back", saved.length());
    }

    // ---- The frame ---------------------------------------------------------------------------------------------

    @Override
    public void render() {
        if (wait > 0) {
            wait--;
        } else if (picture == null && step < steps.size()) {
            steps.get(step++).run();
        }
        frames[Math.min(frameCount++, frames.length - 1)] = Gdx.graphics.getDeltaTime() * 1000f;
        if (project != null) {
            try {
                project.render();
                copyView();
            } catch (Exception | LinkageError problem) {
                failed(problem);
                say("stopped by an error, the program goes on: %s", error);
            }
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        gl3.newFrame();
        glfw.newFrame();
        if (dragX >= 0f) {
            ImGui.getIO().addMousePosEvent(dragX, dragY);
            ImGui.getIO().addMouseButtonEvent(0, dragDown);
        }
        ImGui.newFrame();
        panels();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
        if (picture != null) {
            Pixmap shot = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(Gdx.files.absolute(new File(out, picture + ".png").getAbsolutePath()), shot, -1, true);
            shot.dispose();
            picture = null;
        }
    }

    /** The game drew into the window's lower left corner; the panel shows a copy of that. */
    private void copyView() {
        long start = System.nanoTime();
        if (view == null || view.getWidth() != project.width || view.getHeight() != project.height) {
            if (view != null) {
                view.dispose();
            }
            view = new Texture(project.width, project.height, Pixmap.Format.RGB888);
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, 0);
        view.bind(0);
        Gdx.gl.glCopyTexSubImage2D(GL20.GL_TEXTURE_2D, 0, 0, 0, 0, 0, project.width, project.height);
        copyNanos += System.nanoTime() - start;
        copies++;
    }

    private void panels() {
        int dock = ImGui.dockSpaceOverViewport();
        if (newLayout) {
            newLayout = false;
            imgui.internal.ImGui.dockBuilderRemoveNode(dock);
            imgui.internal.ImGui.dockBuilderAddNode(dock, imgui.internal.flag.ImGuiDockNodeFlags.DockSpace);
            imgui.internal.ImGui.dockBuilderSetNodeSize(dock, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            ImInt rest = new ImInt(dock);
            int left = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Left, 0.18f, null, rest);
            int right = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Right, 0.22f, null, rest);
            int down = imgui.internal.ImGui.dockBuilderSplitNode(rest.get(), ImGuiDir.Down, 0.28f, null, rest);
            imgui.internal.ImGui.dockBuilderDockWindow("Hierarchy", left);
            imgui.internal.ImGui.dockBuilderDockWindow("Inspector", right);
            imgui.internal.ImGui.dockBuilderDockWindow("Assets", down);
            imgui.internal.ImGui.dockBuilderDockWindow("Log", down);
            imgui.internal.ImGui.dockBuilderDockWindow("Scene", rest.get());
            imgui.internal.ImGui.dockBuilderFinish(dock);
        }
        ImGui.begin("Hierarchy");
        treeX = ImGui.getWindowPosX() + ImGui.getWindowWidth() / 2f;
        treeY = ImGui.getWindowPosY() + ImGui.getWindowHeight() / 2f;
        for (Project.Entry e : PROJECTS) {
            if (ImGui.selectable(e.name(), project != null && project.entry == e)) {
                steps.add(() -> open(e, null, null));
            }
        }
        ImGui.end();
        ImGui.begin("Inspector");
        ImGui.text("Position 1.250  0.000  -3.500");
        ImGui.textWrapped(error == null ? "No error" : error);
        ImGui.text("pointer in the game: " + seenX + ", " + seenY);
        ImGui.end();
        ImGui.begin("Log");
        tabX = dragDown ? tabX : ImGui.getWindowPosX() + 80f;
        tabY = dragDown ? tabY : ImGui.getWindowPosY() + 9f;
        ImGui.text("...");
        ImGui.end();
        ImGui.begin("Assets");
        for (int i = 0; i < thumbnails.size(); i++) {
            ImGui.image(thumbnails.get(i).getTextureObjectHandle(), 72, 72, 0, 1, 1, 0);
            if ((i + 1) % 11 != 0) {
                ImGui.sameLine();
            }
        }
        ImGui.end();
        ImGui.setNextWindowSize(800, 500, ImGuiCond.FirstUseEver);
        ImGui.begin("Scene");
        ImVec2 at = ImGui.getCursorScreenPos();
        ImVec2 room = ImGui.getContentRegionAvail();
        if (project != null && room.x > 16 && room.y > 16) {
            project.mouseOffsetX = (int) at.x;
            project.mouseOffsetY = (int) at.y;
            if (view != null) {
                ImGui.image(view.getTextureObjectHandle(), view.getWidth(), view.getHeight(), 0, 1, 1, 0);
                viewHovered = ImGui.isItemHovered();
            }
            try {
                project.size((int) room.x, (int) room.y);
            } catch (Exception problem) {
                failed(problem);
            }
        } else if (project == null) {
            ImGui.text("No project is running");
        }
        ImGui.end();
    }

    /** Hands clicks and keys to the game while the pointer is in its panel. */
    private final class ToView extends InputAdapter {

        private boolean hand(Predicate<InputProcessor> event) {
            return (viewHovered || forced) && project != null && project.deliver(event);
        }

        private int x(int x) {
            return x - project.mouseOffsetX;
        }

        private int y(int y) {
            return y - project.mouseOffsetY;
        }

        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            return hand(p -> p.touchDown(seenX = x(x), seenY = y(y), pointer, button));
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            return hand(p -> p.touchUp(x(x), y(y), pointer, button));
        }

        @Override
        public boolean mouseMoved(int x, int y) {
            return hand(p -> p.mouseMoved(x(x), y(y)));
        }

        @Override
        public boolean touchDragged(int x, int y, int pointer) {
            return hand(p -> p.touchDragged(x(x), y(y), pointer));
        }

        @Override
        public boolean keyDown(int key) {
            return hand(p -> p.keyDown(key));
        }

        @Override
        public boolean keyUp(int key) {
            return hand(p -> p.keyUp(key));
        }
    }

    /** A scene of the program's own: a map of the project with its components, but none of its systems. */
    private static final class MapScene extends Scene {
        private final String map;

        MapScene(String map) {
            this.map = map;
        }

        @Override
        protected void enter(EngineContext context) {
            new LevelLoader(context.assets(), context.prefabs()).load(world(), map);
            PerspectiveCamera camera = context.renderer().camera();
            camera.position.set(0f, 12f, 16f);
            camera.up.set(Vector3.Y);
            camera.lookAt(0f, 0f, 0f);
            camera.update();
        }
    }

    private static void say(String format, Object... values) {
        System.out.println("S3-12 " + String.format(Locale.ROOT, format, values));
    }

    @Override
    public void dispose() {
        close();
        buffers.forEach(FrameBuffer::dispose);
        gl3.shutdown();
        glfw.shutdown();
        ImGui.destroyContext();
    }
}
