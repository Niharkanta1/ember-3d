package dev.ember3d.devtools.internal;

import dev.ember3d.app.EngineContext;
import dev.ember3d.devtools.EditorOptions;
import dev.ember3d.devtools.internal.editor.Editor;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import imgui.type.ImBoolean;
import java.util.ArrayDeque;
import java.util.Deque;

/** What the panels share (F3-006; Ember2D F-018): the engine, the selection, the logs and which panels are open. */
public final class DevState {

    /** Reload history lines kept for the Assets panel. */
    static final int RELOAD_HISTORY = 10;

    final EngineContext context;
    final ManualReloadWatcher reloads;   // null without hot reload
    final EventLog events = new EventLog(200);
    final FrameStats frames = new FrameStats(240);
    final Deque<String> reloadHistory = new ArrayDeque<>();
    String lastReloadError;
    int selected = World.NONE;

    final ImBoolean entitiesOpen = new ImBoolean(true);
    final ImBoolean inspectorOpen = new ImBoolean(true);
    final ImBoolean timeOpen = new ImBoolean(true);
    final ImBoolean frameOpen = new ImBoolean(false);
    final ImBoolean debugOpen = new ImBoolean(false);
    final ImBoolean eventsOpen = new ImBoolean(false);
    final ImBoolean assetsOpen = new ImBoolean(false);
    final ImBoolean animationOpen = new ImBoolean(false);   // F3-069
    // F3-020: render panels and debug draw options
    final ImBoolean cameraOpen = new ImBoolean(false);
    final ImBoolean lightingOpen = new ImBoolean(false);
    final ImBoolean shadersOpen = new ImBoolean(false);
    final ImBoolean selectionBounds = new ImBoolean(true);
    final ImBoolean allBounds = new ImBoolean(false);
    final ImBoolean lightRanges = new ImBoolean(false);
    final ImBoolean colliders = new ImBoolean(false);
    final ImBoolean originAxes = new ImBoolean(false);

    /** The game's renderer, or null without one (F3-004); read once when the tools attach. */
    final Renderer renderer;
    /** The editor (F3-055); its world is the current one while it is open. */
    final Editor editor;

    DevState(EngineContext context, ManualReloadWatcher reloads, EditorOptions options) {
        this.context = context;
        this.reloads = reloads;
        Renderer found;
        try {
            found = context.renderer();
        } catch (IllegalStateException e) {
            found = null;   // headless backend or a test context
        }
        this.renderer = found;
        this.editor = new Editor(context, found, () -> selected, e -> selected = e, options);
    }

    /** The current scene's world, or null. */
    World world() {
        return context.scenes().currentWorld();
    }

    /** The selected entity if it is still alive in the current world, else {@link World#NONE}. */
    int selection() {
        World w = world();
        if (w == null || selected == World.NONE || !w.isAlive(selected)) {
            return World.NONE;
        }
        return selected;
    }

    void reloaded(String line) {
        reloadHistory.addFirst(line);
        while (reloadHistory.size() > RELOAD_HISTORY) {
            reloadHistory.removeLast();
        }
    }
}
