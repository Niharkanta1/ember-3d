package dev.ember3d.games.tumble.boss;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaPlan;
import java.util.Map;

/**
 * The barrel racks on the arena's rim (F3-092): on the Foreman's command a rack lets a barrel go, lying on its side,
 * rolling down the steps into the ring towards the player. A barrel that goes off near the Foreman counts towards
 * opening its armour.
 */
public final class BarrelRack {

    /** How much a barrel's way may turn towards the player, as a share of its roll. */
    private static final float AIM = 0.35f;
    /** Above the rim's top, metres. */
    private static final float ABOVE = 0.6f;

    private final World world;
    private final PrefabLibrary prefabs;
    private final ForemanData data;
    private final AreaPlan.Place arena;
    private final Vector3 at = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 velocity = new Vector3();
    private final Quaternion rotation = new Quaternion();
    private final Map<String, Object> overrides = Map.of("RigidBody.startVelocity", velocity, "Transform.rotation",
            rotation);
    private int released;

    public BarrelRack(World world, PrefabLibrary prefabs, ForemanData data, AreaPlan.Place arena) {
        this.world = world;
        this.prefabs = prefabs;
        this.data = data;
        this.arena = arena;
    }

    /**
     * Lets a barrel go from rack {@code rack} (by its index, wrapped), turned a little towards (x, z); returns it.
     *
     * @param rimHeight the height of the rim above the arena's floor, metres
     */
    public int release(int rack, float towardX, float towardZ, float rimHeight) {
        float[] r = data.racks[Math.floorMod(rack, data.racks.length)];
        arena.toWorld(r[0], rimHeight + ABOVE, r[1], at);
        arena.toWorld(r[0] + r[2], rimHeight + ABOVE, r[1] + r[3], ahead);
        float dx = ahead.x - at.x;
        float dz = ahead.z - at.z;
        float side = (towardX - at.x) * -dz + (towardZ - at.z) * dx;   // to the left of the roll is positive
        float turn = MathUtils.clamp(side * 0.05f, -AIM, AIM);
        float rx = dx - dz * turn;
        float rz = dz + dx * turn;
        float len = (float) Math.sqrt(rx * rx + rz * rz);
        rx /= len;
        rz /= len;
        // on its side, across the roll; given at its spawn: the Foreman's step makes it, its components come after
        rotation.setEulerAngles(MathUtils.atan2(rx, rz) * MathUtils.radiansToDegrees, 0f, 90f);
        velocity.set(rx * data.barrelSpeed, 0f, rz * data.barrelSpeed);
        released++;
        return prefabs.spawn(world, data.barrel, at.x, at.y, at.z, overrides);
    }

    /** Barrels let go. */
    public int released() {
        return released;
    }
}
