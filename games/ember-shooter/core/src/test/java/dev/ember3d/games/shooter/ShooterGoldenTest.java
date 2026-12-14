package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.kit.procgen.SectorGenerator;
import org.junit.jupiter.api.Test;

/**
 * Seed 7's first sectors, built from the game's own rules (grid 6, 12-14 rooms) and exported rooms, hash the same on every run
 * and device (the desktop, emulator and phone logs show the digest of sector (0, 0), 14 rooms; pinned 2026-12-15, F3-044). A change to the rules, a room's
 * footprint or sockets, or the generator fails here; regenerate the hashes only with a new rules or generator
 * version.
 */
class ShooterGoldenTest {

    @Test
    void seedSevenGivesTheSameSectors() {
        SectorGenerator generator = HeadlessRun.generator();
        assertThat(SectorGenerator.VERSION).isEqualTo(1);
        assertThat(Long.toHexString(generator.generate(7, 0, 0).hash())).isEqualTo("7b7f612546a9f635");
        assertThat(Long.toHexString(generator.generate(7, 1, 0).hash())).isEqualTo("8951aa2244d8eb97");
        assertThat(Long.toHexString(generator.generate(7, 0, 1).hash())).isEqualTo("96fca7779b90727");
    }
}
