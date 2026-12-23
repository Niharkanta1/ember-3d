package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.LongStream;

/** The Crypt (F3-117, criterion 3): the map kept from a seed, and 20 that <i>Another</i> gives. */
class CryptSeedsTest extends PlayedLevel {

    CryptSeedsTest() throws Exception {
    }

    static LongStream seeds() {
        return LongStream.rangeClosed(1, 20);
    }

    @ParameterizedTest
    @MethodSource("seeds")
    void eachCryptIsFinished(long seed) throws InterruptedException {
        begin(LevelsDemo.DUNGEON, seed);
        finish("the crypt of seed " + seed, 240f);
        assertThat(play.locks.held).contains("key.boss");
    }

    @Test
    void theKeptOneIsFinished() throws InterruptedException {
        begin(LevelsDemo.CRYPT, null);
        assertThat(play.baked).as("the mesh baked in the editor fits the map").isTrue();
        finish("the kept crypt", 240f);
        assertThat(play.locks.held).contains("key.boss");
    }
}
