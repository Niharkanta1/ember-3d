package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.render.FogVolume;

/** Draws a {@link FogVolume} in the dev tools and the editor (F3-166): its box or ball. */
final class FogVolumeDrawing implements ComponentDrawing<FogVolume> {

    private static final Color SHAPE = new Color(0.75f, 0.85f, 0.95f, 1f);
    private static final int PARTS = 32;

    private final Matrix4 place = new Matrix4();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    @Override
    public String draw(World world, int entity, FogVolume fog, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "FogVolume needs a Transform";
        }
        world.transforms().getWorldMatrix(entity, place);
        float x = fog.size.x * 0.5f;
        float y = fog.size.y * 0.5f;
        float z = fog.size.z * 0.5f;
        for (int axis = 0; axis < 3; axis++) {
            if (fog.round) {
                for (int i = 0; i < PARTS; i++) {
                    around(a, axis, i, x, y, z);
                    around(b, axis, i + 1, x, y, z);
                    debug.line(a.x, a.y, a.z, b.x, b.y, b.z, SHAPE);
                }
                continue;
            }
            for (int i = 0; i < 4; i++) {
                float u = (i & 1) * 2f - 1f;
                float v = (i >> 1) * 2f - 1f;
                corner(a, axis, -1f, u, v, x, y, z);
                corner(b, axis, 1f, u, v, x, y, z);
                debug.line(a.x, a.y, a.z, b.x, b.y, b.z, SHAPE);
            }
        }
        if (!(fog.thickness >= 0f) || !(fog.edge >= 0f)) {
            return "FogVolume: thickness and edge must be 0 or more";
        }
        return x * y * z == 0f || place.det() == 0f ? "FogVolume is flat" : null;
    }

    private void around(Vector3 out, int axis, int part, float x, float y, float z) {
        float u = MathUtils.cos(part * MathUtils.PI2 / PARTS);
        float v = MathUtils.sin(part * MathUtils.PI2 / PARTS);
        corner(out, axis, 0f, u, v, x, y, z);
    }

    private void corner(Vector3 out, int axis, float along, float u, float v, float x, float y, float z) {
        out.set((axis == 0 ? along : u) * x, (axis == 1 ? along : axis == 0 ? u : v) * y,
                (axis == 2 ? along : v) * z).mul(place);
    }
}
