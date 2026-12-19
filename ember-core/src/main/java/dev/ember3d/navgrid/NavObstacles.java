package dev.ember3d.navgrid;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Keeps a {@link NavGrid}'s cells blocked where entities with a {@link NavObstacle} stand (F3-086), grown by the
 * agents' radius, and opens them when an entity has moved more than {@value #FAR} m or is gone. It looks at
 * {@value #PER_STEP} entities a step in turn, so a change shows within a few steps however many there are. After the
 * grid {@linkplain NavGrid#moveBy moved}, all are placed again in one step.
 */
@PublicApi
public final class NavObstacles extends EntitySystem {

    /** Entities looked at in a step. */
    static final int PER_STEP = 128;
    /** Moves of up to this are let be, in metres. */
    static final float FAR = 1f;

    private final NavGrid grid;
    private final float agentRadius;
    private final Array<NavObstacle> placed = new Array<>(false, 64);
    private final Vector3 at = new Vector3();
    private int nextEntity;
    private int nextPlaced;
    private int movedX;
    private int movedZ;

    /** @param agentRadius the radius of the agents the grid is for, in metres */
    public NavObstacles(World world, NavGrid grid, float agentRadius) {
        super(Phase.FIXED, world.family(NavObstacle.class, Transform.class));
        this.grid = Objects.requireNonNull(grid, "grid");
        if (!(agentRadius >= 0f)) {
            throw new IllegalArgumentException("agent radius must be >= 0 (was " + agentRadius + ")");
        }
        this.agentRadius = agentRadius;
        movedX = grid.movedX();
        movedZ = grid.movedZ();
    }

    /** Obstacles on the grid now, those beyond its edge included. */
    public int count() {
        return placed.size;
    }

    /** Looks at every entity now: after loading, or before a path is needed in the same step. */
    public void updateAll() {
        again();
        leave(placed.size);
        place(family().entities().size);
    }

    @Override
    protected void begin() {
        again();
        leave(PER_STEP);
        place(PER_STEP);
    }

    @Override
    protected void process(int entity, float delta) {
    }

    /** After the grid moved, which takes every obstacle off it. */
    private void again() {
        if (movedX == grid.movedX() && movedZ == grid.movedZ()) {
            return;
        }
        movedX = grid.movedX();
        movedZ = grid.movedZ();
        for (int i = 0; i < placed.size; i++) {
            NavObstacle o = placed.get(i);
            grid.addObstacle(o.x, o.z, o.reach);
        }
    }

    private void leave(int most) {
        for (int i = Math.min(most, placed.size); i > 0; i--) {
            nextPlaced = nextPlaced < placed.size ? nextPlaced : 0;
            NavObstacle o = placed.get(nextPlaced);
            if (world().isAlive(o.entity) && world().get(o.entity, NavObstacle.class) == o) {
                nextPlaced++;
            } else {
                grid.removeObstacle(o.x, o.z, o.reach);
                o.placed = false;
                placed.removeIndex(nextPlaced);   // the last one takes its place
            }
        }
    }

    private void place(int most) {
        IntArray entities = family().entities();
        for (int i = Math.min(most, entities.size); i > 0; i--) {
            nextEntity = nextEntity < entities.size ? nextEntity : 0;
            int e = entities.get(nextEntity++);
            NavObstacle o = world().get(e, NavObstacle.class);
            world().transforms().getWorldPosition(e, at);
            float reach = Math.max(0f, o.radius) + agentRadius;
            if (o.placed) {
                float dx = at.x - o.x;
                float dz = at.z - o.z;
                if (dx * dx + dz * dz <= FAR * FAR && o.reach == reach) {
                    continue;
                }
                grid.removeObstacle(o.x, o.z, o.reach);
            } else {
                o.placed = true;
                o.entity = e;
                placed.add(o);
            }
            o.x = at.x;
            o.z = at.z;
            o.reach = reach;
            grid.addObstacle(o.x, o.z, o.reach);
        }
    }
}
