package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.GroundProbe;
import dev.ember3d.kit.procgen.AreaModules;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.RoomGrid;

/**
 * Closes an area's gates for its fight (F3-092, as F3-041's room fights): a static wall a little wider than a gate
 * across each one, just outside the area so that it never closes on the player, and opens them again.
 */
public final class GateBarriers {

    /** Barriers are this much wider than a gate, metres. */
    private static final float WIDER = 0.6f;
    private static final float THICK = 0.6f;
    /** How far outside the area's edge, metres. */
    private static final float OUTSIDE = 0.8f;
    static final String MODEL = "model.box";
    public static final String MATERIAL = "material.barrier";

    private final World world;
    private final GroundProbe heightAt;
    private final float height;
    private final IntArray walls = new IntArray();

    /**
     * @param heightAt the ground's height at (x, z)
     * @param height   the barriers' height, metres
     */
    public GateBarriers(World world, GroundProbe heightAt, float height) {
        this.world = world;
        this.heightAt = heightAt;
        this.height = height;
    }

    /** Puts a barrier across each gate of {@code plan}; the ones of an earlier fight go first. */
    public void close(AreaPlan plan) {
        open();
        for (AreaPlan.Gate g : plan.gates()) {
            float sx = RoomGrid.stepX(g.side());
            float sz = RoomGrid.stepZ(g.side());
            float x = g.xMm() / 1000f + sx * OUTSIDE;
            float z = g.zMm() / 1000f + sz * OUTSIDE;
            // the ground outside may not be made yet (the salvager put straight into the area): then the barrier
            // stands at the gate's height rather than at a height that is not a number (F3-094)
            float outside = heightAt.heightAt(x, z);
            float gate = g.heightMm() / 1000f;
            float ground = Float.isNaN(outside) ? gate : Math.min(outside, gate);
            float wide = AreaModules.GATE_WIDTH + WIDER;
            int wall = world.create();
            Transform t = world.add(wall, new Transform());
            t.position.set(x, ground + height / 2f - 0.5f, z);
            t.scale.set(sx != 0f ? THICK : wide, height + 1f, sx != 0f ? wide : THICK);
            Model m = world.add(wall, new Model(MODEL));
            m.material = MATERIAL;
            world.add(wall, new RigidBody());   // a static box of the entity's scale
            walls.add(wall);
        }
    }

    /** Takes the barriers away. */
    public void open() {
        for (int i = 0; i < walls.size; i++) {
            if (world.isAlive(walls.get(i))) {
                world.destroy(walls.get(i));
            }
        }
        walls.clear();
    }

    /** Barriers standing. */
    public int count() {
        return walls.size;
    }

    /** The barrier standing at {@code index} (tests). */
    int wall(int index) {
        return walls.get(index);
    }
}
