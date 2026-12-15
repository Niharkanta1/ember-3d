package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * What is open in the editor (F3-055): the asset and its objects. An object has a number that never changes, so undo
 * keeps working when its entity is made again (deleting and placing, F3-058).
 */
final class EditDocument {

    private final World world;
    private final String asset;
    /** The entity of each object number. */
    private final IntArray entities = new IntArray();

    EditDocument(World world, String asset) {
        this.world = Objects.requireNonNull(world, "world");
        this.asset = Objects.requireNonNull(asset, "asset");
    }

    /** The asset ID this was opened from. */
    String asset() {
        return asset;
    }

    /** Adds an entity as an object and returns its number. */
    int add(int entity) {
        entities.add(entity);
        return entities.size - 1;
    }

    /** Another entity stands for the object from now on (the prefab's preview was spawned again, F3-056). */
    void replace(int object, int entity) {
        entities.set(object, entity);
    }

    int size() {
        return entities.size;
    }

    /** The object's entity, or {@link World#NONE} when it does not exist now. */
    int entity(int object) {
        int entity = object < 0 || object >= entities.size ? World.NONE : entities.get(object);
        return world.isAlive(entity) ? entity : World.NONE;
    }

    /** The entity's object number, or -1 when it is not an object. */
    int object(int entity) {
        return entity == World.NONE ? -1 : entities.indexOf(entity);
    }

    /** The object's transform, or null when it does not exist now. */
    Transform transform(int object) {
        int entity = entity(object);
        return entity == World.NONE ? null : world.get(entity, Transform.class);
    }

    /** The object's name for messages. */
    String name(int object) {
        String name = world.name(entity(object));
        return name == null ? "object " + object : name;
    }

    /** Destroys every object's entity. */
    void close() {
        for (int i = 0; i < entities.size; i++) {
            world.destroy(entities.get(i));
        }
        entities.clear();
    }
}
