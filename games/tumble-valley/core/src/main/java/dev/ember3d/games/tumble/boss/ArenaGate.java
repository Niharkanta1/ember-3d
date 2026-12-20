package dev.ember3d.games.tumble.boss;

import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.enemy.GateBarriers;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.save.WorldFlags;
import java.util.Objects;

/**
 * The locked gates of the Foreman's arena (F3-093, F3-038's keys): barriers stand across them until the salvager comes
 * near one carrying a gate key, which opens them for good (the flag {@link #OPEN}, saved with the world).
 */
public final class ArenaGate {

    /** The world flag of an opened arena. */
    public static final String OPEN = "valley.arena.open";
    /** How near a gate the salvager must come with the key, metres. */
    public static final float REACH = 6f;

    /** What {@link #update} found. */
    public enum State {
        OPEN,
        /** Locked, the salvager far from its gates. */
        LOCKED,
        /** Locked, the salvager at a gate without a key. */
        NEEDS_KEY,
        /** Opened by the key this frame. */
        OPENED
    }

    private final WorldFlags flags;
    private final String key;
    private final AreaPlan arena;
    private final GateBarriers barriers;

    /** @param key the item that opens it */
    public ArenaGate(World world, ValleyWorld valley, WorldFlags flags, String key, float barrierHeight) {
        this.flags = Objects.requireNonNull(flags, "flags");
        this.key = Objects.requireNonNull(key, "key");
        arena = valley.rule().plan(valley.layout(), valley.bossRoom());
        // the ground outside the arena may not be made yet: then the barrier stands at the gate's height
        barriers = new GateBarriers(world, (x, z) -> {
            float h = valley.ground().heightAt(x, z);
            return Float.isNaN(h) ? Float.MAX_VALUE : h;
        }, barrierHeight);
        if (!isOpen()) {
            barriers.close(arena);
        }
    }

    public boolean isOpen() {
        return flags.getBool(OPEN, false);
    }

    /** Opens the gates without a key (the dev walk). */
    public void unlock() {
        flags.set(OPEN, true);
        barriers.open();
    }

    /** Looks at the salvager at (x, z) with that inventory; uses the key at a gate. */
    public State update(float x, float z, Inventory inventory) {
        if (isOpen()) {
            return State.OPEN;
        }
        if (!nearGate(x, z)) {
            return State.LOCKED;
        }
        if (inventory == null || !inventory.has(key, 1)) {
            return State.NEEDS_KEY;
        }
        inventory.remove(key, 1);
        unlock();
        return State.OPENED;
    }

    /** The barriers standing (tests). */
    public int barriers() {
        return barriers.count();
    }

    private boolean nearGate(float x, float z) {
        for (AreaPlan.Gate g : arena.gates()) {
            float dx = g.xMm() / 1000f - x;
            float dz = g.zMm() / 1000f - z;
            if (dx * dx + dz * dz < REACH * REACH) {
                return true;
            }
        }
        return false;
    }
}
