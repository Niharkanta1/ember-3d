package dev.ember3d.games.tumble.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.Transform;
import dev.ember3d.games.tumble.player.ValleyPlayer;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.PhysicsCharacters;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A frame of playing makes no garbage (F3-091's per-frame rule): the valley's streaming and the character and physics
 * steps, while the player walks back and forth in areas already made.
 */
class ValleyAllocationTest {

    private final HeadlessValley h;
    private ValleyWorld valley;

    ValleyAllocationTest() throws Exception {
        h = new HeadlessValley();
    }

    @AfterEach
    void close() {
        if (valley != null) {
            valley.dispose();
        }
        h.close();
    }

    @Test
    void walkingInMadeAreasAllocatesNothing() {
        valley = h.valley(7L);
        h.world.addSystem(new CharacterControllerSystem(h.world, h.events, new PhysicsCharacters(h.physics)));
        h.addPhysics();
        Vector3 at = valley.start(new Vector3());
        valley.prime(at.x, at.z);
        valley.start(at);
        // the safe place's middle and a point 8 m south of it, inside the start place
        FloatArray points = new FloatArray(new float[] {at.x, at.z - 8f, at.x, at.z});
        ValleyRoute back = forth(points);
        int player = ValleyPlayer.spawn(h.world, h.prefabs, at.x, at.y, at.z);
        Intent intent = h.world.add(player, new Intent());
        Transform t = h.world.get(player, Transform.class);
        CharacterController c = h.world.get(player, CharacterController.class);
        RouteWalker walker = new RouteWalker(back);
        for (int i = 0; i < 600; i++) {   // warm: caches, pools, the JIT
            frame(walker, t, c, intent);
        }
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long least = Long.MAX_VALUE;
        for (int round = 0; round < 3; round++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 120; i++) {
                frame(walker, t, c, intent);
            }
            least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
        }
        // anything made each frame would be 1.9 kB or more (16 bytes at the least, 120 times)
        assertThat(least).as("bytes allocated in 120 frames").isLessThan(256L);
    }

    /** One frame; a walker that has arrived starts over. */
    private void frame(RouteWalker walker, Transform t, CharacterController c, Intent intent) {
        if (walker.arrived()) {
            walker.restart();
        }
        valley.update(t.position.x, t.position.z);
        walker.steer(t.position, c, intent, RouteWalker.STEP);
        h.step();
    }

    private ValleyRoute forth(FloatArray points) {
        return ValleyRoute.of(new IntArray(new int[] {valley.layout().safeRoom()}), points);
    }
}
