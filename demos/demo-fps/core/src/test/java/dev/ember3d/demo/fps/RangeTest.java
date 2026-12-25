package dev.ember3d.demo.fps;

import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.PlayedLevel;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.combat.HitscanHit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What the weapons do to the targets of the range (F3-131). */
class RangeTest extends PlayedLevel {

    private final List<HitscanHit> hits = new ArrayList<>();
    private final Vector3 eye = new Vector3();
    private final Vector3 to = new Vector3();

    RangeTest() throws Exception {
        super(new FpsComponents(), FpsDemo.DEPOT);
    }

    @Override
    protected LevelPlay.Cast cast() {
        return FpsDemo.cast();
    }

    @Test
    void targetsTakeLessFarAwayAndMoreAtTheHead() throws InterruptedException {
        begin();
        play.makePeace();
        place(4.2f, 0.05f, 4.5f);
        play.take(0);
        play.guns[0].weapon.spread = 0f;
        play.guns[0].recoil.spreadPerShot = 0f;
        events.on(HitscanHit.class, hits::add);
        for (int i = 0; i < 20; i++) {
            step(null);
        }
        HitscanHit near = shoot("target-5", 1f);
        assertThat(near.part()).isEqualTo("body");
        assertThat(near.damage()).isEqualTo(26);
        assertThat(shoot("target-10", 1.6f).part()).isEqualTo("head");
        assertThat(shoot("target-10", 1.6f).damage()).isEqualTo(52);
        assertThat((float) shoot("target-30", 1f).damage()).isCloseTo(20f, within(2f));
        place(3.5f, 0.05f, 4.5f);   // past the nearer ones
        assertThat(shoot("target-50", 1f).damage()).isEqualTo(13);
    }

    @Test
    void aDrumThatIsShotBlowsUp() throws InterruptedException {
        begin();
        play.makePeace();
        int drum = world.findByName("drum-1");
        to.set(play.at(drum)).add(0f, 0.5f, 0f);
        play.take(0);
        eye.set(to).add(0f, 3f, 0.1f);
        for (int shot = 0; shot < 2; shot++) {
            play.weapons.fireAt(play.player, eye, to);
            for (int i = 0; i < 30; i++) {
                step(null);
            }
        }
        assertThat(world.isAlive(drum)).isFalse();
    }

    private HitscanHit shoot(String target, float height) {
        int e = world.findByName(target);
        eye.set(play.at(play.player)).add(0f, 1.55f, 0f);
        to.set(play.at(e)).add(0f, height, 0f);
        hits.clear();
        play.weapons.fireAt(play.player, eye, to);
        for (int i = 0; i < 30; i++) {
            step(null);
        }
        assertThat(hits).as(target).hasSize(1);
        assertThat(hits.get(0).target()).as(target).isEqualTo(e);
        return hits.get(0);
    }
}
