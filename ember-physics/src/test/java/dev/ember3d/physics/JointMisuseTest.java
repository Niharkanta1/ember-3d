package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.ecs.Transform;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Mistakes with joints and movers are named once, and the body stays (F3-063, acceptance 10). */
class JointMisuseTest {

    /** The one message for a crate called "thing" beside a static "post", a "zone" and an "empty". */
    private static String rejected(BiConsumer<Scene, Integer> setup, boolean keepsBody) {
        try (Scene scene = Scene.withEvents(); LogCapture log = LogCapture.start()) {
            int post = scene.add(Scene.box(RigidBody.Type.STATIC, 0.1f, 1f, 0.1f), 3f, 0f, 0f);
            scene.world.setName(post, "post");
            RigidBody trigger = new RigidBody();
            trigger.trigger = true;
            scene.world.setName(scene.add(trigger, 6f, 0f, 0f), "zone");
            int empty = scene.world.create();
            scene.world.add(empty, new Transform());
            scene.world.setName(empty, "empty");
            int thing = scene.add(Scene.crate(), 0f, 0f, 0f);
            scene.world.setName(thing, "thing");
            setup.accept(scene, thing);
            scene.steps(5);
            assertThat(log.messages()).hasSize(1);
            assertThat(log.messages().get(0)).contains("(thing)");
            assertThat(scene.physics.hasBody(thing)).isEqualTo(keepsBody);
            return log.messages().get(0);
        }
    }

    private static String joint(Consumer<Joint> change) {
        return rejected((scene, thing) -> change.accept(scene.world.add(thing, new Joint())), true);
    }

    private static String mover(Consumer<PathMover> change) {
        return rejected((scene, thing) -> {
            scene.world.add(thing, Scene.box(RigidBody.Type.KINEMATIC, 1f, 0.1f, 1f));
            change.accept(scene.world.add(thing, new PathMover()));
        }, true);
    }

    @Test
    void wrongJointsAreNamed() {
        assertThat(joint(j -> j.to = "pots")).contains("Joint.to \"pots\" is not in the world");
        assertThat(joint(j -> j.to = "empty")).contains("\"empty\" has no physics body").contains("no RigidBody");
        assertThat(joint(j -> j.to = "zone")).contains("\"zone\" has no physics body").contains("trigger");
        assertThat(joint(j -> j.to = "thing")).contains("to itself");
        assertThat(joint(j -> j.body = "post")).contains("use only one of them");
        assertThat(joint(j -> j.type = null)).contains("Joint.type");
        assertThat(joint(j -> j.axis.setZero())).contains("Joint.axis");
        assertThat(joint(j -> j.anchor.x = Float.NaN)).contains("not finite");
        assertThat(joint(j -> j.friction = -1f)).contains("Joint.friction is -1.0");
        assertThat(joint(j -> j.spring = -1f)).contains("Joint.spring is -1.0");
        assertThat(joint(j -> j.max = 200f)).contains("-180 to 180");
        assertThat(joint(j -> j.min = 10f)).contains("min must be 0 or less");
        assertThat(joint(j -> {
            j.type = Joint.Type.SLIDER;
            j.max = -0.5f;
        })).contains("max 0 or more");
        assertThat(joint(j -> {
            j.type = Joint.Type.DISTANCE;
            j.min = 3f;
            j.max = 2f;
        })).contains("max not below min");
        assertThat(joint(j -> j.type = Joint.Type.DISTANCE)).contains("same place");
    }

    @Test
    void aJointNeedsSomethingToHoldThatCanMove() {
        assertThat(rejected((scene, thing) -> {
            scene.world.get(thing, RigidBody.class).type = RigidBody.Type.STATIC;
            scene.world.add(thing, new Joint()).to = "post";
        }, true)).contains("neither of the two bodies is DYNAMIC");
        assertThat(rejected((scene, thing) -> {
            scene.world.get(thing, RigidBody.class).type = RigidBody.Type.KINEMATIC;
            scene.world.add(thing, new Joint());
        }, true)).contains("not DYNAMIC");
        assertThat(rejected((scene, thing) -> {
            scene.world.remove(thing, RigidBody.class);
            scene.world.add(thing, new Joint());
        }, false)).contains("Joint.body names none");
        assertThat(rejected((scene, thing) -> {
            scene.world.remove(thing, RigidBody.class);
            scene.world.add(thing, new Joint()).body = "nobody";
        }, false)).contains("Joint.body \"nobody\" is not in");
    }

    @Test
    void wrongMoversAreNamed() {
        assertThat(mover(m -> { })).contains("no by, no path and no spin");
        assertThat(mover(m -> m.path = "way")).contains("no PathPoint with path \"way\"");
        assertThat(mover(m -> {
            m.by.x = 1f;
            m.speed = 0f;
        })).contains("PathMover.speed is 0.0");
        assertThat(mover(m -> {
            m.by.x = 1f;
            m.acceleration = -1f;
        })).contains("acceleration -1.0");
        assertThat(mover(m -> m.by.x = Float.NaN)).contains("not finite");
        assertThat(mover(m -> m.mode = null)).contains("PathMover.mode");
        assertThat(rejected((scene, thing) -> scene.world.add(thing, new PathMover()).by.x = 1f, true))
                .contains("KINEMATIC, not DYNAMIC");
        assertThat(rejected((scene, thing) -> {
            scene.world.remove(thing, RigidBody.class);
            scene.world.add(thing, new PathMover()).by.x = 1f;
        }, false)).contains("has no RigidBody");
        assertThat(rejected((scene, thing) -> {
            scene.world.add(thing, Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f));
            scene.world.add(thing, new PathMover()).path = "way";
            for (String name : new String[] {"one", "two"}) {
                int point = scene.world.create();
                scene.world.add(point, new Transform());
                scene.world.add(point, new PathPoint()).path = "way";
                scene.world.setName(point, name);
            }
        }, true)).contains("order 0").contains("(one)").contains("(two)");
    }

    @Test
    void askingForAJointThatIsNotThereSaysWhy() {
        try (Scene scene = new Scene(); LogCapture log = LogCapture.start()) {
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            assertThatThrownBy(() -> scene.physics.getJointPosition(crate))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("has no Joint");
            scene.world.add(crate, new Joint()).to = "pots";
            assertThatThrownBy(() -> scene.physics.getJointPosition(crate)).hasMessageContaining("\"pots\"");
            scene.world.get(crate, Joint.class).to = null;
            scene.physics.refresh(crate);
            assertThat(scene.physics.getJointPosition(crate)).as("at once").isZero();
            scene.steps(1);
            assertThat(log.messages()).hasSize(1);
        }
    }
}
