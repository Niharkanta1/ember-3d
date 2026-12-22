package dev.ember3d.devtools.internal;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.devtools.internal.editor.Editor;
import dev.ember3d.devtools.internal.editor.OpenFiles;
import dev.ember3d.devtools.internal.editor.ViewArea;
import dev.ember3d.ecs.World;
import dev.ember3d.assets.AssetReloadFailed;
import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.event.Subscription;
import dev.ember3d.render.Renderer;
import imgui.type.ImBoolean;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** What the panels share (F3-006; Ember2D F-018): the engine, the selection, the logs and which panels are open. */
public final class DevState {

    /** Reload history lines kept for the Assets panel. */
    static final int RELOAD_HISTORY = 10;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    final EngineContext context;
    final ManualReloadWatcher reloads;   // null without hot reload
    final EventLog events = new EventLog(200);
    final FrameStats frames = new FrameStats(240);
    final Deque<String> reloadHistory = new ArrayDeque<>();
    String lastReloadError;
    int selected = World.NONE;

    final ImBoolean entitiesOpen;
    final ImBoolean inspectorOpen;
    final ImBoolean timeOpen;
    final ImBoolean frameOpen;
    final ImBoolean debugOpen;
    final ImBoolean eventsOpen;
    final ImBoolean assetsOpen;
    final ImBoolean animationOpen;   // F3-069
    // F3-020: render panels and debug draw options
    final ImBoolean cameraOpen;
    final ImBoolean lightingOpen;
    final ImBoolean shadersOpen;
    final ImBoolean selectionBounds = new ImBoolean(true);
    final ImBoolean allBounds = new ImBoolean(false);
    final ImBoolean lightRanges = new ImBoolean(false);
    final ImBoolean colliders = new ImBoolean(false);
    final ImBoolean originAxes = new ImBoolean(false);

    /** The game's renderer, or null without one (F3-004); read once when the tools attach. */
    final Renderer renderer;
    /** The editor (F3-055); its world is the current one while it is open. */
    final Editor editor;
    /** Where the game's picture is (F3-102). */
    final ViewArea view;
    /** Takes values of a played game into its map (F3-108); null where nothing is played. */
    ToMap toMap;
    private final List<Subscription> subscriptions = new ArrayList<>();

    /**
     * @param open which panels are open
     * @param files keeps several files open; null where nothing is edited
     */
    DevState(EngineContext context, GameProject project, ViewArea view, PanelFlags open, OpenFiles files) {
        this.entitiesOpen = open.of("Entities", true);
        this.inspectorOpen = open.of("Inspector", true);
        this.timeOpen = open.of("Time", true);
        this.frameOpen = open.of("Frame", false);
        this.debugOpen = open.of("Debug draw", false);
        this.eventsOpen = open.of("Events", false);
        this.assetsOpen = open.of("Assets", false);
        this.animationOpen = open.of("Animation", false);
        this.cameraOpen = open.of("Camera", false);
        this.lightingOpen = open.of("Lighting", false);
        this.shadersOpen = open.of("Shaders", false);
        this.context = context;
        this.reloads = context.config().assetWatcher instanceof ManualReloadWatcher m ? m : null;
        this.view = view;
        Renderer found;
        try {
            found = context.renderer();
        } catch (IllegalStateException e) {
            found = null;   // headless backend or a test context
        }
        this.renderer = found;
        this.editor = new Editor(context, found, () -> selected, e -> selected = e, project, view,
                files);
    }

    /** Starts following the game's events and reloads. */
    void listen() {
        subscriptions.add(context.events().monitor(e -> events.record(context.time().fixedTick(), e)));
        subscriptions.add(context.events().onGlobal(AssetReloaded.class,
                e -> reloaded(LocalTime.now().format(CLOCK) + "  " + e.id() + "  (" + e.path() + ")")));
        subscriptions.add(context.events().onGlobal(AssetReloadFailed.class, e -> {
            lastReloadError = LocalTime.now().format(CLOCK) + "  " + e.id() + " (" + e.path() + "): " + e.problem();
            reloaded(LocalTime.now().format(CLOCK) + "  " + e.id() + "  FAILED");
        }));
    }

    void stopListening() {
        subscriptions.forEach(Subscription::cancel);
        subscriptions.clear();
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
