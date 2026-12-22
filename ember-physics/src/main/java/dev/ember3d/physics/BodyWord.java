package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.List;
import java.util.Locale;

/** The property {@code body} of level nodes and map objects: a static {@link RigidBody} that fits the mesh (F3-062). */
final class BodyWord implements LevelWord {

    private static final List<String> VALUES = List.of("box", "sphere", "capsule", "hull", "hulls", "mesh");
    /** Half the thickness in metres of a box around something flat, such as a floor of one quad. */
    private static final float THIN = 0.005f;

    @Override
    public String key() {
        return "body";
    }

    @Override
    public List<String> values() {
        return VALUES;
    }

    @Override
    public String apply(World world, int entity, MeshRef mesh, String value) {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.valueOf(value.toUpperCase(Locale.ROOT));
        if (body.shape.ordinal() >= RigidBody.Shape.HULL.ordinal()) {
            if (mesh.model() == null) {
                return "body \"" + value + "\" needs a mesh; without one use \"box\", \"sphere\" or \"capsule\"";
            }
            if (mesh.node() != null && body.shape == RigidBody.Shape.HULLS) {
                body.shape = RigidBody.Shape.HULL;   // one node is one part
            }
            body.model = mesh.model();
            body.node = mesh.node();
        } else {
            fit(body, mesh.bounds(), world.get(entity, Transform.class).scale);
        }
        world.add(entity, body);
        return null;
    }

    @Override
    public void applySolid(World world, int entity, SolidParts parts) {
        world.remove(entity, RigidBody.class);
        if (parts == null || parts.isEmpty()) {
            return;
        }
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.BOXES;
        body.boxes = parts.boxes();
        body.vertices = parts.vertices();
        body.indices = parts.indices();
        world.add(entity, body);
    }

    @Override
    public void applyTrunk(World world, int entity, float radius, float height) {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.CYLINDER;
        body.radius = radius;
        body.height = height;
        body.offset.set(0f, height / 2f, 0f);
        world.add(entity, body);
    }

    @Override
    public void applyHeights(World world, int entity, float[] heights, int side, float spacing) {
        world.remove(entity, RigidBody.class);
        for (float height : heights) {
            if (!Float.isNaN(height)) {
                world.add(entity, new RigidBody().heightField(heights, side, spacing));
                return;
            }
        }
    }

    @Override
    public void applyWater(World world, int entity, Vector3 halfExtents, boolean[] cells, int across, float deep) {
        Water water = new Water();
        water.halfExtents.set(halfExtents);
        water.deep = deep;
        water.cells = cells;
        water.across = across;
        world.remove(entity, Water.class);
        world.add(entity, water);
    }

    /** The sizes before the entity's scale, so that with it the shape is as large as the scaled bounds. */
    private static void fit(RigidBody body, BoundingBox bounds, Vector3 scale) {
        float hx = 0.5f;
        float hy = 0.5f;
        float hz = 0.5f;
        if (bounds != null && bounds.isValid()) {
            hx = bounds.getWidth() / 2f;
            hy = bounds.getHeight() / 2f;
            hz = bounds.getDepth() / 2f;
            bounds.getCenter(body.offset);
        }
        float sx = Math.abs(scale.x);
        float sy = Math.abs(scale.y);
        float sz = Math.abs(scale.z);
        switch (body.shape) {
            case BOX -> body.halfExtents.set(Math.max(hx, THIN / sx), Math.max(hy, THIN / sy), Math.max(hz, THIN / sz));
            case SPHERE -> body.radius =
                    Math.max(hx * sx, Math.max(hy * sy, hz * sz)) / Math.max(sx, Math.max(sy, sz));
            default -> {
                body.radius = Math.max(hx * sx, hz * sz) / Math.max(sx, sz);
                body.height = 2f * hy;
            }
        }
    }
}
