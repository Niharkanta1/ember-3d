package dev.ember3d.render.internal;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.render.ReflectionProbe;

/** A {@link ReflectionProbe} in the world: where its box is, and its cube (F3-154). Only the cube needs OpenGL. */
final class ProbeState {

    final ReflectionProbe probe;
    /** The probe alone, for models that are drawn together. */
    final ProbeChoice alone = new ProbeChoice(this);
    /** From the world into the box, where it goes from -1 to 1 on each axis. */
    final Matrix4 toBox = new Matrix4();
    final Vector3 middle = new Vector3();
    /** Half of the box's sides in the world, metres. */
    final Vector3 half = new Vector3();
    /** False while it has no size. */
    boolean usable;
    /** The frame it was seen in. */
    int seen;
    /** Null until the picture was taken or read. */
    SurroundingCube cube;
    /** What the cube was made of: the picture's ID and the assets' generation, or null when it was taken. */
    String from;
    int generation;
    /** The refresh of the sky light it was taken after. */
    int refresh = -1;

    /** No other probe has it at the same time. */
    final int number;
    private final ObjectMap<String, String> keys = new ObjectMap<>();
    private final Vector3 at = new Vector3();

    ProbeState(ReflectionProbe probe, int number) {
        this.probe = probe;
        this.number = number;
    }

    /** Where the box is; {@code world} is its entity's matrix. */
    void place(Matrix4 world) {
        float[] m = world.val;
        middle.set(m[Matrix4.M03], m[Matrix4.M13], m[Matrix4.M23]);
        half.set(Math.abs(probe.size.x) * 0.5f * Vector3.len(m[0], m[1], m[2]),
                Math.abs(probe.size.y) * 0.5f * Vector3.len(m[4], m[5], m[6]),
                Math.abs(probe.size.z) * 0.5f * Vector3.len(m[8], m[9], m[10]));
        usable = half.x > 1e-4f && half.y > 1e-4f && half.z > 1e-4f;
        if (usable) {
            toBox.set(world).scale(probe.size.x * 0.5f, probe.size.y * 0.5f, probe.size.z * 0.5f).inv();
        }
    }

    float volume() {
        return half.x * half.y * half.z;
    }

    /** How much a place belongs to the box: 0.5 on its side, 1 and 0 half the margin inside and outside of it. */
    float weight(float x, float y, float z) {
        at.set(x, y, z).mul(toBox);
        float inside = Math.min((1f - Math.abs(at.x)) * half.x, Math.min((1f - Math.abs(at.y)) * half.y,
                (1f - Math.abs(at.z)) * half.z));
        if (!(probe.margin > 0f)) {
            return inside >= 0f ? 1f : 0f;
        }
        return Math.max(0f, Math.min(1f, 0.5f + inside / probe.margin));
    }

    /** The name of the instanced group of a material in this box. */
    String key(String material) {
        String key = keys.get(material);
        if (key == null) {
            key = material + '\n' + number;
            keys.put(material, key);
        }
        return key;
    }
}
