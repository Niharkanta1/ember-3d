package dev.ember3d.demo.ground;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.Ground;

/** Finds deep water with a shore beside it and drops crates and barrels into it (F3-082). */
final class WaterShow {

    /** Deep enough that a prop dropped from {@link #ABOVE} does not touch the ground, in metres. */
    private static final float DEEP = 1.3f;
    private static final float ABOVE = 1.5f;
    private static final float APART = 1.2f;
    private static final float FAR = 60f;
    /** The shore is looked for within this distance of the deep place. */
    private static final float NEAR = 12f;
    private static final int PROPS = 8;

    /** The middle of the deep place, at the water's level. */
    final Vector3 deep = new Vector3();
    /** A place to stand beside it, on the land or in shallow water. */
    final Vector3 shore = new Vector3();
    private final IntArray dropped = new IntArray();

    /** Looks around a place; false if there is none. */
    boolean find(Ground ground, float x, float z) {
        for (float r = 0f; r < FAR; r += 2f) {
            int steps = Math.max(1, Math.round(r * 3f));
            for (int i = 0; i < steps; i++) {
                float px = x + r * MathUtils.cosDeg(i * 360f / steps);
                float pz = z + r * MathUtils.sinDeg(i * 360f / steps);
                if (allDeep(ground, px, pz) && shoreOf(ground, px, pz)) {
                    deep.set(px, level(ground, px, pz), pz);
                    return true;
                }
            }
        }
        return false;
    }

    private static float level(Ground ground, float x, float z) {
        AreaGround area = ground.areaAt(x, z);
        return area == null ? Float.NaN : area.plan().theme().waterLevel();
    }

    private static float depth(Ground ground, float x, float z) {
        return level(ground, x, z) - ground.heightAt(x, z);
    }

    private static boolean allDeep(Ground ground, float x, float z) {
        for (int i = 0; i < 9; i++) {
            if (!(depth(ground, x + (i % 3 - 1) * 2f, z + (i / 3 - 1) * 2f) > DEEP)) {
                return false;
            }
        }
        return true;
    }

    private boolean shoreOf(Ground ground, float x, float z) {
        for (float r = 4.5f; r < NEAR; r += 0.5f) {
            for (int angle = 0; angle < 360; angle += 10) {
                float px = x + r * MathUtils.cosDeg(angle);
                float pz = z + r * MathUtils.sinDeg(angle);
                float above = -depth(ground, px, pz);
                if (above > -0.5f && above < 2.5f && flat(ground, px, pz)) {
                    shore.set(px, ground.heightAt(px, pz), pz);
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether the player can stand there without sliding into the water. */
    private static boolean flat(Ground ground, float x, float z) {
        float h = ground.heightAt(x, z);
        return Math.abs(ground.heightAt(x + 0.5f, z) - h) < 0.4f && Math.abs(ground.heightAt(x - 0.5f, z) - h) < 0.4f
                && Math.abs(ground.heightAt(x, z + 0.5f) - h) < 0.4f
                && Math.abs(ground.heightAt(x, z - 0.5f) - h) < 0.4f;
    }

    /** The camera's yaw from over the water, where nothing is in its way: along the shore, with the props beside. */
    float yaw() {
        return MathUtils.atan2(deep.x - shore.x, deep.z - shore.z) * MathUtils.radiansToDegrees + 80f;
    }

    /** Drops the props; the ones of the last time go. */
    void drop(World world, PrefabLibrary prefabs) {
        for (int i = 0; i < dropped.size; i++) {
            if (world.isAlive(dropped.get(i))) {
                world.destroy(dropped.get(i));
            }
        }
        dropped.clear();
        for (int i = 0; i < PROPS; i++) {
            int e = prefabs.spawn(world, i % 2 == 0 ? "prefab.crate" : "prefab.barrel",
                    deep.x + (i % 3 - 1) * APART, deep.y + ABOVE + i / 3 * APART, deep.z + (i / 3 - 1) * APART);
            dropped.add(e);
        }
    }
}
