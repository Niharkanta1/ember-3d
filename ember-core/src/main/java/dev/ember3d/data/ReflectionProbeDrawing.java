package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.ReflectionProbe;

/** Draws a {@link ReflectionProbe} in the dev tools and the editor (F3-154): its box, and where its picture is taken. */
final class ReflectionProbeDrawing implements ComponentDrawing<ReflectionProbe> {

    private static final Color BOX = new Color(0.8f, 0.6f, 1f, 1f);
    private static final float CROSS = 0.2f;

    private final Matrix4 place = new Matrix4();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    @Override
    public String draw(World world, int entity, ReflectionProbe probe, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "ReflectionProbe needs a Transform";
        }
        world.transforms().getWorldMatrix(entity, place);
        float x = probe.size.x * 0.5f;
        float y = probe.size.y * 0.5f;
        float z = probe.size.z * 0.5f;
        for (int axis = 0; axis < 3; axis++) {
            for (int i = 0; i < 4; i++) {
                float u = (i & 1) * 2f - 1f;
                float v = (i >> 1) * 2f - 1f;
                corner(a, axis, -1f, u, v, x, y, z);
                corner(b, axis, 1f, u, v, x, y, z);
                debug.line(a.x, a.y, a.z, b.x, b.y, b.z, BOX);
            }
            place.getTranslation(a);
            b.set(axis == 0 ? CROSS : 0f, axis == 1 ? CROSS : 0f, axis == 2 ? CROSS : 0f);
            debug.line(a.x - b.x, a.y - b.y, a.z - b.z, a.x + b.x, a.y + b.y, a.z + b.z, BOX);
        }
        String id = probe.picture;
        if (id != null && !id.isBlank() && (!assets.contains(id) || !"binary".equals(assets.type(id)))) {
            return "ReflectionProbe names '" + id + "', which is no picture of a probe";
        }
        return x * y * z == 0f || place.det() == 0f ? "ReflectionProbe is flat" : null;
    }

    private void corner(Vector3 out, int axis, float along, float u, float v, float x, float y, float z) {
        out.set((axis == 0 ? along : u) * x, (axis == 1 ? along : axis == 0 ? u : v) * y,
                (axis == 2 ? along : v) * z).mul(place);
    }
}
