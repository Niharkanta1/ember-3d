package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Golden dungeons for {@link DungeonGenerator#VERSION} 1 (F3-111). If a change makes this fail, it alters layouts:
 * raise the version and update the numbers.
 */
class DungeonGoldenTest {

    private static final long[][] GOLDEN = {
        // rules, seed, hash
        {0L, 1L, 0xc2dd73f57ba0286dL},
        {0L, -7L, 0x71f9a18336a0558eL},
        {1L, 1L, 0x5fda51b41391a196L},
        {1L, 20261223L, 0x1af4adda013fa5c1L},
        {2L, 1L, 0x3732958a096e9816L},
        {2L, 42L, 0x6d07262031f21bd8L},
    };

    @Test
    void dungeonsMatchTheGoldenHashes() {
        assertThat(DungeonGenerator.VERSION).isEqualTo(1);
        String[] rules = {TestDungeons.CELLAR, TestDungeons.CRYPT, TestDungeons.VAULTS};
        StringBuilder actual = new StringBuilder();
        boolean same = true;
        for (long[] g : GOLDEN) {
            long hash = TestDungeons.generator(rules[(int) g[0]]).generate(g[1]).hash();
            actual.append(String.format("        {%dL, %dL, 0x%016xL},%n", g[0], g[1], hash));
            same &= hash == g[2];
        }
        assertThat(same).as("dungeons changed: raise DungeonGenerator.VERSION; now:%n%s", actual).isTrue();
    }
}
