package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Mistakes give a message and never end the program (F3-060, acceptance 9 and 10). */
class MisuseTest {

    /** The message logged for a crate changed by {@code change}, after checking that it was logged once. */
    private static String rejected(Consumer<RigidBody> change) {
        try (Scene scene = new Scene(); LogCapture log = LogCapture.start()) {
            RigidBody body = Scene.crate();
            change.accept(body);
            int entity = scene.add(body, 0f, 0f, 0f);
            scene.world.setName(entity, "thing");
            scene.steps(5);
            assertThat(scene.physics.hasBody(entity)).isFalse();
            assertThat(scene.physics.bodyCount()).isZero();
            assertThat(log.messages()).hasSize(1);
            String message = log.messages().get(0);
            assertThat(message).contains("(thing) gets no physics body: ");
            String reason = message.substring(message.indexOf("body: ") + 6);
            assertThatThrownBy(() -> scene.physics.addImpulse(entity, 1f, 0f, 0f))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(reason);
            return reason;
        }
    }

    @Test
    void wrongFieldsAreNamed() {
        assertThat(rejected(b -> b.type = null)).contains("RigidBody.type");
        assertThat(rejected(b -> b.shape = null)).contains("RigidBody.shape");
        assertThat(rejected(b -> b.layer = 32)).contains("RigidBody.layer is 32");
        assertThat(rejected(b -> b.halfExtents.y = 0f)).contains("halfExtents");
        assertThat(rejected(b -> b.halfExtents.y = Float.NaN)).contains("halfExtents");
        assertThat(rejected(b -> b.density = 0f)).contains("density");
        assertThat(rejected(b -> b.startVelocity.x = Float.POSITIVE_INFINITY)).contains("startVelocity");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.SPHERE;
            b.radius = -1f;
        })).contains("RigidBody.radius is -1.0");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.CAPSULE;
            b.height = 0f;
        })).contains("RigidBody.height");
    }

    @Test
    void wrongHullsAndMeshesAreNamed() {
        assertThat(rejected(b -> b.shape = RigidBody.Shape.HULL)).contains("needs a model or vertices");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.HULL;
            b.model = "model.barrel";
        })).contains("model.barrel").contains("no assets");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.HULL;
            b.vertices = new float[] {0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f};
        })).contains("3 points").contains("at least 4");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.HULL;   // flat
            b.vertices = new float[] {0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f};
        })).containsAnyOf("volume", "cannot be made");
        assertThat(rejected(b -> {
            b.shape = RigidBody.Shape.HULL;   // all in one point
            b.vertices = new float[12];
        })).containsAnyOf("volume", "cannot be made");
        assertThat(rejected(b -> {
            RigidBody ground = Scene.ground(true);
            b.shape = RigidBody.Shape.MESH;
            b.vertices = ground.vertices;
            b.indices = ground.indices;
        })).contains("MESH is only for type STATIC");
        assertThat(rejected(b -> {
            b.type = RigidBody.Type.STATIC;
            b.shape = RigidBody.Shape.MESH;
            b.vertices = new float[9];
            b.indices = new int[] {0, 1, 3};
        })).contains("RigidBody.indices has 3 at 2");
        assertThat(rejected(b -> {
            b.type = RigidBody.Type.STATIC;
            b.shape = RigidBody.Shape.MESH;   // a triangle without area
            b.vertices = new float[9];
        })).isNotEmpty();
    }

    @Test
    void callsWithoutABodySayWhy() {
        try (Scene scene = new Scene()) {
            int empty = scene.world.create();
            assertThatThrownBy(() -> scene.physics.setVelocity(empty, 0f, 0f, 0f))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("setVelocity()").hasMessageContaining("startVelocity");
            scene.world.add(empty, Scene.crate());
            assertThatThrownBy(() -> scene.physics.getMass(empty)).hasMessageContaining("no Transform");
            scene.world.destroy(empty);
            assertThatThrownBy(() -> scene.physics.getVelocity(empty, new Vector3()))
                    .hasMessageContaining("does not exist");
            scene.physics.refresh(empty);
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            assertThatThrownBy(() -> scene.physics.addImpulse(crate, Float.NaN, 0f, 0f))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not finite");
        }
    }

    @Test
    void aBrokenTransformLeavesTheBodyWhereItIs() {
        try (Scene scene = new Scene(); LogCapture log = LogCapture.start()) {
            int crate = scene.add(Scene.crate(), 0f, 5f, 0f);
            int lift = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f), 5f, 0f, 0f);
            scene.steps(2);
            Transform t = scene.at(crate);
            t.position.x = Float.NaN;
            scene.at(lift).rotation.w = Float.NaN;
            scene.steps(10);
            assertThat(t.position.x).as("written back from the body").isZero();
            assertThat(log.messages()).hasSize(2).allMatch(m -> m.contains("not finite"));
        }
    }

    @Test
    void bodiesBeyondTheLimitsAreRefused() {
        PhysicsConfig config = new PhysicsConfig();
        config.maxBodies = 12;
        config.maxMovingBodies = 10;
        try (Scene scene = new Scene(config); LogCapture log = LogCapture.start()) {
            for (int i = 0; i < 11; i++) {
                scene.add(Scene.crate(), i * 2f, 0f, 0f);
            }
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).isEqualTo(10);
            assertThat(log.messages()).singleElement().asString().contains("maxMovingBodies");
            scene.floor();
            scene.floor();
            scene.floor();
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).isEqualTo(12);
            assertThat(log.messages()).hasSize(2).last().asString().contains("maxBodies");
        }
        config.maxMovingBodies = 0;
        assertThatThrownBy(() -> new Scene(config)).hasMessageContaining("maxMovingBodies");
    }

    @Test
    void asManyBodiesAsAllowedPressedIntoEachOtherDoNotEndTheProgram() {
        for (int limit : new int[] {16, 512, 2000}) {
            PhysicsConfig config = new PhysicsConfig();
            config.maxMovingBodies = limit;
            try (Scene scene = new Scene(config)) {
                scene.floor();
                int side = (int) Math.ceil(Math.cbrt(limit));
                for (int i = 0; i < limit; i++) {
                    scene.add(Scene.crate(), (i % side) * 0.4f, 0.3f + (i / side % side) * 0.4f,
                            (i / side / side) * 0.4f);
                }
                scene.seconds(limit > 1000 ? 1f : 3f);
                assertThat(scene.physics.bodyCount()).isEqualTo(limit + 1);
            }
        }
    }

    @Test
    void hullsPressedIntoEachOtherAndIntoAMeshDoNotEndTheProgramEither() {
        try (Scene scene = new Scene()) {
            scene.add(Scene.ground(false), 0f, 0f, 0f);
            for (int i = 0; i < 512; i++) {
                scene.add(Scene.hull(), (i % 16) * 0.25f, 0.1f + (i / 256) * 0.2f, (i / 16 % 16) * 0.25f);
            }
            assertThat(scene.seconds(3f).physics.bodyCount()).isEqualTo(513);
        }
    }
}
