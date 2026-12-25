package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.FootIk;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Feet on stairs and slopes (F3-161, criterion 5). */
class FootIkTest {

    private static final float RISE = 0.18f;
    private static final float DEEP = 0.3f;

    private final Dolls d = new Dolls(0f, 0f, 0f);
    private final CastHit hit = new CastHit();
    /** How high the foot bone is above its sole, as the idle clip has it on flat ground. */
    private final float left;
    private final float right;
    /** How far down the toes point there, in degrees. */
    private final double level;

    FootIkTest() {
        d.g.world.add(d.hero, new FootIk());
        frames(60);
        left = d.at("foot.l").y;
        right = d.at("foot.r").y;
        Vector3 toe = d.at("toes.l").sub(d.at("foot.l"));
        level = Math.toDegrees(Math.atan2(toe.y, Vector3.len(toe.x, 0f, toe.z)));
        for (int i = 0; i < 12; i++) {
            d.g.box(RigidBody.Type.STATIC, 1.5f, RISE / 2f * (i + 1), DEEP / 2f, 0f, RISE / 2f * (i + 1),
                    2f + DEEP * i);
        }
    }

    @AfterEach
    void close() {
        d.close();
    }

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            d.frame(Ground.STEP);
            d.drawAlone(Ground.STEP);
        }
    }

    private float above(Vector3 foot) {
        assertThat(d.g.physics.raycast(new Vector3(foot).add(0f, 0.5f, 0f), new Vector3(0f, -1f, 0f), 2f, ~0, d.hero,
                hit)).isTrue();
        return foot.y - hit.point.y;
    }

    @Test
    void feetStandOnTheStepsAndDoNotSlide() {
        assertThat(left).isGreaterThan(0.02f);
        int uneven = 0;
        for (int stop = 0; stop < 12; stop++) {
            d.animator.clip = "Walking_A";
            d.input.source().keyDown(Keys.W);
            frames(5 + stop % 3);
            d.input.source().keyUp(Keys.W);
            d.animator.clip = "Idle";
            frames(50);
            Vector3 l = d.at("foot.l");
            Vector3 r = d.at("foot.r");
            assertThat(above(l) - left).as("the left sole at stop " + stop).isBetween(-0.02f, 0.02f);
            assertThat(above(r) - right).as("the right sole at stop " + stop).isBetween(-0.02f, 0.02f);
            uneven += Math.abs(l.y - r.y) > 0.1f ? 1 : 0;
            float slid = 0f;
            for (int i = 0; i < 120; i++) {
                frames(1);
                slid = Math.max(slid, Math.max(d.at("foot.l").dst(l), d.at("foot.r").dst(r)));
            }
            assertThat(slid).as("slid in two seconds of standing at stop " + stop).isLessThan(0.01f);
        }
        assertThat(d.g.pos(d.hero).y).as("it went up").isGreaterThan(0.5f);
        assertThat(uneven).as("stops with a foot on another step").isPositive();
    }

    @Test
    void feetLieOnASlope() {
        d.g.at(d.hero).teleport(10f, 0f, 0f);
        int ramp = d.g.ramp(20f);
        d.g.at(ramp).teleport(10f, d.g.at(ramp).position.y, d.g.at(ramp).position.z);
        d.g.at(d.hero).teleport(10f, 2.4f, 9f);
        frames(90);
        assertThat(d.g.walker(d.hero).grounded).isTrue();
        assertThat(d.g.pos(d.hero).y).isGreaterThan(1f);
        assertThat(above(d.at("foot.l")) - left).isBetween(-0.02f, 0.02f);
        assertThat(above(d.at("foot.r")) - right).isBetween(-0.02f, 0.02f);
        Vector3 toe = d.at("toes.l").sub(d.at("foot.l"));
        double up = Math.toDegrees(Math.atan2(toe.y, Vector3.len(toe.x, 0f, toe.z)));
        assertThat(up - level).as("the toes go up with it").isBetween(15.0, 21.0);
    }
}
