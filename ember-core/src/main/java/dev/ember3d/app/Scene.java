package dev.ember3d.app;

import dev.ember3d.assets.AssetReloaded;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Timers;
import dev.ember3d.core.Tweens;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.ui.Ui;

/**
 * One screen of a game: a level, a menu, a cutscene (F-010). A scene owns a {@link World}, its own timers and tweens,
 * and the event subscriptions it makes with {@code context.events().on(...)}; all of them are released when the scene
 * exits. Scenes are started with {@link SceneManager} ({@code context.scenes()}) or {@code EngineConfig.firstScene}.
 *
 * <pre>{@code
 * final class LevelScene extends Scene {
 *     protected void enter(EngineContext ctx) {
 *         int player = ctx.prefabs().spawn(world(), "prefab.player", 0f, 0f, 0f);
 *         ctx.renderer().camera().position.set(0f, 12f, -8f);
 *         ctx.renderer().camera().lookAt(0f, 0f, 0f);
 *     }
 * }
 * }</pre>
 */
@PublicApi
public abstract class Scene {

    private EngineContext context;
    private World world;
    private Timers timers;
    private Tweens tweens;
    DefaultEventBus.Scope eventScope;
    Ui ui;

    /** Builds the scene: entities, systems, subscriptions. Its asset group is already loaded. */
    protected abstract void enter(EngineContext context);

    /** Called before the scene's world, subscriptions, timers and tweens are released. */
    protected void exit() {
    }

    /** Per-frame hook in {@code UPDATE}, after the world's systems; {@code delta} is scaled (0 while paused). */
    protected void update(float delta) {
    }

    /**
     * Hot reload (dev builds, F-008): an asset changed while this scene runs. Return true when the scene applied the
     * change itself. For a {@code map} that no scene handles the engine restarts the current scene; other assets are
     * picked up by the engine's caches anyway.
     */
    protected boolean onAssetReloaded(AssetReloaded event) {
        return false;
    }

    /** Asset group loaded before {@link #enter} and unloaded after {@link #exit} (unless another scene uses it). */
    protected String assetGroup() {
        return null;
    }

    /** The scene's world; cleared when the scene exits. */
    protected final World world() {
        requireActive();
        return world;
    }

    protected final EngineContext context() {
        requireActive();
        return context;
    }

    /**
     * The scene's UI (F-012): a Scene2D stage above the world, created on first use and disposed when the scene exits.
     *
     * @throws IllegalStateException without a renderer (headless backends, test contexts)
     */
    protected final Ui ui() {
        requireActive();
        if (ui == null) {
            ui = context.scenes().createUi();
        }
        return ui;
    }

    /** Timers that run while this scene is the current scene and are cancelled when it exits. */
    protected final Timers timers() {
        requireActive();
        return timers;
    }

    /** Tweens that run while this scene is the current scene and are cancelled when it exits. */
    protected final Tweens tweens() {
        requireActive();
        return tweens;
    }

    final boolean isActive() {
        return context != null;
    }

    final void attach(EngineContext context, World world, Timers timers, Tweens tweens) {
        this.context = context;
        this.world = world;
        this.timers = timers;
        this.tweens = tweens;
    }

    final void detach() {
        context = null;
        world = null;
        timers = null;
        tweens = null;
        eventScope = null;
    }

    final World worldInternal() {
        return world;
    }

    final Timers timersInternal() {
        return timers;
    }

    final Tweens tweensInternal() {
        return tweens;
    }

    private void requireActive() {
        if (context == null) {
            throw new IllegalStateException(getClass().getSimpleName() + " is not active (use it from enter() onwards, "
                    + "until exit() returns)");
        }
    }
}
