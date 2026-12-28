package dev.ember3d.games.tumble.enemy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.sun.management.ThreadMXBean;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What enemies cost (F3-092 criterion 5 and the per-frame rule), headless in the safe place of seed 7 with the player
 * walking to and fro among them and taking no damage: their senses, brains, swarm steering, walking grid, armour and
 * characters with physics. Bombs are prefabs made when thrown, so the garbage check has no Lobbers; the timing has the
 * full 24 of GD3-002's limit. The phone's figure is measured on the phone (F3-094).
 */
class EnemyCostTest {

    private HeadlessFight f;
    private Intent walk;
    private int frame;

    private void begin(int scuttlers, int lobbers, int bruisers) throws Exception {
        f = new HeadlessFight(7L);
        Health h = f.health(f.player);
        h.damageMultiplier = 0;   // no hits: Damaged events are records, made when someone is hurt
        walk = f.h.world.has(f.player, Intent.class) ? f.h.world.get(f.player, Intent.class)
                : f.h.world.add(f.player, new Intent());
        Vector3 middle = f.start(16f, 0f, 16f);
        f.putPlayer(middle);
        String[] kinds = new String[scuttlers + lobbers + bruisers];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = i < scuttlers ? "scuttler" : i < scuttlers + lobbers ? "lobber" : "bruiser";
        }
        for (int i = 0; i < kinds.length; i++) {
            float angle = i * MathUtils.PI2 / kinds.length;
            f.spawn(kinds[i], new Vector3(middle.x + 11f * MathUtils.cos(angle), middle.y,
                    middle.z + 11f * MathUtils.sin(angle)));
        }
        f.step();
    }

    @AfterEach
    void close() {
        if (f != null) {
            f.close();
        }
    }

    @Test
    void twentyFourEnemiesFightingMakeNoGarbage() throws Exception {
        begin(18, 0, 6);
        for (int i = 0; i < 900; i++) {   // warm: caches, pools, the paths' arrays, the JIT
            frame();
        }
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long least = Long.MAX_VALUE;
        for (int round = 0; round < 3; round++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 120; i++) {
                frame();
            }
            least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
        }
        System.out.println("24 enemies: " + least + " bytes in 120 frames, alive " + f.enemies.fights().alive());
        assertThat(f.enemies.fights().alive()).isEqualTo(24);
        assertThat(least).as("bytes allocated in 120 frames").isLessThan(256L);
    }

    @Test
    @Tag("timing")
    void twentyFourEnemiesCostLittleOnDesktop() throws Exception {
        begin(12, 6, 6);
        for (int i = 0; i < 900; i++) {
            frame();
        }
        long[] nanos = new long[600];
        for (int i = 0; i < nanos.length; i++) {
            long t = System.nanoTime();
            frame();
            nanos[i] = System.nanoTime() - t;
        }
        java.util.Arrays.sort(nanos);
        double median = nanos[nanos.length / 2] / 1e6;
        double worst = nanos[nanos.length - 1] / 1e6;
        System.out.println("24 enemies (12 Scuttlers, 6 Lobbers, 6 Bruisers): a frame with physics median "
                + median + " ms, 95th " + nanos[nanos.length * 95 / 100] / 1e6 + " ms, worst " + worst + " ms");
        assertThat(median).as("median ms a frame on desktop, headless").isLessThan(4.0);
    }

    /** One frame; the player walks east and west across the middle, 2 s each way. */
    private void frame() {
        walk.moveX = (frame++ / 120) % 2 == 0 ? 1f : -1f;
        walk.moveZ = 0f;
        f.step();
    }
}
