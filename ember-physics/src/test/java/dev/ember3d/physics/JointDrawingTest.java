package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.data.ComponentDrawing;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Joints and ways in the editor, which has no physics, and in a running game (F3-063, acceptance 11). */
class JointDrawingTest {

    private static final int CROSS = 3;

    private final Models models = new Models();

    @AfterEach
    void free() {
        models.close();
    }

    @SuppressWarnings("unchecked")
    private <T> String draw(World world, int entity, Class<T> type, DebugOverlay debug) {
        return ((ComponentDrawing<T>) models.registry.drawing(type)).draw(world, entity, world.get(entity, type),
                models.assets, debug);
    }

    private <T> int lines(World world, int entity, Class<T> type) {
        DebugOverlay debug = new DebugOverlay(true, true);
        assertThat(draw(world, entity, type, debug)).isNull();
        return debug.segmentCount();
    }

    private static int thing(World world, String name, float x) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(x, 0f, 0f);
        world.setName(entity, name);
        return entity;
    }

    @Test
    void jointsAreDrawnWithoutPhysics() {
        World world = new World(true);
        int post = thing(world, "post", 2f);
        int door = thing(world, "door", 0f);
        world.add(door, Scene.crate());
        Joint joint = world.add(door, new Joint());

        assertThat(lines(world, door, Joint.class)).as("cross and axis").isEqualTo(CROSS + 1);
        joint.max = 90f;
        assertThat(lines(world, door, Joint.class)).as("an arc of 6 parts and its sides").isEqualTo(CROSS + 1 + 8);
        joint.max = 45f;
        assertThat(lines(world, door, Joint.class)).as("shows at once").isEqualTo(CROSS + 1 + 5);
        joint.type = Joint.Type.SLIDER;
        assertThat(lines(world, door, Joint.class)).isEqualTo(3 * CROSS + 1);
        joint.type = Joint.Type.DISTANCE;
        joint.to = "post";
        assertThat(lines(world, door, Joint.class)).isEqualTo(2 * CROSS + 1);
        joint.to = "nobody";
        assertThat(draw(world, door, Joint.class, new DebugOverlay(true, true))).contains("\"nobody\"");
        joint.to = null;
        joint.max = -1f;
        assertThat(draw(world, door, Joint.class, new DebugOverlay(true, true))).contains("Joint.min is");

        Joint named = world.add(post, new Joint());
        assertThat(draw(world, post, Joint.class, new DebugOverlay(true, true))).contains("names none");
        named.body = "door";
        assertThat(lines(world, post, Joint.class)).isEqualTo(CROSS + 1);
    }

    @Test
    void waysAreDrawnWithoutPhysics() {
        World world = new World(true);
        int ferry = thing(world, "ferry", 0f);
        PathMover mover = world.add(ferry, new PathMover());
        assertThat(draw(world, ferry, PathMover.class, new DebugOverlay(true, true))).contains("no by");
        mover.by.y = 2f;
        assertThat(lines(world, ferry, PathMover.class)).isEqualTo(2 * CROSS + 1);
        mover.path = "way";
        assertThat(draw(world, ferry, PathMover.class, new DebugOverlay(true, true))).contains("no PathPoint");
        for (int i = 1; i <= 2; i++) {
            PathPoint point = world.add(thing(world, "point-" + i, i * 2f), new PathPoint());
            point.path = "way";
            point.order = i;
        }
        assertThat(lines(world, ferry, PathMover.class)).isEqualTo(3 * CROSS + 2);
        mover.mode = PathMover.Mode.LOOP;
        mover.spin.y = 10f;
        assertThat(lines(world, ferry, PathMover.class)).as("the way back and the axis").isEqualTo(3 * CROSS + 4);
        assertThat(lines(world, world.findByName("point-1"), PathPoint.class)).isEqualTo(CROSS);
    }

    @Test
    void aRunningGameDrawsWhatWasMade() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            int door = JointTest.door(scene, 0f);
            int lift = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 0.1f, 1f), 5f, 0f, 0f);
            scene.world.add(lift, new PathMover()).by.y = 3f;
            int wrong = scene.add(Scene.crate(), 9f, 0f, 0f);
            scene.world.add(wrong, new Joint()).to = "nobody";
            scene.seconds(1f);
            assertThat(lines(scene.world, door, Joint.class)).isEqualTo(CROSS + 1 + 14);
            assertThat(lines(scene.world, lift, PathMover.class)).isEqualTo(2 * CROSS + 1);
            assertThat(draw(scene.world, wrong, Joint.class, new DebugOverlay(true, true))).contains("\"nobody\"");
            assertThat(log.messages()).hasSize(1);
        }
    }
}
