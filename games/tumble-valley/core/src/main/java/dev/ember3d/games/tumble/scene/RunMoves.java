package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.procgen.AreaPlan;

/** What the {@link RunPilot}s share: where an area's middle is, holding the salvager there, and aiming (F3-094). */
final class RunMoves {

    static final Log LOG = Log.get("budget");
    /** Shots leave this far above the salvager's feet, as the aim's. */
    static final float GUN_HEIGHT = 1.2f;
    /** An enemy is aimed at this far above its feet. */
    static final float MIDDLE = 0.8f;

    private static final Vector3 SCRATCH = new Vector3();

    private RunMoves() {
    }

    /** The middle of an area, where its paths meet, on its ground. */
    static Vector3 hub(ValleyWorld valley, int room, Vector3 out) {
        AreaPlan plan = valley.rule().plan(valley.layout(), room);
        return out.set(plan.hubXMm() / 1000f, plan.hubHeightMm() / 1000f + 0.1f, plan.hubZMm() / 1000f);
    }

    /** Keeps the salvager at a point, standing, while an area is made around it. */
    static void hold(World world, int player, Vector3 at) {
        world.get(player, Transform.class).teleport(at.x, at.y, at.z);
    }

    /** The salvager takes no damage and is at full health. */
    static void invulnerable(World world, int player) {
        Health h = world.get(player, Health.class);
        h.damageMultiplier = 0;
        h.current = h.max;
    }

    /** The living member nearest to a point, or {@link World#NONE}. */
    static int nearest(World world, IntArray members, Vector3 from) {
        int best = World.NONE;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < members.size; i++) {
            int e = members.get(i);
            if (!world.isAlive(e)) {
                continue;
            }
            Health h = world.get(e, Health.class);
            if (h != null && h.dead) {
                continue;
            }
            float d = world.transforms().getWorldPosition(e, SCRATCH).dst2(from);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }
}
