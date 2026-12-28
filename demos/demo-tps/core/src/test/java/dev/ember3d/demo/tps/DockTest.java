package dev.ember3d.demo.tps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.demo.shooter.Pilot;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.common.Health;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Dry Dock from its start to its end (F3-164, criteria 1 and 2). */
class DockTest extends PlayedDock {

    DockTest() throws Exception {
        super();
    }

    /**
     * Its shots go aside by chance as a player's do, so it wins about two games of three (F3-175) and may try eight
     * times. Won or lost, each game has to end, and to keep its points in order.
     */
    @Test
    void aScriptThatUsesCoverPlaysItFromStartToEnd() throws Exception {
        List<String> told = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            DockTest game = i == 0 ? this : new DockTest();
            game.begin(null);
            List<Integer> points = new ArrayList<>();
            game.play.saved = g -> points.add(g.point());
            Pilot pilot = new Pilot(game.play.level, true, game.play::way);
            pilot.careful = 0.7f;
            pilot.sees = 360f;
            pilot.begin();
            float seconds = game.finish(pilot, 900f);
            told.add(seconds + " s, " + game.now());
            boolean won = game.play.level.won;
            assertThat(won || game.play.level.lost).as("stuck: " + game.now()).isTrue();
            assertThat(List.of(1, 2, 3)).as("points kept").startsWith(points.toArray(new Integer[0]));
            if (i > 0) {
                game.close();
            }
            if (won) {
                System.out.println("F3-164: played to the end in game " + (i + 1) + ": " + told);
                assertThat(points).containsExactly(1, 2, 3);
                return;
            }
        }
        assertThat(told).as("no game was won").isEmpty();
    }

    @Test
    void whoStandsInTheOpenFalls() throws Exception {
        begin(null);
        place(26f, 0.05f, 24f);   // in the middle of the first squad
        Pilot pilot = new Pilot(play.level, false, play::way);
        pilot.begin();
        finish(pilot, 90f);
        assertThat(play.level.lost).as(now()).isTrue();
    }

    @Test
    void aSavedGameGoesOnWhereItWasKept() throws Exception {
        SavedGame kept = new SavedGame(3, new int[] {7, 14, 2}, new int[] {60, -1, 9}, 2, 2);
        SaveData data = new SaveData();
        data.put(SavedGame.KEY, kept, SavedGame.CODEC);
        begin(SaveData.parse(data.toJson()).get(SavedGame.KEY, SavedGame.CODEC, null));
        assertThat(play.stage()).isEqualTo(Stage.OUT);
        assertThat(play.level.soldiers.alive()).isZero();
        assertThat(play.level.gun).isEqualTo(2);
        assertThat(play.level.guns[0].ammo.loaded).isEqualTo(7);
        assertThat(play.grenadesLeft).isEqualTo(2);
        Pilot pilot = new Pilot(play.level, true, play::way);
        pilot.careful = 0.7f;
        pilot.sees = 360f;
        pilot.begin();
        finish(pilot, 40f);
        assertThat(play.level.won).as("out through the open gate, " + now()).isTrue();
    }

    @Test
    void aShieldStopsShotsFromTheFrontOnly() throws Exception {
        begin(null);
        int heavy = world.findByName("heavy");
        for (int i = play.level.soldiers.alive() - 1; i >= 0; i--) {   // alone with it
            int e = play.level.soldiers.get(i);
            if (e != heavy) {
                play.level.soldiers.leave(e);
                world.destroy(e);
            }
        }
        world.get(heavy, Brain.class).state = "wait";
        world.get(heavy, Senses.class).range = 0.01f;
        Vector3 at = new Vector3(at(heavy));
        Vector3 ahead = world.get(heavy, Transform.class).getForward(new Vector3());
        assertThat(shoot(heavy, at, ahead, 6f)).as("from the front").isZero();
        assertThat(shoot(heavy, at, ahead, -6f)).as("from behind").isPositive();
    }

    /** What ten shots do from so far ahead of it. */
    private int shoot(int heavy, Vector3 at, Vector3 ahead, float far) {
        Health h = world.get(heavy, Health.class);
        int before = h.current;
        place(at.x + ahead.x * far, 0.05f, at.z + ahead.z * far);
        seconds(0.2f);
        Vector3 gun = new Vector3(at(play.level.player)).add(0f, 1.2f, 0f);
        for (int i = 0; i < 10; i++) {
            play.level.weapons.fireAt(play.level.player, gun, new Vector3(at).add(0f, 1.2f, 0f));
            seconds(0.15f);
        }
        return before - h.current;
    }
}
