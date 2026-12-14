package dev.ember3d.demo.world;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.kit.procgen.SectorGenerator;
import org.junit.jupiter.api.Test;

/**
 * Criterion 1: seed 7's first sectors, built from the demo's own rules and exported rooms, hash the same on every run
 * and device (the desktop, emulator and phone logs show the digest of sector (0, 0)). A change to the rules, a room's
 * footprint or sockets, or the generator fails here; regenerate the hashes only with a new rules or generator
 * version.
 */
class WorldGoldenTest {

    @Test
    void seedSevenGivesTheSameSectors() {
        SectorGenerator generator = HeadlessWorld.generator();
        assertThat(SectorGenerator.VERSION).isEqualTo(1);
        assertThat(Long.toHexString(generator.generate(7, 0, 0).hash())).isEqualTo("1dd4a16df641ac75");
        assertThat(Long.toHexString(generator.generate(7, 1, 0).hash())).isEqualTo("1b7648d756e59d0d");
        assertThat(Long.toHexString(generator.generate(7, 0, 1).hash())).isEqualTo("4823aa5047116b9d");
    }
}
