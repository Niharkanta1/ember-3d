package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Golden layouts for {@link SectorGenerator#VERSION} 1 (F3-038): a world seed always gives the same world, so saves
 * and multiplayer peers agree. If a change makes this fail, the change alters layouts: bump the version and update
 * the hashes.
 */
class GoldenLayoutTest {

    private static final long[][] GOLDEN = {
        // world seed, sector x, sector z, hash
        {1L, 0, 0, 0x40a129db3db81b5cL},
        {1L, 1, 0, 0x4a1cfac2cfc7e33eL},
        {1L, -2, 3, 0x14de7fac29b4972aL},
        {20261214L, 0, 0, 0xb3ca0215f92bec95L},
        {-7L, 5, -5, 0xd91b9a8199ee1ec8L},
    };

    @Test
    void layoutsMatchTheGoldenHashes() {
        assertThat(SectorGenerator.VERSION).isEqualTo(1);
        SectorGenerator generator = TestModules.generator();
        StringBuilder actual = new StringBuilder();
        boolean same = true;
        for (long[] g : GOLDEN) {
            long hash = generator.generate(g[0], (int) g[1], (int) g[2]).hash();
            actual.append(String.format("        {%dL, %d, %d, 0x%016xL},%n", g[0], g[1], g[2], hash));
            same &= hash == g[3];
        }
        assertThat(same)
                .as("the layout changed: bump SectorGenerator.VERSION and update the golden hashes; now:%n%s", actual)
                .isTrue();
    }
}
