package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Explosive barrels (F3-088): fuses, chains that ripple out in order and end, and blasts on breaking by a strike. */
class ExplosiveChainTest {

    private static Props withBarrels(String extra) {
        return withBarrels(extra, 450f);
    }

    private static Props withBarrels(String extra, float push) {
        Props p = new Props();
        p.assets.put("explosion.barrel", "{ \"radius\": 5, \"push\": " + push + ", \"upward\": 0.35, \"damage\": 70 }");
        p.explosions.defineAll(p.assets);
        p.box("barrel", 30f, ", \"Health\": { \"max\": 2, \"invulnerableSeconds\": 0 }, \"Explosive\": {"
                + " \"explosion\": \"explosion.barrel\", \"fuse\": 0.15 }" + extra);
        return p;
    }

    @Test
    void aBarrelShotToNothingGoesOffAfterItsFuseAndIsGone() {
        try (Props p = withBarrels("")) {
            int barrel = p.spawn("barrel", 0f, 0.4f, 0f);
            p.step();
            int shooter = p.world.create();
            p.health.damage(barrel, 5, shooter, 0f, 0f, 0f);
            p.seconds(0.1f);
            assertThat(p.sent(Exploded.class)).as("the fuse burns").isEmpty();
            p.seconds(0.1f);
            assertThat(p.sent(Exploded.class)).hasSize(1);
            assertThat(p.sent(Exploded.class).get(0).owner()).as("the shooter's").isEqualTo(shooter);
            assertThat(p.world.isAlive(barrel)).isFalse();
        }
    }

    @Test
    void aRowOfFiveGoesOffInOrderWithinASecond() {
        try (Props p = withBarrels("", 0f)) {   // no push: the barrels stay where they are
            for (int i = 0; i < 5; i++) {
                p.spawn("barrel", i * 3f, 0.4f, 0f);   // each in reach of the next only
            }
            p.step();
            p.health.damage(p.world.family(Explosive.class).entities().get(0), 5, World.NONE, 0f, 0f, 0f);
            List<Integer> frames = new ArrayList<>();
            for (int frame = 0; frame < 60; frame++) {
                int before = p.sent(Exploded.class).size();
                p.step();
                for (int i = before; i < p.sent(Exploded.class).size(); i++) {
                    frames.add(frame);
                }
            }
            assertThat(p.sent(Exploded.class)).extracting(e -> (float) Math.round(e.x()))
                    .containsExactly(0f, 3f, 6f, 9f, 12f);
            assertThat(frames).isSorted().doesNotHaveDuplicates();
            assertThat(frames.get(4)).as("frames, under a second").isLessThan(60);
        }
    }

    @Test
    void fiftyBarrelsEndTheirChainAndNeverMoreThanFourInAStep() {
        try (Props p = withBarrels("")) {
            for (int i = 0; i < 50; i++) {
                p.spawn("barrel", (i % 10) * 2f, 0.4f, (i / 10) * 2f);
            }
            p.step();
            p.health.damage(p.world.family(Explosive.class).entities().get(0), 5, World.NONE, 0f, 0f, 0f);
            int most = 0;
            for (int frame = 0; frame < 300; frame++) {
                p.step();
                most = Math.max(most, p.explosions.resolvedLastStep());
            }
            assertThat(p.sent(Exploded.class)).hasSize(50);
            assertThat(p.world.family(Explosive.class).size()).isZero();
            assertThat(p.explosions.waiting()).isZero();
            assertThat(most).isEqualTo(4);
        }
    }

    @Test
    void aBarrelThatBreaksByAStrikeExplodes() {
        try (Props p = new Props()) {
            p.assets.put("explosion.barrel", "{ \"radius\": 5, \"push\": 450, \"damage\": 70 }");
            p.explosions.defineAll(p.assets);
            p.box("barrel", 30f, ", \"Breakable\": { \"pieces\": [\"plank\"], \"breakSpeed\": 9 }, \"Explosive\": {"
                    + " \"explosion\": \"explosion.barrel\", \"fuse\": 0.15 }");
            // hitSpeed is read from the body; set it on the prefab's RigidBody
            p.assets.files.get("barrel").get("components").get("RigidBody").addChild("hitSpeed",
                    new com.badlogic.gdx.utils.JsonValue(9.0));
            p.spawn("barrel", 0f, 6.4f, 0f);
            p.seconds(2f);
            assertThat(p.sent(PropBroken.class)).hasSize(1);
            assertThat(p.sent(Exploded.class)).hasSize(1);
        }
    }
}
