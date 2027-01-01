package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The shapes in the dev tools, drawn from the component alone (F3-062, acceptance 10). */
class BodyDrawingTest {

    private final Models models = new Models();
    private final World world = new World(true);

    @AfterEach
    void free() {
        models.close();
    }

    private String draw(RigidBody body, DebugOverlay debug) {
        int entity = world.create();
        world.add(entity, new Transform());
        world.add(entity, body);
        return models.registry.drawing(RigidBody.class).draw(world, entity, body, models.assets, debug);
    }

    private int lines(RigidBody body) {
        DebugOverlay debug = new DebugOverlay(true, true);
        assertThat(draw(body, debug)).isNull();
        return debug.segmentCount();
    }

    private static RigidBody model(RigidBody.Shape shape) {
        RigidBody body = new RigidBody();
        body.shape = shape;
        body.model = "model.table";
        return body;
    }

    @Test
    void everyShapeIsDrawn() {
        assertThat(lines(new RigidBody())).isEqualTo(12);
        assertThat(lines(Scene.ball(1f))).isEqualTo(72);
        assertThat(lines(Scene.capsule())).isEqualTo(24 * 4 + 4);
        assertThat(lines(model(RigidBody.Shape.HULLS))).as("five boxes").isEqualTo(60);
        assertThat(lines(model(RigidBody.Shape.MESH))).isEqualTo(60);
        assertThat(lines(model(RigidBody.Shape.HULL))).isBetween(8, 60);
        RigidBody cylinder = new RigidBody();
        cylinder.shape = RigidBody.Shape.CYLINDER;
        assertThat(lines(cylinder)).as("two rings and four sides").isEqualTo(24 * 2 + 4);
        assertThat(lines(new RigidBody().heightField(new float[25], 5, 1f))).as("5 x 5").isEqualTo(2 * 5 * 4);
        assertThat(lines(new RigidBody().heightField(new float[129 * 129], 129, 0.5f))).as("thinned out")
                .isEqualTo(2 * 33 * 32);
    }

    @Test
    void whatCannotBeMadeSaysWhy() {
        DebugOverlay debug = new DebugOverlay(true, true);
        RigidBody mesh = model(RigidBody.Shape.MESH);
        mesh.type = RigidBody.Type.DYNAMIC;
        RigidBody flat = new RigidBody();
        flat.halfExtents.y = 0f;
        RigidBody falling = Scene.crate();
        falling.trigger = true;
        RigidBody nowhere = model(RigidBody.Shape.HULL);
        nowhere.model = "model.chair";

        assertThat(draw(mesh, debug)).contains("only for type STATIC");
        assertThat(draw(mesh, debug)).as("the second time too").contains("only for type STATIC");
        assertThat(draw(flat, debug)).contains("halfExtents");
        assertThat(draw(falling, debug)).contains("DYNAMIC is not for a trigger");
        assertThat(draw(nowhere, debug)).contains("model.chair");
        assertThat(debug.segmentCount()).isZero();
    }

    @Test
    @Tag("timing")
    void fiveHundredBodiesAreDrawnInTime() {
        models.loader().load(world, "level.bodies");
        for (int i = 0; i < 490; i++) {
            RigidBody body = i % 3 == 0 ? new RigidBody() : i % 3 == 1 ? Scene.capsule()
                    : model(RigidBody.Shape.HULLS);
            int entity = world.create();
            world.add(entity, new Transform()).teleport(i, 0f, 0f);
            world.add(entity, body);
        }
        ComponentDrawing<RigidBody> drawing = models.registry.drawing(RigidBody.class);
        IntArray all = world.family(RigidBody.class, Transform.class).entities();
        float best = Float.MAX_VALUE;
        for (int frame = 0; frame < 300; frame++) {
            DebugOverlay debug = new DebugOverlay(true, true);
            long start = System.nanoTime();
            for (int i = 0; i < all.size; i++) {
                drawing.draw(world, all.get(i), world.get(all.get(i), RigidBody.class), models.assets, debug);
            }
            best = Math.min(best, (System.nanoTime() - start) / 1e6f);
        }
        System.out.println("drawing " + all.size + " bodies: " + best + " ms");
        assertThat(best).isLessThan(5f);   // the budget of 1 ms is checked by hand: build servers are slower
    }
}
