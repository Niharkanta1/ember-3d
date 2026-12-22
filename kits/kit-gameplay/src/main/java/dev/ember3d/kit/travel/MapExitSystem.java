package dev.ember3d.kit.travel;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.app.Transition;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.TriggerZone;
import dev.ember3d.kit.common.ZoneEntered;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Changes to the scene of another map when a {@link MapExit} is entered (F3-126). Add it in the scene's {@code enter}
 * beside a {@code TriggerZoneSystem}:
 *
 * <pre>{@code
 * world().addSystem(new MapExitSystem(world(), context, (map, arrival) -> new YardScene(map, arrival)));
 * }</pre>
 *
 * <p>The first exit counts; the scene then ends. Who arrives inside an exit must leave it once before it works. An exit
 * to a map that does not exist only warns. It does no work in a frame without an exit taken.
 */
@PublicApi
public final class MapExitSystem extends EntitySystem {

    /** Where a player arrives if the exit names no spawn point. */
    public static final String PLAYER = "player";

    /** Who is in a zone within so many steps after the start has arrived there; zones answer after a step or two. */
    static final int ARRIVING_STEPS = 10;

    private static final Log LOG = Log.get("kit.travel");

    /** How long the picture fades out and in again, together; 0 changes at once. */
    public float fadeSeconds = 0.6f;

    private final EventBus events;
    private final Predicate<String> maps;
    private final MapScenes scenes;
    private final Consumer<Scene> change;
    private int steps;
    private boolean taken;

    public MapExitSystem(World world, EngineContext context, MapScenes scenes) {
        super(Phase.FIXED, world.family(MapExit.class));
        this.events = context.events();
        this.maps = context.assets()::contains;
        this.scenes = Objects.requireNonNull(scenes, "scenes");
        this.change = next -> context.scenes().replace(next, Transition.fade(fadeSeconds));
        events.on(ZoneEntered.class, this::entered);
    }

    /** For tests: without an engine. */
    MapExitSystem(World world, EventBus events, Predicate<String> maps, MapScenes scenes, Consumer<Scene> change) {
        super(Phase.FIXED, world.family(MapExit.class));
        this.events = events;
        this.maps = maps;
        this.scenes = scenes;
        this.change = change;
        events.on(ZoneEntered.class, this::entered);
    }

    @Override
    protected void begin() {
        if (steps <= ARRIVING_STEPS) {
            steps++;
        }
    }

    @Override
    protected void process(int entity, float delta) {
        // all work happens when a zone is entered
    }

    private void entered(ZoneEntered e) {
        if (!enabled || !world().isAlive(e.zone()) || !world().has(e.zone(), MapExit.class)) {
            return;
        }
        if (steps <= ARRIVING_STEPS) {
            TriggerZone zone = world().get(e.zone(), TriggerZone.class);
            if (zone != null) {
                zone.fired = false;   // a zone that works once has not been used by this
            }
            return;
        }
        take(e.zone(), e.entity());
    }

    /**
     * Leaves by an exit without its zone, for example a door that a key press opens.
     *
     * @return false when the exit leads nowhere, or another one was taken already
     */
    public boolean take(int exit) {
        return take(exit, World.NONE);
    }

    private boolean take(int exit, int entity) {
        MapExit way = world().isAlive(exit) ? world().get(exit, MapExit.class) : null;
        if (taken || way == null) {
            return false;
        }
        String map = way.map;
        if (map == null || map.isEmpty() || !maps.test(map)) {
            LOG.warn("The exit \"" + world().name(exit) + "\" leads to "
                    + (map == null || map.isEmpty() ? "no map" : "\"" + map + "\", which does not exist"));
            return false;
        }
        String arrival = way.arrival == null || way.arrival.isEmpty() ? PLAYER : way.arrival;
        taken = true;   // also for an exit that a handler of the event takes
        boolean left = false;
        try {
            events.publish(new ExitTaken(exit, entity, map, arrival));
            Scene next = scenes.create(map, arrival);
            if (next == null) {
                LOG.warn("The game has no scene for \"" + map + "\", where the exit \"" + world().name(exit)
                        + "\" leads");
                return false;
            }
            change.accept(next);
            left = true;
            return true;
        } finally {
            taken = left;
        }
    }
}
