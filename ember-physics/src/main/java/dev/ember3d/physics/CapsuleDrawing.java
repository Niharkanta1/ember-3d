package dev.ember3d.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws the capsule of a character in the dev tools and the editor (F3-064): upright, with a line to its front. */
final class CapsuleDrawing implements ComponentDrawing<CapsuleBody> {

    static final Color CAPSULE = new Color(1f, 0.55f, 0.25f, 1f);
    private static final int ROUND = 24;

    private final Vector3 at = new Vector3();
    private final Vector3 scale = new Vector3();
    private final Vector3 front = new Vector3();
    private DebugOverlay debug;

    @Override
    public String draw(World world, int entity, CapsuleBody body, Assets assets, DebugOverlay debug) {
        Transform transform = world.get(entity, Transform.class);
        if (transform == null) {
            return "CapsuleBody needs a Transform";
        }
        if (world.has(entity, RigidBody.class)) {
            return "CapsuleBody and RigidBody do not go together; remove one";
        }
        this.debug = debug;
        world.transforms().getWorldPosition(entity, at);
        Physics.worldScale(world, transform, scale);
        float radius = body.radius * Math.max(Math.abs(scale.x), Math.abs(scale.z));
        float height = body.height * Math.abs(scale.y);
        if (!(radius > 0f) || !(height >= 2f * radius)) {
            return "CapsuleBody.height must be at least twice the radius, and the radius above 0";
        }
        float low = radius;
        float high = height - radius;
        for (int i = 0; i < ROUND; i++) {
            float c = radius * MathUtils.cosDeg(i * 360f / ROUND);
            float s = radius * MathUtils.sinDeg(i * 360f / ROUND);
            float d = radius * MathUtils.cosDeg((i + 1) * 360f / ROUND);
            float t = radius * MathUtils.sinDeg((i + 1) * 360f / ROUND);
            line(c, low, s, d, low, t);
            line(c, high, s, d, high, t);
            float y = i < ROUND / 2 ? high : low;
            line(c, y + s, 0f, d, y + t, 0f);
            line(0f, y + s, c, 0f, y + t, d);
        }
        for (int side = -1; side <= 1; side += 2) {
            line(side * radius, low, 0f, side * radius, high, 0f);
            line(0f, low, side * radius, 0f, high, side * radius);
        }
        transform.getForward(front);
        line(front.x * radius, high, front.z * radius, front.x * 2f * radius, high, front.z * 2f * radius);
        return null;
    }

    private void line(float x1, float y1, float z1, float x2, float y2, float z2) {
        debug.line(at.x + x1, at.y + y1, at.z + z1, at.x + x2, at.y + y2, at.z + z2, CAPSULE);
    }
}
