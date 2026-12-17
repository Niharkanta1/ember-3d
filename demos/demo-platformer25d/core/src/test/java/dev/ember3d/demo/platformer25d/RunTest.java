package dev.ember3d.demo.platformer25d;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.demo.platformer.fixture.HeadlessLevel;
import dev.ember3d.demo.platformer.rules.LevelRun;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.physics.PathMover;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A scripted hero plays the real level from the start to the flag (F3-070, criteria 2, 5 and 7). */
class RunTest {

    private final HeadlessLevel play;

    RunTest() throws Exception {
        play = new HeadlessLevel("map.side-level");
        play.run.start();
        play.rest(0.2f);
    }

    @AfterEach
    void close() {
        play.close();
    }

    @Test
    void fromTheStartToTheFlag() {
        meadow();
        works();
        shaft();
        ridge();
        assertThat(play.run.finished()).isTrue();
        assertThat(play.run.falls()).isZero();
        assertThat(play.checkpoints).containsExactly(1, 2, 3, 4, 5, 6);
        assertThat(play.environments).containsSubsequence("env.meadow", "env.works", "env.shaft", "env.ridge");
        System.out.println("The scripted hero took " + play.run.seconds() + " s and " + play.run.coins() + " coins");
    }

    private void meadow() {
        play.runTo(7.5f);
        play.jumpOnto("meadow-step", 1f, false);
        play.runTo(13.5f);
        play.jumpOnto("meadow-crates", 1f, false);
        play.runTo(22.5f);
        play.intent().moveX = 1f;
        play.until("the crate at the cliff", 15f, () -> play.place("crate-1").x > 29.4f);
        play.runTo(27f);
        play.rest(0.3f);
        play.jumpOnto("crate-1", 1f, false);
        climbWithJumps("meadow-high", 1f);
        play.runTo(38f);
        play.jumpOnto("meadow-high", 1f, true);
        play.runTo(43.6f);
        play.jumpOnto("meadow-board-1", 1f, false);
        play.runTo(48.6f);
        play.jumpOnto("meadow-board-3", 1f, false);
        play.runTo(53.6f);
        play.jumpOnto("meadow-end", 1f, false);
    }

    private void works() {
        play.runTo(76f);
        play.rest(0.5f);
        assertThat(play.run.canCallLift()).isTrue();
        play.run.callLift();
        play.until("the lift at the top", 8f, () -> play.feet().y > 11.45f
                && !play.world.get(play.level.find("works-lift"), PathMover.class).running);
        play.runTo(87.4f);
        waitFor("works-ferry", 89.9f);
        play.jumpOnto("works-ferry", 1f, false);
        play.until("the ferry at the other side", 12f, () -> play.place("works-ferry").x > 99.1f);
        play.runTo(105.3f);
        wheel();
        play.runTo(123f);
    }

    /** Into the opening of the wheel, over its top and off on the other side. */
    private void wheel() {
        play.jump(1f, false);
        play.until("the far side of the wheel", 15f, () -> {
            if (play.controller().grounded && play.feet().x > 111f && play.feet().y > 11.2f) {
                play.intent().jump = true;
            }
            return play.controller().grounded && play.ground().equals("works-exit");
        });
    }

    private void shaft() {
        play.runTo(142f);
        assertThat(play.feet().y).as("over the hanging bridge").isGreaterThan(11.4f);
        climbShaft("shaft-tower", 18.9f);
        play.runTo(150f);
        play.intent().moveX = 1f;
        play.until("thrown onto the ridge", 5f, () -> play.controller().grounded
                && play.ground().equals("ridge-start"));
    }

    private void ridge() {
        play.runTo(163.2f);
        waitFor("ridge-lift", 167f);
        play.until("the lift near", 10f, () -> play.place("ridge-lift").y < 23.6f);
        play.jumpOnto("ridge-lift", 1f, false);
        play.until("the lift up", 10f, () -> play.place("ridge-lift").y > 26.3f);
        play.runTo(167.8f);
        play.jumpOnto("ridge-second", 1f, false);
        play.runTo(171.6f);
        play.jumpOnto("ridge-second", 1f, false);
        play.runTo(175.6f);
        play.jumpOnto("ridge-board-1", 1f, false);
        play.runTo(180.2f);
        play.jumpOnto("ridge-board-2", 1f, false);
        play.runTo(185f);
        play.jumpOnto("ridge-third", 1f, false);
        play.runTo(195.6f);
        climbShaft("ridge-tower", 33.9f);
        play.runTo(202.4f);
        waitFor("ridge-ferry", 204.7f);
        play.jumpOnto("ridge-ferry", 1f, false);
        play.until("the ferry at the end", 12f, () -> play.place("ridge-ferry").x > 215.3f);
        play.jump(1f, false);
        play.until("the flag", 5f, play.run::finished);
    }

    private void waitFor(String mover, float x) {
        play.rest(0.1f);
        play.until(mover + " to come", 20f, () -> Math.abs(play.place(mover).x - x) < 0.1f);
    }

    /** Jumps, jumps again in the air, catches the edge and climbs. */
    private void climbWithJumps(String ground, float way) {
        play.jump(way, true);
        play.until("hanging on " + ground, 3f, this::hanging);
        play.intent().jump = true;
        play.until("standing on " + ground, 3f, () -> play.controller().grounded && play.ground().equals(ground));
        play.intent().moveX = 0f;
    }

    private boolean hanging() {
        return play.world.get(play.run.hero(), LedgeGrab.class).hanging;
    }

    /** From wall to wall until it hangs on the right one's edge. */
    private void climbShaft(String top, float height) {
        play.jump(1f, false);
        play.until("the top of " + top, 20f, () -> {
            boolean wall = play.controller().wall != World.NONE && !play.controller().grounded;
            if (wall && play.controller().velocity.y < 1f && !hanging()) {
                play.intent().jump = true;
                play.intent().moveX = play.controller().wallNormal.x;
            }
            if (hanging()) {
                play.intent().moveX = 1f;
                play.intent().jump = true;
            }
            return play.controller().grounded && play.feet().y > height;
        });
        play.intent().moveX = 0f;
    }

    @Test
    void aFallCostsAHeartAndPutsTheCrateBack() {
        play.runTo(7.5f);
        play.jumpOnto("meadow-step", 1f, false);
        play.runTo(13.5f);
        play.jumpOnto("meadow-crates", 1f, false);
        float crate = play.place("crate-1").x;
        play.runTo(22.5f);
        play.intent().moveX = 1f;
        play.until("the crate moved", 5f, () -> play.place("crate-1").x > crate + 1f);
        int coins = play.run.coins();

        for (int fall = 1; fall <= LevelRun.MAX_HEARTS; fall++) {
            play.intent().moveX = 0f;
            play.run.giveUp();
            assertThat(play.run.hero()).isEqualTo(World.NONE);
            while (play.run.hero() == World.NONE) {
                play.step();
            }
            play.rest(0.2f);
            assertThat(play.feet().x).as("at the checkpoint").isBetween(1.4f, 1.6f);
            assertThat(play.run.falls()).isEqualTo(fall);
            assertThat(play.run.hearts()).isEqualTo(fall == LevelRun.MAX_HEARTS ? LevelRun.MAX_HEARTS
                    : LevelRun.MAX_HEARTS - fall);
        }
        assertThat(play.place("crate-1").x).as("the crate is back").isBetween(crate - 0.05f, crate + 0.05f);
        assertThat(play.run.coins()).as("coins stay").isEqualTo(coins).isPositive();
    }

    @Test
    void aPitBringsTheHeroBack() {
        play.runTo(7.5f);
        play.jumpOnto("meadow-step", 1f, false);
        play.runTo(13f);
        play.rest(0.3f);
        play.intent().moveX = 0.4f;   // slowly over the edge, too far from the other side to catch it
        for (int i = 0; i < 60 * 10 && play.run.falls() == 0; i++) {
            play.step();
        }
        assertThat(play.run.falls()).isEqualTo(1);
    }
}
