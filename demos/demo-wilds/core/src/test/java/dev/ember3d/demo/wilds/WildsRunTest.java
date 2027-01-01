package dev.ember3d.demo.wilds;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.interaction.Interactable;
import dev.ember3d.render.Model;
import dev.ember3d.save.SaveData;
import org.junit.jupiter.api.Test;

/** The scripts and what is kept over a kilometre and a restart (F3-185). */
class WildsRunTest extends PlayedWilds {

    WildsRunTest() throws Exception {
    }

    @Test
    void theCarGoesRoundTheRoadAndNeverFallsThrough() {
        open(null);
        steps(1f);
        Run run = new Run(world, wilds, "drive");
        play(run, 400f);
        assertThat(run.falls).isZero();
        assertThat(wilds.gaps).isZero();
        assertThat(run.under).as("metres under the ground").isLessThan(0.3f);
        assertThat(run.most).as("pieces").isLessThanOrEqualTo(16);
    }

    @Test
    void oneWalksToAllBeaconsAndTheyBurnAfterARestart() {
        open(null);
        steps(1f);
        Run run = new Run(world, wilds, "walk");
        play(run, 500f);
        assertThat(run.falls).isZero();
        assertThat(wilds.gaps).isZero();
        assertThat(wilds.lit()).isEqualTo(5);
        assertThat(told).contains("lit", "all");
        final int foes = wilds.foes.alive.size;
        SaveData saved = wilds.save();
        final Vector3 where = new Vector3(wilds.here());

        open(saved);
        assertThat(wilds.here().dst(where)).isLessThan(0.2f);
        assertThat(wilds.lit()).isEqualTo(5);
        assertThat(world.get(wilds.find("beacon-glade"), Interactable.class).enabled).isFalse();
        assertThat(foes).isLessThan(5);
    }

    @Test
    void anOpenedChestIsOpenAfterAKilometreAndARestart() {
        open(null);
        put(-292f, -170f);
        steps(1f);
        wilds.use(wilds.find("chest-moor"));
        assertThat(wilds.chests()).isEqualTo(1);
        put(400f, 400f);
        assertThat(wilds.find("chest-moor")).isEqualTo(World.NONE);
        SaveData saved = wilds.save();
        put(-292f, -170f);
        isOpen();
        assertThat(wilds.chests()).isEqualTo(1);

        open(saved);
        put(-292f, -170f);
        isOpen();
    }

    private void isOpen() {
        int chest = wilds.find("chest-moor");
        assertThat(world.get(chest, Model.class).asset).isEqualTo("model.chest-open");
        assertThat(world.get(chest, Interactable.class).enabled).isFalse();
    }

    private void put(float x, float z) {
        wilds.pieces.prime(x, z);
        world.get(wilds.player, Transform.class).teleport(x, wilds.land.heightAt(x, z) + 0.1f, z);
        wilds.physics.makeBodies();
        steps(0.5f);
    }

    @Test
    void theCarStaysWhereItWasLeftAndNobodyFallsAfterLoading() {
        open(null);
        steps(1f);
        final Vector3 first = new Vector3(wilds.at(wilds.car));
        put(-292f, -170f);
        assertThat(wilds.car).as("its ground is gone").isEqualTo(World.NONE);
        put(62f, 334f);
        steps(1f);
        assertThat(wilds.at(wilds.car).dst(first)).isLessThan(0.5f);

        wilds.getIn();
        RoadDriver driver = new RoadDriver(wilds.places.road, wilds.places.nearestOnRoad(first));
        for (int i = 0; i < 15 * 60; i++) {
            driver.drive(world, wilds.car);
            step();
        }
        SaveData saved = wilds.save();
        final Vector3 where = new Vector3(wilds.here());
        assertThat(where.dst(first)).isGreaterThan(100f);
        open(saved);
        assertThat(wilds.driving).isTrue();
        steps(2f);
        assertThat(wilds.here().dst(where)).isLessThan(1.5f);
        assertThat(wilds.getOut()).isTrue();
        steps(1f);
        assertThat(wilds.here().y).isGreaterThan(wilds.land.heightAt(wilds.here().x, wilds.here().z) - 0.2f);
        assertThat(wilds.at(wilds.player).dst(wilds.at(wilds.car))).isBetween(1f, 4f);
    }
}
