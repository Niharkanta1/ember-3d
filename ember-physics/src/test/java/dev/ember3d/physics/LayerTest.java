package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Layers and masks (F3-060, acceptance 4). */
class LayerTest {

    private static boolean lands(Scene scene, int layer, int mask) {
        RigidBody body = Scene.crate();
        body.layer = layer;
        body.mask = mask;
        int entity = scene.add(body, layer * 0.8f - 12f, 1f, 0f);
        return scene.seconds(1.5f).at(entity).position.y > 0f;
    }

    @Test
    void bothMasksMustAgreeAlsoForLayersFirstUsedWhilePlaying() {
        try (Scene scene = new Scene()) {
            RigidBody floor = Scene.box(RigidBody.Type.STATIC, 20f, 0.5f, 20f);
            floor.layer = 3;
            floor.mask = ~(1 << 5);
            scene.add(floor, 0f, -0.5f, 0f);
            scene.steps(10);

            assertThat(lands(scene, 0, ~0)).as("meets everything").isTrue();
            assertThat(lands(scene, 5, ~0)).as("the floor's mask leaves it out").isFalse();
            assertThat(lands(scene, 6, ~(1 << 3))).as("its own mask leaves the floor out").isFalse();
            assertThat(lands(scene, 31, 1 << 3)).as("the last layer, only the floor").isTrue();
        }
    }

    @Test
    void movingBodiesFollowTheirMasksToo() {
        try (Scene scene = new Scene()) {
            scene.floor();
            RigidBody ghost = Scene.crate();
            ghost.layer = 1;
            ghost.mask = ~(1 << 1);
            RigidBody other = Scene.crate();
            other.layer = 1;
            other.mask = ~(1 << 1);
            int a = scene.add(ghost, 0f, 0.3f, 0f);
            int b = scene.add(other, 0f, 2f, 0f);
            int c = scene.add(Scene.crate(), 0f, 4f, 0f);
            scene.seconds(3f);
            assertThat(scene.at(b).position.y).as("falls into the first").isLessThan(0.35f);
            assertThat(scene.at(c).position.y).as("layer 0 stands on them").isGreaterThan(0.8f);
            assertThat(scene.at(a).position.y).isLessThan(0.35f);
        }
    }

    @Test
    void thePairsOfLayerAndMaskAreLimitedWithAReason() {
        try (Scene scene = new Scene()) {
            int last = 0;
            for (int i = 0; i < 129; i++) {
                RigidBody body = Scene.crate();
                body.mask = i;
                last = scene.add(body, i * 2f, 0f, 0f);
            }
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).isEqualTo(128);
            assertThat(scene.physics.hasBody(last)).isFalse();
        }
    }
}
