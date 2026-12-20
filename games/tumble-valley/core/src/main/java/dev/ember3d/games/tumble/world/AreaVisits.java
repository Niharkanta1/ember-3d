package dev.ember3d.games.tumble.world;

import dev.ember3d.event.EventBus;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.RoomEntered;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.procgen.WorldStreamer;
import java.util.Objects;

/**
 * Which areas the player has been in: on entering one it is marked visited in the {@link WorldState} and
 * {@link RoomEntered} is published, so the minimap ({@code WorldMap}, F3-042) shows it. Generated ground has no doors
 * to cross, so the area under the player's feet is the one entered. Allocates nothing while the area stays the same.
 */
final class AreaVisits {

    private final EventBus events;
    private final WorldStreamer streamer;
    private final WorldState state;
    private final Ground ground;
    private AreaPlan current;

    AreaVisits(EventBus events, WorldStreamer streamer, WorldState state, Ground ground) {
        this.events = Objects.requireNonNull(events, "events");
        this.streamer = Objects.requireNonNull(streamer, "streamer");
        this.state = Objects.requireNonNull(state, "state");
        this.ground = Objects.requireNonNull(ground, "ground");
    }

    /** Looks at the area under (x, z); returns true when the player has just come into a new one. */
    boolean update(float x, float z) {
        AreaGround area = ground.areaAt(x, z);
        AreaPlan plan = area == null ? null : area.plan();
        if (plan == null || plan == current) {
            return false;
        }
        current = plan;
        SectorLayout layout = streamer.layout(plan.sectorX(), plan.sectorZ());
        if (layout == null) {
            return false;
        }
        state.setVisited(layout, plan.room());
        events.publish(new RoomEntered(layout, plan.room()));
        return true;
    }

    /** The plan of the area the player was last in, or null. */
    AreaPlan current() {
        return current;
    }

    void reset() {
        current = null;
    }
}
