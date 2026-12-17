package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.camera.CameraZone;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws a {@link CameraZone} as its box in the dev tools and the editor (F3-066). */
final class CameraZoneDrawing implements ComponentDrawing<CameraZone> {

    private static final Color ZONE = new Color(0.75f, 0.55f, 1f, 1f);

    private final Matrix4 box = new Matrix4();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    @Override
    public String draw(World world, int entity, CameraZone zone, Assets assets, DebugOverlay debug) {
        if (world.get(entity, Transform.class) == null) {
            return "CameraZone needs a Transform";
        }
        world.transforms().getWorldMatrix(entity, box);
        for (int axis = 0; axis < 3; axis++) {
            for (int i = 0; i < 4; i++) {
                float u = (i & 1) - 0.5f;
                float v = (i >> 1) - 0.5f;
                corner(a, axis, -0.5f, u, v);
                corner(b, axis, 0.5f, u, v);
                debug.line(a.x, a.y, a.z, b.x, b.y, b.z, ZONE);
            }
        }
        return box.det() == 0f ? "CameraZone is flat: its box is the entity's scale" : null;
    }

    private void corner(Vector3 out, int axis, float along, float u, float v) {
        out.set(axis == 0 ? along : u, axis == 1 ? along : axis == 0 ? u : v, axis == 2 ? along : v).mul(box);
    }
}
