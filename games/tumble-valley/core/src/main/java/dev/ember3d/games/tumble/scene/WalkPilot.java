package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.world.RouteWalker;
import dev.ember3d.games.tumble.world.ValleyRoute;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.common.Intent;
import java.util.Locale;

/**
 * The dev launcher's {@code --walk} (F3-091 criteria 3 and 5): walks the player from the safe place to the boss's
 * arena with a {@link RouteWalker}, in {@code INPUT} after the character kit's controls so that its move is the one
 * used, and records every frame's time but the first second's; at the end it logs the median, the 95th percentile and the longest frame and
 * streaming step. Allocates nothing while walking.
 */
final class WalkPilot extends EntitySystem implements RunPilot {

    private static final Log LOG = Log.get("walk");
    /** Frames left out at the start, while shaders compile and the camera settles: a second at 60 fps. */
    private static final int SETTLE_FRAMES = 60;

    private final ValleyWorld valley;
    private final int player;
    private final RouteWalker walker;
    private final FloatArray frames = new FloatArray(RouteWalker.MOST_FRAMES);
    private final ValleyRoute route;
    private boolean done;
    private int settling = SETTLE_FRAMES;

    WalkPilot(World world, ValleyWorld valley, int player) {
        super(Phase.INPUT, world.family(Intent.class));
        this.valley = valley;
        this.player = player;
        route = ValleyRoute.toArena(valley);
        walker = new RouteWalker(route);
        world.add(player, new Intent());
        valley.resetWorstStep();
    }

    @Override
    protected void process(int entity, float delta) {
        if (entity != player || done) {
            return;
        }
        walker.steer(world().get(player, Transform.class).position, world().get(player, CharacterController.class),
                world().get(player, Intent.class), delta);
    }

    /** Records a frame's time; true once the walk has ended, the first time. */
    @Override
    public boolean update(float delta) {
        if (done) {
            return false;
        }
        if (settling > 0) {
            settling--;
        } else {
            frames.add(delta * 1000f);
        }
        if (!walker.arrived() && frames.size < RouteWalker.MOST_FRAMES) {
            return false;
        }
        done = true;
        world().remove(player, Intent.class);
        LOG.info(report());
        return true;
    }

    @Override
    public boolean measuring() {
        return settling == 0 && !done;
    }

    @Override
    public String outcome() {
        return String.format(Locale.ROOT, "walk %s after %d frames through %d areas, %d jumps",
                walker.arrived() ? "reached the arena" : "did not reach the arena", frames.size, route.rooms().size,
                walker.jumps());
    }

    private String report() {
        float[] sorted = new float[frames.size];
        System.arraycopy(frames.items, 0, sorted, 0, frames.size);
        java.util.Arrays.sort(sorted);
        return String.format(Locale.ROOT, "Walk of seed %d %s after %d frames through %d areas, %d jumps: frame median"
                        + " %.2f ms, 95th %.2f ms, longest %.2f ms; longest streaming step %.2f ms (%s)",
                valley.seed(), walker.arrived() ? "reached the arena" : "did not reach the arena", frames.size,
                route.rooms().size, walker.jumps(), percentile(sorted, 0.5f), percentile(sorted, 0.95f),
                sorted.length == 0 ? 0f : sorted[sorted.length - 1], valley.worstStepMillis(),
                valley.worstStepName());
    }

    private static float percentile(float[] sorted, float share) {
        return sorted.length == 0 ? 0f : sorted[Math.min(sorted.length - 1, (int) (share * sorted.length))];
    }
}
