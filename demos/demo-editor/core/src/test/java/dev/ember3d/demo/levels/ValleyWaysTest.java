package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.terrain.Terrain;
import org.junit.jupiter.api.Test;

/** The Valley (F3-117): from the green over the path to the hut on the hill. */
class ValleyWaysTest extends PlayedLevel {

    ValleyWaysTest() throws Exception {
        begin(LevelsDemo.VALLEY, null);
    }

    @Test
    void thePathLeadsToTheHut() throws InterruptedException {
        assertThat(play.baked).as("the mesh baked in the editor fits the map").isTrue();
        finish("the valley", 120f);
        assertThat(play.at(play.player).y).isBetween(13.9f, 14.2f);
    }

    @Test
    void itHasALakeAForestAndGrass() {
        Terrain land = ((MapPlay) play).level.terrain();
        assertThat(land.sizeX()).isEqualTo(256f);
        assertThat(land.layers()).isEqualTo(4);
        assertThat(land.waterAt(-58f, -18f)).as("the lake's surface").isGreaterThan(land.heightAt(-58f, -18f) + 1f);
        assertThat(land.plants().trees()).as("trees").isGreaterThan(100);
    }
}
