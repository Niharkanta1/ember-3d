package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.EnvironmentArea;

/** Draws an {@link EnvironmentArea} in the dev tools and the editor (F3-124): its sides, and where it begins. */
final class EnvironmentAreaDrawing implements ComponentDrawing<EnvironmentArea> {

    private static final Color AREA = new Color(0.35f, 0.9f, 0.75f, 1f);
    private static final Color BEGINS = new Color(0.35f, 0.9f, 0.75f, 0.35f);
    private static final int STEPS = 32;

    private final Matrix4 place = new Matrix4();
    private final Vector3 scale = new Vector3();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    @Override
    public String draw(World world, int entity, EnvironmentArea area, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "EnvironmentArea needs a Transform";
        }
        world.transforms().getWorldMatrix(entity, place);
        float[] m = place.val;   // Matrix4.getScale is another one for things that are turned
        scale.set(Vector3.len(m[0], m[1], m[2]), Vector3.len(m[4], m[5], m[6]), Vector3.len(m[8], m[9], m[10]));
        shape(area, 0f, AREA, debug);
        if (area.blend > 0f) {
            shape(area, area.blend, BEGINS, debug);
        }
        if (area.environment == null || area.environment.isBlank()) {
            return "EnvironmentArea names no environment";
        }
        if (!assets.contains(area.environment) || !"environment".equals(assets.type(area.environment))) {
            return "EnvironmentArea names '" + area.environment + "', which is no environment";
        }
        return area.halfSize.x * area.halfSize.y * area.halfSize.z == 0f || place.det() == 0f
                ? "EnvironmentArea is flat" : null;
    }

    /** {@code more} is in metres, whatever the entity's scale is. */
    private void shape(EnvironmentArea area, float more, Color color, DebugOverlay debug) {
        float x = area.halfSize.x + more / Math.max(1e-4f, scale.x);
        float y = area.halfSize.y + more / Math.max(1e-4f, scale.y);
        float z = area.halfSize.z + more / Math.max(1e-4f, scale.z);
        for (int axis = 0; axis < 3; axis++) {
            if (area.ball) {
                for (int i = 0; i < STEPS; i++) {
                    ring(a, axis, i * 360f / STEPS, x, y, z);
                    ring(b, axis, (i + 1) * 360f / STEPS, x, y, z);
                    debug.line(a.x, a.y, a.z, b.x, b.y, b.z, color);
                }
                continue;
            }
            for (int i = 0; i < 4; i++) {
                float u = (i & 1) * 2f - 1f;
                float v = (i >> 1) * 2f - 1f;
                corner(a, axis, -1f, u, v, x, y, z);
                corner(b, axis, 1f, u, v, x, y, z);
                debug.line(a.x, a.y, a.z, b.x, b.y, b.z, color);
            }
        }
    }

    private void ring(Vector3 out, int axis, float degrees, float x, float y, float z) {
        corner(out, axis, 0f, MathUtils.cosDeg(degrees), MathUtils.sinDeg(degrees), x, y, z);
    }

    private void corner(Vector3 out, int axis, float along, float u, float v, float x, float y, float z) {
        out.set((axis == 0 ? along : u) * x, (axis == 1 ? along : axis == 0 ? u : v) * y,
                (axis == 2 ? along : v) * z).mul(place);
    }
}
