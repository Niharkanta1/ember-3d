package dev.ember3d.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Draws the box of a {@link Water} in the dev tools and the editor (F3-082), with a cross on its surface. */
final class WaterDrawing implements ComponentDrawing<Water> {

    static final Color WATER = new Color(0.3f, 0.6f, 1f, 1f);

    private final Vector3 at = new Vector3();
    private final Vector3 scale = new Vector3();
    private final Vector3 least = new Vector3();
    private final Vector3 most = new Vector3();
    private final BoundingBox box = new BoundingBox();

    @Override
    public String draw(World world, int entity, Water water, Assets assets, DebugOverlay debug) {
        Transform transform = world.get(entity, Transform.class);
        if (transform == null) {
            return "Water needs a Transform";
        }
        if (world.has(entity, RigidBody.class)) {
            return "Water and RigidBody do not go together; put them on two entities";
        }
        Vector3 half = water.halfExtents;
        if (!(half.x > 0f && half.y > 0f && half.z > 0f) || !Physics.finite(half)) {
            return "Water.halfExtents must each be above 0";
        }
        world.transforms().getWorldPosition(entity, at);
        Physics.worldScale(world, transform, scale);
        scale.set(Math.abs(scale.x), Math.abs(scale.y), Math.abs(scale.z)).scl(half);
        box.set(least.set(at).sub(scale), most.set(at).add(scale));
        debug.box(box, WATER);
        debug.line(least.x, most.y, least.z, most.x, most.y, most.z, WATER);
        debug.line(least.x, most.y, most.z, most.x, most.y, least.z, WATER);
        return null;
    }
}
