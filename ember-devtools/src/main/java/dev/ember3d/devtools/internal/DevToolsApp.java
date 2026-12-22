package dev.ember3d.devtools.internal;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.devtools.internal.editor.ViewArea;
import dev.ember3d.core.Log;
import dev.ember3d.input.InputCapture;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import java.util.Objects;

/**
 * Runs the game and draws the dev tools over it in the same LWJGL3 window (F3-006; Ember2D F-018 and spike S-01):
 * ImGui attaches to libGDX's GLFW window after the game's {@code create()}, draws after each game frame and shuts
 * down before the game is disposed. F1 shows and hides the tools, F2 opens and closes the editor; while ImGui wants the mouse or keyboard the engine's
 * {@link InputCapture} keeps those events from the game's actions.
 */
public final class DevToolsApp implements ApplicationListener {

    private static final Log LOG = Log.get("devtools");

    private final EmberGame game;
    private final GameProject project;
    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private DevState state;
    private Panels panels;
    private boolean attached;
    private Screenshots screenshots;
    private boolean visible;
    private boolean hideAfterEditor;   // F2 opened the tools, so leaving the editor hides them again (F3-055)

    /** @param project what the game tells the editor, or null */
    public DevToolsApp(EmberGame game, GameProject project) {
        this.game = Objects.requireNonNull(game, "game");
        this.project = project;
    }

    @Override
    public void create() {
        game.create();
        EngineContext context = game.context();
        state = new DevState(context, project, new ViewArea(), new PanelFlags(), null);
        panels = new Panels(state);
        if (!(Gdx.graphics instanceof Lwjgl3Graphics graphics)) {
            LOG.warn("Dev tools need the LWJGL3 desktop backend; they are off");
            return;
        }
        ImGui.createContext();
        ImGui.getIO().setIniFilename(null);   // no imgui.ini: the layout is not saved
        glfw.init(graphics.getWindow().getWindowHandle(), true);   // forwards every event to libGDX's callbacks
        gl3.init("#version 150");   // GL 3.3 core context (F3-005): 150 works on every 3.2+ core profile
        attached = true;

        ImGuiIO io = ImGui.getIO();
        context.input().setCapture(new InputCapture() {
            @Override
            public boolean capturesKeyboard() {
                return visible && io.getWantCaptureKeyboard();
            }

            @Override
            public boolean capturesPointer() {
                return visible && io.getWantCaptureMouse();
            }
        });
        state.listen();
        LOG.info("Dev tools ready (ImGui " + ImGui.getVersion() + "); press F1, or F2 for the editor");
    }

    @Override
    public void render() {
        long start = System.nanoTime();
        game.render();
        if (screenshots == null) {
            screenshots = new Screenshots(System.getProperty("ember.screenshotDir"),
                    System.getProperty("ember.screenshotAt"));
        }
        screenshots.afterFrame(Gdx.graphics.getDeltaTime());   // before the panels: they never show in a shot
        if (!attached) {
            return;
        }
        state.frames.add(Gdx.graphics.getDeltaTime() * 1000f, (System.nanoTime() - start) / 1_000_000f);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F1)) {
            visible = !visible;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F2)) {   // F3-055
            if (state.editor.isOpen()) {
                state.editor.requestClose();
            } else {
                hideAfterEditor = !visible;
                state.editor.tryOpen();
            }
            visible = true;
        } else if (hideAfterEditor && !state.editor.isOpen()) {
            hideAfterEditor = false;
            visible = false;
        }
        if (!visible) {
            return;
        }
        gl3.newFrame();
        glfw.newFrame();
        ImGui.newFrame();
        try {
            panels.draw();
        } catch (RuntimeException e) {
            LOG.error("Dev tools panel failed", e);   // keep the game running
        }
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void pause() {
        game.pause();
    }

    @Override
    public void resume() {
        game.resume();
    }

    @Override
    public void dispose() {
        if (state != null) {
            state.stopListening();
        }
        if (attached) {
            gl3.shutdown();
            glfw.shutdown();
            ImGui.destroyContext();
            attached = false;
        }
        game.dispose();
    }
}
