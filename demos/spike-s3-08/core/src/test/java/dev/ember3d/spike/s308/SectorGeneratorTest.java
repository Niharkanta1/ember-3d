package dev.ember3d.spike.s308;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Spike S3-08 (throwaway): the prototype generator is deterministic and its layouts are sound. */
class SectorGeneratorTest {

    static ModuleSet modules() throws Exception {
        Path file = Path.of("assets/rooms/modules.json");
        return new ModuleSet(new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8)));
    }

    @Test
    void theSameSeedGivesTheSameLayoutAndOtherSeedsDiffer() throws Exception {
        SectorGenerator generator = new SectorGenerator(modules());
        long a = generator.generate(7L, 0, 0, SpikeScene.ROOMS).hash;
        long b = new SectorGenerator(modules()).generate(7L, 0, 0, SpikeScene.ROOMS).hash;
        assertThat(a).isEqualTo(b);
        Set<Long> hashes = new HashSet<>();
        for (int seed = 1; seed <= 100; seed++) {
            hashes.add(generator.generate(seed, 0, 0, SpikeScene.ROOMS).hash);
        }
        assertThat(hashes).as("distinct layouts for 100 seeds").hasSizeGreaterThan(95);
    }

    @Test
    void layoutsAreSound() throws Exception {
        ModuleSet modules = modules();
        SectorGenerator generator = new SectorGenerator(modules);
        for (int seed = 1; seed <= 200; seed++) {
            SectorLayout layout = generator.generate(seed, seed % 3, -seed % 5, SpikeScene.ROOMS);
            int[] cells = new int[SectorGenerator.GRID * SectorGenerator.GRID];
            for (SectorLayout.Room room : layout.rooms) {
                RoomModule m = modules.get(room.module);
                for (int i = 0; i < m.width; i++) {
                    for (int j = 0; j < m.depth; j++) {
                        int x = room.x + SectorGenerator.rotX(i, j, room.rotation);
                        int z = room.z + SectorGenerator.rotZ(i, j, room.rotation);
                        assertThat(x).isBetween(0, SectorGenerator.GRID - 1);
                        assertThat(z).isBetween(0, SectorGenerator.GRID - 1);
                        assertThat(cells[z * SectorGenerator.GRID + x]++).as("seed %d: cell taken twice", seed)
                                .isZero();
                    }
                }
                for (int link : room.links) {
                    assertThat(link).as("seed %d: no socket left open", seed).isNotEqualTo(SectorGenerator.OPEN)
                            .isNotEqualTo(SectorGenerator.EXIT_CANDIDATE);
                }
            }
            // every room is reached from the start through connections
            Set<Integer> reached = new HashSet<>();
            reached.add(0);
            boolean grew = true;
            while (grew) {
                grew = false;
                for (int[] c : layout.connections) {
                    int ra = c[0] >> 8;
                    int rb = c[1] >> 8;
                    if (reached.contains(ra) != reached.contains(rb)) {
                        reached.add(ra);
                        reached.add(rb);
                        grew = true;
                    }
                }
            }
            assertThat(reached).as("seed %d: all rooms reachable", seed).hasSize(layout.rooms.size());
            assertThat(layout.rooms.size()).as("seed %d: rooms", seed).isBetween(10, SpikeScene.ROOMS);
        }
    }

    @Test
    void roomStatesRoundTrip() {
        String v = RoomStates.encode(0b1011, 0b1100_0001, 3);
        assertThat(RoomStates.doors(v)).isEqualTo(0b1011);
        assertThat(RoomStates.props(v)).isEqualTo(0b1100_0001);
    }
}
