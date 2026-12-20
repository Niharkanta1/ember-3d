package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.ai.GroundProbe;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;

/**
 * The ground as the enemies' feet find it (F3-092): the terrain, or the top of a solid standing on it within
 * {@link #HEADROOM} (the places' ledges, steps, platforms and the arena's rim are boxes, F3-090), so a Scuttler stops
 * at a high box's edge as at a cliff. A ray down from that high above the terrain; enemies (their own layer) are not
 * seen. Allocates nothing.
 */
public final class SolidGround implements GroundProbe {

    /** Solids up to this high above the terrain count as ground, metres; above it they are roofs. */
    public static final float HEADROOM = 5f;
    /** The layer of the ground and the places' solids. */
    private static final int SOLIDS = 1;

    private final Physics physics;
    private final GroundProbe terrain;
    private final Vector3 from = new Vector3();
    private final Vector3 down = new Vector3(0f, -1f, 0f);
    private final CastHit hit = new CastHit();

    public SolidGround(Physics physics, GroundProbe terrain) {
        this.physics = physics;
        this.terrain = terrain;
    }

    @Override
    public float heightAt(float x, float z) {
        float t = terrain.heightAt(x, z);
        if (Float.isNaN(t)) {
            return t;
        }
        from.set(x, t + HEADROOM, z);
        return physics.raycast(from, down, HEADROOM + 0.5f, SOLIDS, hit) ? Math.max(t, hit.point.y) : t;
    }
}
