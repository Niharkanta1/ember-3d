package dev.ember3d.kit.travel;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.collision.TriggerExited;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.TriggerZone;
import dev.ember3d.kit.common.TriggerZoneSystem;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Exits from map to map (F3-126). */
class MapExitSystemTest {

    private static final class Named extends Scene {
        @Override
        protected void enter(EngineContext context) {
            // never entered here
        }
    }

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(1f / 60f);
    private final List<String> made = new ArrayList<>();
    private final List<Scene> changes = new ArrayList<>();
    private final List<ExitTaken> heard = new ArrayList<>();
    private boolean noScene;
    private final MapExitSystem exits;
    private final int player = world.create();

    MapExitSystemTest() {
        world.addSystem(new TriggerZoneSystem(world, events));
        exits = new MapExitSystem(world, events, map -> map.startsWith("map."), (map, arrival) -> {
            assertThat(heard).as("the event comes first").isNotEmpty();
            made.add(map + " " + arrival);
            return noScene ? null : new Named();
        }, changes::add);
        world.addSystem(exits);
        events.on(ExitTaken.class, heard::add);
        world.tag(player, "player");
    }

    private int exit(String map, String arrival) {
        int e = world.create();
        world.add(e, new TriggerZone()).tag = "player";
        MapExit exit = world.add(e, new MapExit());
        exit.map = map;
        exit.arrival = arrival;
        return e;
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    private void enter(int zone, int entity) {
        events.queue(new TriggerEntered(zone, entity));
        steps(1);
    }

    @Test
    void thePlayerGoesToTheTargetAndABarrelDoesNot() {
        int gate = exit("map.works", "gate");
        steps(20);
        enter(gate, world.create());
        assertThat(heard).isEmpty();
        enter(gate, player);
        assertThat(heard).containsExactly(new ExitTaken(gate, player, "map.works", "gate"));
        assertThat(made).containsExactly("map.works gate");
        assertThat(changes).hasSize(1);
    }

    @Test
    void theFirstExitCounts() {
        int first = exit("map.a", "");
        int second = exit("map.b", "");
        steps(20);
        events.queue(new TriggerEntered(first, player));
        events.queue(new TriggerEntered(second, player));
        steps(5);
        assertThat(made).as("without an arrival the player's place").containsExactly("map.a player");
        assertThat(exits.take(second)).isFalse();
    }

    @Test
    void whoArrivesInAnExitMustLeaveItOnce() {
        int gate = exit("map.works", "gate");
        world.get(gate, TriggerZone.class).once = true;
        enter(gate, player);
        steps(60);
        assertThat(changes).isEmpty();
        events.queue(new TriggerExited(gate, player));
        steps(1);
        enter(gate, player);
        assertThat(changes).hasSize(1);
    }

    @Test
    void anExitThatLeadsNowhereKeepsThePlayer() {
        int lost = exit("nothing", "gate");
        int empty = exit("", "");
        steps(20);
        enter(lost, player);
        enter(empty, player);
        assertThat(heard).isEmpty();
        noScene = true;
        int gate = exit("map.works", "gate");
        enter(gate, player);
        assertThat(changes).isEmpty();
        noScene = false;
        assertThat(exits.take(gate)).as("it is tried again").isTrue();
        assertThat(heard.get(1).entity()).isEqualTo(World.NONE);
    }

    @Test
    void framesWithoutAnExitTakenAllocateNothing() {
        exit("map.works", "gate");
        steps(20_000);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long least = Long.MAX_VALUE;   // of some batches: the JVM compiles now and then
        for (int batch = 0; batch < 8; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            steps(1_000);
            least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(least).isZero();
    }
}
