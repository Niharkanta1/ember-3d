package dev.ember3d.scene3d;

import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.shapes.LevelShape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The shapes of one loaded level (F3-170) and their models; equal ones share theirs. */
final class ShapeModels {

    /** Lets the models go when the world is cleared without unloading its levels. */
    static final class Owner extends EntitySystem {

        /** On no entity. */
        static final class Mark {
        }

        private final List<ShapeModels> all = new ArrayList<>();

        Owner(World world) {
            super(Phase.UPDATE, world.family(Mark.class));
            enabled = false;
        }

        @Override
        protected void process(int entity, float delta) {
        }

        @Override
        protected void removed() {
            for (ShapeModels each : List.copyOf(all)) {
                each.release();
            }
        }
    }

    private final Assets assets;
    private final String level;
    private final Owner owner;
    private final Map<LevelShape, String> models = new HashMap<>();
    private final IntMap<LevelShape> shapes = new IntMap<>();
    private final IntSet air = new IntSet();
    private int next;

    ShapeModels(Assets assets, World world, String level) {
        this.assets = assets;
        this.level = level;
        Owner there = world.system(Owner.class);
        if (there == null) {
            there = new Owner(world);
            world.addSystem(there);
        }
        owner = there;
        owner.all.add(this);
    }

    /** The ID of the shape's model, made at the first call. */
    String model(LevelShape shape) {
        String id = models.get(shape);
        if (id == null) {
            do {
                id = "shapes/" + level + "/" + next++;
            } while (assets.contains(id));
            shape.createModel(assets, id);
            models.put(shape, id);
        }
        return id;
    }

    void add(int entity, LevelShape shape, boolean isAir) {
        shapes.put(entity, shape);
        if (isAir) {
            air.add(entity);
        }
    }

    /** How many shapes have a greybox material; dev builds tell it. */
    int greyboxes() {
        int out = 0;
        for (LevelShape shape : shapes.values()) {
            out += shape.materials().stream().anyMatch(LevelShape.GREYBOX::contains) ? 1 : 0;
        }
        return out;
    }

    LevelShape shape(int entity) {
        return shapes.get(entity);
    }

    boolean isAir(int entity) {
        return air.contains(entity);
    }

    void release() {
        for (String id : models.values()) {
            if (assets.contains(id)) {   // else the assets are gone already
                assets.unload(id);
            }
        }
        models.clear();
        shapes.clear();
        air.clear();
        owner.all.remove(this);
    }
}
