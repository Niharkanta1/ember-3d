package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * Draws the surface of every {@link Water} (F3-082): a flat square of its size at its level, with a material of the
 * shader {@code ember.water}. A map or a game then places the component only.
 *
 * <pre>{@code world().addSystem(new WaterSurfaces(world(), context.assets(), "material.water")); }</pre>
 *
 * <p>The squares are entities of their own, named after the water, which follow it and go with it.
 */
@PublicApi
public final class WaterSurfaces extends EntitySystem {

    private static int made;

    private final Assets assets;
    private final String material;
    private final String model = "water.surface." + made++;
    private boolean modelMade;
    /** The surface of each water. */
    private final IntIntMap surfaces = new IntIntMap();
    private final IntArray gone = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 scale = new Vector3();

    /** @param material a material asset, with {@code "blend": "alpha"} and {@code "depthWrite": false} */
    public WaterSurfaces(World world, Assets assets, String material) {
        super(Phase.UPDATE, world.family(Water.class, Transform.class));
        this.assets = Objects.requireNonNull(assets, "assets");
        this.material = Objects.requireNonNull(material, "material");
    }

    @Override
    protected void process(int entity, float delta) {
        Water water = world().get(entity, Water.class);
        if (water.cells != null) {
            return;   // a terrain draws its own
        }
        int surface = surfaces.get(entity, World.NONE);
        if (surface == World.NONE || !world().isAlive(surface)) {
            surface = make(entity);
        }
        Transform t = world().get(surface, Transform.class);
        if (t == null) {
            return;   // its components are there after this frame's systems
        }
        place(entity, water, t);
    }

    private void place(int entity, Water water, Transform t) {
        world().transforms().getWorldPosition(entity, at);
        Physics.worldScale(world(), world().get(entity, Transform.class), scale);
        scale.set(Math.abs(scale.x), Math.abs(scale.y), Math.abs(scale.z)).scl(water.halfExtents);
        at.y += scale.y;
        if (!t.position.equals(at) || t.scale.x != scale.x || t.scale.z != scale.z) {
            t.teleport(at.x, at.y, at.z);
            t.scale.set(scale.x, 1f, scale.z);
        }
    }

    private int make(int entity) {
        if (!modelMade) {
            modelMade = true;
            assets.createModel(model, square());
        }
        int surface = world().create();
        place(entity, world().get(entity, Water.class), world().add(surface, new Transform()));
        Model drawn = new Model(model);
        drawn.material = material;
        world().add(surface, drawn);
        String name = world().name(entity);
        world().setName(surface, "surface of " + (name == null ? "water " + entity : name));
        surfaces.put(entity, surface);
        return surface;
    }

    /** Two metres wide, so that half extents are its scale. */
    private static MeshData square() {
        MeshData mesh = new MeshData(4, 6, false);
        for (int i = 0; i < 4; i++) {
            mesh.positions[i * 3] = i % 2 == 0 ? -1f : 1f;
            mesh.positions[i * 3 + 2] = i < 2 ? -1f : 1f;
            mesh.normals[i * 3 + 1] = 1f;
            for (int k = 0; k < 4; k++) {
                mesh.colours[i * 4 + k] = 1f;
            }
        }
        short[] order = {0, 2, 1, 1, 2, 3};
        System.arraycopy(order, 0, mesh.indices, 0, order.length);
        return mesh;
    }

    @Override
    protected void end() {
        if (surfaces.size == 0) {
            return;
        }
        gone.clear();
        for (IntIntMap.Entry e : surfaces.entries()) {
            if (!world().isAlive(e.key) || world().get(e.key, Water.class) == null) {
                gone.add(e.key);
            }
        }
        for (int i = 0; i < gone.size; i++) {
            int surface = surfaces.remove(gone.get(i), World.NONE);
            if (world().isAlive(surface)) {
                world().destroy(surface);
            }
        }
    }

    @Override
    protected void removed() {
        if (modelMade) {
            modelMade = false;
            assets.unload(model);
        }
        surfaces.clear();
    }
}
