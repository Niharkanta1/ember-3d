package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The open document and moving its objects with undo (F3-055, worked example). */
class TransformEditTest {

    private final World world = new World(true);
    private final EditDocument document = new EditDocument(world, "room.test");
    private final EditHistory history = new EditHistory(200);

    private int thing(String name) {
        int entity = world.create();
        Transform t = new Transform();
        t.teleport(-4f, 0.5f, 4f);
        t.setRotation(37f, 11f, -5f);
        t.scale.set(1f, 2f, 0.3f);
        world.add(entity, t);
        world.setName(entity, name);
        return entity;
    }

    @Test
    void undoPutsExactlyTheFirstValuesBack() {
        int barrel = document.add(thing("barrel-1"));
        Transform t = document.transform(barrel);
        Pose first = Pose.of(t);
        t.position.x += 0.5f;
        Pose moved = Pose.of(t);
        first.applyTo(t);

        history.run(new TransformEdit(document, barrel, first, moved));
        assertThat(t.position.x).isEqualTo(-3.5f);
        assertThat(history.undoLabel()).isEqualTo("Move barrel-1");

        history.undo();
        assertThat(Pose.of(t)).isEqualTo(first);
        history.redo();
        assertThat(Pose.of(t)).isEqualTo(moved);
        assertThat(history.changesSinceOpen()).isEqualTo(1);
    }

    @Test
    void labelsSayWhatChanged() {
        int object = document.add(thing("crate"));
        Pose from = Pose.of(document.transform(object));
        Transform t = document.transform(object);
        t.setRotation(0f, 0f, 0f);
        assertThat(new TransformEdit(document, object, from, Pose.of(t)).label()).isEqualTo("Rotate crate");
        t.position.y = 3f;
        assertThat(new TransformEdit(document, object, from, Pose.of(t)).label()).isEqualTo("Change crate");
        from.applyTo(t);
        t.scale.x = 9f;
        assertThat(new TransformEdit(document, object, from, Pose.of(t)).label()).isEqualTo("Scale crate");
    }

    @Test
    void theDocumentKnowsItsObjectsOnly() {
        int entity = thing("a");
        int other = thing("b");
        int object = document.add(entity);

        assertThat(document.object(entity)).isEqualTo(object);
        assertThat(document.object(other)).isEqualTo(-1);
        assertThat(document.object(World.NONE)).isEqualTo(-1);
        assertThat(document.entity(object)).isEqualTo(entity);
        assertThat(document.entity(7)).isEqualTo(World.NONE);

        world.destroy(entity);
        assertThat(document.entity(object)).isEqualTo(World.NONE);
        assertThat(document.transform(object)).isNull();
        new TransformEdit(document, object, null, null).apply();   // nothing to change: no failure
    }

    @Test
    void closingDestroysItsObjectsOnly() {
        document.add(thing("a"));
        int other = thing("b");
        document.close();
        assertThat(world.entityCount()).isEqualTo(1);
        assertThat(world.isAlive(other)).isTrue();
    }
}
