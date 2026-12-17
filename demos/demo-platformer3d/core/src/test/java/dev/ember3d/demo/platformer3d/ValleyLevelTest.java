package dev.ember3d.demo.platformer3d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.demo.platformer.component.Checkpoint;
import dev.ember3d.demo.platformer.component.Crystal;
import dev.ember3d.demo.platformer.fixture.HeadlessLevel;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.physics.PathMover;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A scripted hero gets all crystals and goes up the tower to the flag (F3-071, criteria 1, 4 and 6). */
class ValleyLevelTest {

    private final HeadlessLevel play;

    ValleyLevelTest() throws Exception {
        play = new HeadlessLevel("map.valley");
        play.run.start();
        play.rest(0.3f);
    }

    @AfterEach
    void close() {
        play.close();
    }

    @Test
    void theLevelIsComplete() {
        assertThat(play.level.problems()).isEmpty();
        assertThat(play.run.crystalCount()).isEqualTo(5);
        assertThat(play.world.family(Checkpoint.class).entities().size).isEqualTo(3);
    }

    @Test
    void theCrystalOnTheHill() {
        play.runTo(2, -20);
        play.runTo(-9, -22);
        play.runTo(-20, -25);
        assertThat(play.run.crystals()).isEqualTo(1);
    }

    @Test
    void theCrystalOnTheStonesInTheBrook() {
        play.runTo(2, -20);
        play.runTo(-6, -14);
        play.runTo(-12, -12.4f);
        for (String stone : new String[] {"brook-stone-1", "brook-stone-2", "brook-stone-3", "brook-stone-4"}) {
            leap(stone, false);
            play.runTo(play.place(stone).x, play.place(stone).z);
        }
        assertThat(play.run.crystals()).isEqualTo(1);
        assertThat(play.run.falls()).isZero();
    }

    @Test
    void theBrookBringsTheHeroBackToItsBank() {
        play.runTo(2, -20);
        play.runTo(2, -12);
        play.intent().moveZ = 1f;
        for (int i = 0; i < 300 && play.run.falls() == 0; i++) {
            play.step();
        }
        assertThat(play.run.falls()).isEqualTo(1);
        while (play.run.hero() == World.NONE) {
            play.step();
        }
        play.rest(0.5f);
        assertThat(play.feet().z).as("on the near bank").isBetween(-14f, -8f);
        assertThat(play.feet().x).isBetween(0f, 4f);
        assertThat(play.controller().grounded).isTrue();
    }

    @Test
    void theCrystalOnTheCrag() {
        play.runTo(2, -20);
        play.runTo(14, -21);
        play.runTo(22.5f, -22);
        play.intent().moveX = 1f;
        play.until("the crag", 6f, () -> play.controller().grounded && play.ground().equals("crag"));
        play.runTo(29, -22);
        assertThat(play.run.crystals()).isEqualTo(1);
    }

    @Test
    void theCrystalsInTheRuin() {
        overTheBridge();
        play.runTo(-6, 7);
        play.runTo(-14, 10);
        play.runTo(-14, 15);
        assertThat(play.environments).last().isEqualTo("env.ruin");
        play.intent().moveZ = 1f;
        play.until("the crate at the gallery", 10f, () -> play.place("crate-3").z > 22.35f);
        play.runTo(-14, 19.5f);
        play.rest(0.3f);
        play.jump(0f, false);
        play.intent().moveZ = 1f;
        play.until("on the crate", 4f, () -> play.controller().grounded && play.ground().equals("crate-3"));
        play.jump(0f, true);
        play.intent().moveZ = 1f;
        climbOnto("ruin-gallery");
        play.runTo(-14, 24.5f);
        assertThat(play.run.crystals()).isEqualTo(1);

        play.runTo(-19, 24);
        play.runTo(-19, 22);
        play.runTo(-19, 18);
        play.runTo(-30.5f, 18);
        play.runTo(-30.5f, 26.5f);
        play.runTo(-21.8f, 26.5f);
        assertThat(play.feet().y).as("up the stairs").isGreaterThan(4.9f);
        play.runTo(-21.8f, 35.3f);
        assertThat(play.run.crystals()).isEqualTo(2);
        assertThat(play.run.falls()).isZero();
        assertThat(play.environments).last().isEqualTo("env.valley");
    }

    @Test
    void theYardBesideTheStairsIsNoTrap() {
        place(-25, 1.5f, 22.5f);
        ledge("ruin-stairs-south", 1f);
        assertThat(play.feet().y).isGreaterThan(4.9f);
    }

    private void overTheBridge() {
        play.runTo(2, -20);
        play.runTo(10, -14);
        play.runTo(10, 2);
        play.runTo(2, 5);
        assertThat(play.run.falls()).isZero();
    }

    @Test
    void theWayUpTheTower() {
        openTheGate();
        place(18.2f, 2.1f, 13);
        play.runTo(18.2f, 16.3f);
        play.rest(0.3f);
        assertThat(play.run.canCallLift()).isTrue();
        play.run.callLift();
        play.until("the lift up", 8f, () -> play.feet().y > 7.9f
                && !play.world.get(play.level.find("tower-lift"), PathMover.class).running);
        play.runTo(25.2f, 16.4f);
        play.until("the ferry", 25f, () -> Math.abs(play.place("tower-ferry").z - 16.4f) < 0.1f);
        play.runTo(27.6f, 16.4f);
        play.until("the ferry in the north", 20f, () -> play.place("tower-ferry").z > 29.5f);
        play.runTo(24, 29.6f);
        play.runTo(23.4f, 29.6f);
        play.rest(0.2f);
        play.jump(-1f, false);
        play.until("the far side of the wheel", 15f, () -> {
            if (play.controller().grounded && play.feet().x < 18.4f && play.feet().y > 11.6f) {
                play.intent().jump = true;
                play.intent().jumpHeld = true;
            }
            return play.controller().grounded && play.ground().equals("tower-north-west");
        });
        play.runTo(14.4f, 25.6f);
        ledge("tower-west-low", -1f);
        play.runTo(14.4f, 21.5f);
        ledge("tower-west-high", -1f);
        play.runTo(15.3f, 18.5f);
        walls();
        play.runTo(19, 24.9f);
        play.runTo(22, 24.9f);
        play.intent().moveX = 1f;
        play.until("the flag", 5f, play.run::finished);
    }

    /** Takes the crystals where they are. */
    private void openTheGate() {
        IntArray crystals = new IntArray(play.world.family(Crystal.class).entities());
        for (int i = 0; i < crystals.size; i++) {
            play.world.get(play.run.hero(), Transform.class)
                    .teleport(play.world.get(crystals.get(i), Transform.class).position);
            play.rest(0.2f);
        }
        assertThat(play.run.crystals()).isEqualTo(5);
        play.run.giveUp();
        while (play.run.hero() == World.NONE) {
            play.step();
        }
        play.rest(4f);
        assertThat(play.place("tower-gate").y).as("the gate is open, also after a fall").isGreaterThan(28f);
    }

    private void place(float x, float y, float z) {
        play.world.get(play.run.hero(), Transform.class).teleport(x, y, z);
        play.until("standing", 3f, () -> play.controller().grounded);
    }

    /** Jumps to the middle of a block, steering for it. */
    private void leap(String block, boolean twice) {
        play.jump(0f, twice);
        play.until("landing on " + block, 4f, () -> {
            float x = play.place(block).x - play.feet().x;
            float z = play.place(block).z - play.feet().z;
            float distance = Math.max(1.5f, (float) Math.hypot(x, z));
            play.intent().moveX = x / distance;
            play.intent().moveZ = z / distance;
            return play.controller().grounded && play.ground().equals(block);
        });
        play.rest(0.3f);
    }

    /** Up to a ledge in the south (way -1) or north (1), with the second jump. */
    private void ledge(String block, float way) {
        play.jump(0f, false);
        play.intent().moveZ = way;
        play.until("the top of the jump", 2f, () -> play.controller().velocity.y < 1f);
        play.intent().jump = true;
        climbOnto(block);
    }

    private void climbOnto(String block) {
        play.until("standing on " + block, 4f, () -> {
            if (play.world.get(play.run.hero(), LedgeGrab.class).hanging) {
                play.intent().jump = true;
            }
            return play.controller().grounded && play.ground().equals(block);
        });
        play.rest(0.2f);
    }

    private void walls() {
        play.jump(1f, false);
        play.until("the roof", 20f, () -> {
            boolean hanging = play.world.get(play.run.hero(), LedgeGrab.class).hanging;
            boolean wall = play.controller().wall != World.NONE && !play.controller().grounded;
            if (wall && play.controller().velocity.y < 1f && !hanging) {
                play.intent().jump = true;
                play.intent().moveX = play.controller().wallNormal.x;
            }
            if (hanging) {
                play.intent().moveX = 1f;
                play.intent().jump = true;
            }
            return play.controller().grounded && play.feet().y > 23.9f;
        });
        play.rest(0.2f);
    }
}
