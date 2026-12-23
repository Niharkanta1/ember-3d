package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;

/** How an entity and its children look, without anything else they are. */
final class Looks {

    final Array<Model> models = new Array<>();
    final Array<Matrix4> places = new Array<>();

    /** Keeps the look of an entity as it is now. */
    void take(World world, int e) {
        models.clear();
        places.clear();
        add(world, e, new IntArray());
    }

    private void add(World world, int e, IntArray scratch) {
        Model m = world.get(e, Model.class);
        if (m != null && m.asset != null) {
            Model copy = new Model(m.asset);
            copy.material = m.material;
            copy.instanced = m.instanced;
            copy.tint.set(m.tint);
            copy.node = m.node;
            models.add(copy);
            places.add(world.transforms().getWorldMatrix(e, new Matrix4()));
        }
        int from = scratch.size;
        world.transforms().getChildren(e, scratch);
        while (scratch.size > from) {
            add(world, scratch.pop(), scratch);
        }
    }

    /** Makes an entity for each model. */
    void show(World world, IntArray out) {
        for (int i = 0; i < models.size; i++) {
            int e = world.create();
            Transform t = world.add(e, new Transform());
            places.get(i).getTranslation(t.position);
            places.get(i).getRotation(t.rotation, true);
            places.get(i).getScale(t.scale);
            t.settle();
            world.add(e, models.get(i));
            out.add(e);
        }
    }
}
