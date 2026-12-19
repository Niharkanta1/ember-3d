package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.animation.PoseOverride;
import dev.ember3d.render.Model;
import org.junit.jupiter.api.Test;

/** Ragdoll data (F3-089): reading it, its errors, and what happens with a model that lacks a bone or a skeleton. */
class RagdollDataTest {

    private static RagdollData parse(String json) {
        return RagdollData.parse("ragdoll.x", new JsonReader().parse(json), "ragdolls/x.ragdoll.json");
    }

    @Test
    void readsPartsJointsAndPairs() {
        RagdollData d = parse(Rigs.FIGURE);
        assertThat(d.parts).hasSize(7);
        assertThat(d.parts[2].bone).isEqualTo("head");
        assertThat(d.parts[2].parent).isEqualTo(1);
        assertThat(d.parts[2].fast).isTrue();
        assertThat(d.parts[2].swing).isEqualTo(35f);
        assertThat(d.parts[2].twistMin).isEqualTo(-40f);
        assertThat(d.apart).containsExactly(3, 5, 1, 3, 1, 5);
    }

    @Test
    void wrongDataIsNamed() {
        String part = "{ \"bone\": \"hips\", \"radius\": 0.1, \"length\": 0.2, \"mass\": 1 }";
        assertThatThrownBy(() -> parse("{ \"parts\": [] }")).hasMessageContaining("x.ragdoll.json")
                .hasMessageContaining("parts");
        assertThatThrownBy(() -> parse("{ \"parts\": [" + part + "], \"limbs\": 2 }")).hasMessageContaining("limbs");
        assertThatThrownBy(() -> parse("{ \"parts\": [" + part + ", { \"bone\": \"arm\", \"parent\": \"chest\","
                + " \"radius\": 0.1, \"length\": 0.2, \"mass\": 1 }] }")).hasMessageContaining("\"arm\"")
                .hasMessageContaining("\"chest\" is not an earlier part");
        assertThatThrownBy(() -> parse("{ \"parts\": [" + part + ", { \"bone\": \"arm\", \"parent\": \"hips\","
                + " \"radius\": 0.1, \"length\": 0.2, \"mass\": 1, \"twist\": [5, 20] }] }"))
                .hasMessageContaining("twist");
        assertThatThrownBy(() -> parse("{ \"parts\": [{ \"bone\": \"hips\", \"radius\": 0.1, \"mass\": 1 }] }"))
                .hasMessageContaining("length");
        assertThatThrownBy(() -> parse("{ \"parts\": [" + part + ", { \"bone\": \"arm\","
                + " \"radius\": 0.1, \"length\": 0.2, \"mass\": 1 }] }")).hasMessageContaining("needs a parent");
    }

    @Test
    void aModelWithoutTheBoneFallsBackWithTheError() {
        try (Rigs rigs = new Rigs(); LogCapture log = LogCapture.start()) {
            int figure = rigs.figure(0f, 0f);
            rigs.skeletons.get(figure).names.set(2, "chest");   // no "spine"
            rigs.frame();
            rigs.ragdoll(figure);
            rigs.seconds(0.1f);
            assertThat(rigs.get(figure).active()).isFalse();
            assertThat(rigs.sent(RagdollEnded.class)).containsExactly(new RagdollEnded(figure, false));
            assertThat(log.messages()).anySatisfy(e -> assertThat(e).contains("\"spine\"").contains("model.figure"));
            assertThat(rigs.world.get(figure, PoseOverride.class).source).as("animated again").isNull();
            assertThat(rigs.world.family(RigidBody.class).size()).isZero();
        }
    }

    @Test
    void misuseIsNamed() {
        try (Rigs rigs = new Rigs()) {
            int plain = rigs.world.create();
            rigs.world.setName(plain, "crate-3");
            rigs.world.add(plain, new dev.ember3d.ecs.Transform());
            rigs.ragdoll(plain);
            assertThatThrownBy(rigs::frame).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("crate-3").hasMessageContaining("animated Model");
        }
        try (Rigs rigs = new Rigs()) {
            int figure = rigs.figure(0f, 0f);
            rigs.ragdoll(figure).data = "ragdoll.nobody";
            assertThatThrownBy(rigs::frame).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ragdoll.nobody");
        }
        try (Rigs rigs = new Rigs(); LogCapture log = LogCapture.start()) {
            int drawnWithoutSkeleton = rigs.world.create();   // a Model, but the render pass never asks
            rigs.world.add(drawnWithoutSkeleton, new dev.ember3d.ecs.Transform());
            rigs.world.add(drawnWithoutSkeleton, new Model()).asset = "model.box";
            rigs.ragdoll(drawnWithoutSkeleton);
            rigs.seconds(1f);
            assertThat(rigs.sent(RagdollEnded.class)).containsExactly(new RagdollEnded(drawnWithoutSkeleton, false));
            assertThat(log.messages()).anySatisfy(e -> assertThat(e).contains("skeleton"));
        }
    }
}
