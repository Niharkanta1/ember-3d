package dev.ember3d.nav;

import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.Arrays;

/**
 * Steps a {@link NavCrowd} in {@code FIXED}: takes in new agents and lets go of those that are gone, moves the
 * entities or writes their wanted velocities, takes them over links, and reports {@link CrowdArrived},
 * {@link CrowdNoWay} and {@link CrowdLinkReached}. Add it after the systems that set targets and before those that move
 * entities by {@link CrowdAgent#desiredVelocity}. Disposes the crowd when the world is cleared.
 */
@PublicApi
public final class CrowdSystem extends EntitySystem {

    private static final float BY_LENGTH = -1f;

    /**
     * Whether agents are moved over off-mesh links by themselves. If not, they stand at a link's start after
     * {@link CrowdLinkReached}, for the game to move, until {@link NavCrowd#finishLink}.
     */
    public boolean handleLinks = true;

    private final NavCrowd crowd;
    /** Null: nothing is reported. */
    private final EventBus events;
    private final float[] linkTimes = new float[NavLinkKind.values().length];
    /** The step's length; 0 when there is no agent. */
    private float delta;

    /** Without events. */
    public CrowdSystem(World world, NavCrowd crowd) {
        this(world, crowd, null);
    }

    public CrowdSystem(World world, NavCrowd crowd, EventBus events) {
        super(Phase.FIXED, world.family(CrowdAgent.class, Transform.class));
        this.crowd = crowd;
        this.events = events;
        Arrays.fill(linkTimes, BY_LENGTH);
        setLinkTime(NavLinkKind.JUMP, 0.6f);
        setLinkTime(NavLinkKind.DROP, 0.4f);
        setLinkTime(NavLinkKind.DOOR, 0.3f);
        crowd.attach(world);
    }

    /**
     * How long agents take over every link of a kind. At first 0.6 s for a jump, 0.4 s for a drop and 0.3 s for a door;
     * a ladder is climbed at 1 m/s and a custom link walked at the agent's top speed.
     */
    public void setLinkTime(NavLinkKind kind, float seconds) {
        if (!(seconds >= 0f) || seconds == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("A link takes 0 seconds or more, not " + seconds);
        }
        linkTimes[kind.ordinal()] = seconds;
    }

    /** Seconds, or below 0 to go by the link's length. */
    float linkTime(NavLinkKind kind) {
        return linkTimes[kind.ordinal()];
    }

    @Override
    protected void begin() {
        delta = 0f;
        crowd.sweep();
    }

    @Override
    protected void process(int entity, float delta) {
        this.delta = delta;
        crowd.prepare(entity, delta);
    }

    @Override
    protected void end() {
        if (delta > 0f) {
            crowd.step(this, events, delta);
        }
    }

    @Override
    protected void removed() {
        crowd.dispose();
    }
}
