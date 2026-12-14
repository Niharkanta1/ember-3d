package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The dev launcher's scripted walk (F3-043, F3-044; {@code --walk <rooms>}): visits rooms in breadth-first order from sector
 * (0, 0)'s safe room, through doors and across exits, by moving the player to the middle of each next room in a
 * straight line at {@code speed} m/s (through walls; the scene takes the player's {@code Mover} away), or at once
 * when the speed is 0 (tests); kills what a fight spawns ({@link #FIGHT_SECONDS} after arriving when moving), and breaks the first barrels it meets so the save has
 * removed props. Used for the exit gate's measurements.
 */
final class WorldWalk {

    /** Seconds a room may take (loading, a fight) before the walk gives up on it. */
    static final float ROOM_SECONDS = 12f;
    /** Rooms in which the walk breaks one barrel. */
    static final int BARRELS = 6;

    private record Target(int sx, int sz, int room) {
    }

    private final SectorGenerator generator;
    private final long seed;
    private final int rooms;
    private final float speed;
    private final Vector3 goal = new Vector3();
    private final ArrayDeque<Target> queue = new ArrayDeque<>();
    private final Set<Target> queued = new HashSet<>();
    private final Map<Long, SectorLayout> layouts = new HashMap<>();
    private final Vector3 at = new Vector3();
    private Target target;
    private float seconds;
    /** When moving, enemies live this long in a room before the walk kills them: fights render and think. */
    static final float FIGHT_SECONDS = 2f;
    private int done;
    private int skipped;
    private int barrels;
    private boolean finished;

    WorldWalk(SectorGenerator generator, long seed, int rooms, float speed) {
        this.generator = generator;
        this.seed = seed;
        this.rooms = rooms;
        this.speed = speed;
        push(new Target(0, 0, layout(0, 0).safeRoom()));
    }

    boolean finished() {
        return finished;
    }

    int done() {
        return done;
    }

    int skipped() {
        return skipped;
    }

    /**
     * One frame. Moves the player on once the current room is visited and its fight is over; kills hostiles and
     * breaks a barrel meanwhile.
     */
    void update(World world, HealthSystem health, WorldState state, boolean inFight, int player, float delta) {
        if (finished) {
            return;
        }
        if (target != null && !arrived(world, player, delta)) {
            return;
        }
        if (target != null) {
            seconds += delta;
            boolean visited = state.isVisited(target.sx, target.sz, target.room);
            if (speed <= 0f || seconds >= FIGHT_SECONDS) {
                killHostiles(world, health, player);
            }
            if (visited && !inFight) {
                breakBarrel(world, health, player);
                done++;
                target = null;
            } else if (seconds > ROOM_SECONDS) {
                skipped++;
                target = null;
            } else {
                return;
            }
        }
        if (done >= rooms || queue.isEmpty()) {
            finished = true;
            return;
        }
        target = queue.poll();
        seconds = 0f;
        SectorLayout l = layout(target.sx, target.sz);
        middle(l, target.room, ShooterGame.CELL, goal);
        if (speed <= 0f) {
            world.get(player, dev.ember3d.ecs.Transform.class).teleport(goal.x, 0f, goal.z);
        }
        for (SectorLayout.Connection c : l.connections()) {
            if (c.roomA() == target.room) {
                push(new Target(target.sx, target.sz, c.roomB()));
            } else if (c.roomB() == target.room) {
                push(new Target(target.sx, target.sz, c.roomA()));
            }
        }
        for (SectorLayout.Exit x : l.exits()) {
            if (x.room() == target.room) {
                SectorLayout n = layout(x.neighbourX(), x.neighbourZ());
                push(new Target(x.neighbourX(), x.neighbourZ(), n.exits().get(RoomGrid.opposite(x.side())).room()));
            }
        }
    }

    /** Moves the player towards the goal; true once there. */
    private boolean arrived(World world, int player, float delta) {
        if (speed <= 0f) {
            return true;
        }
        dev.ember3d.ecs.Transform t = world.get(player, dev.ember3d.ecs.Transform.class);
        float dx = goal.x - t.position.x;
        float dz = goal.z - t.position.z;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        float step = speed * delta;
        if (d <= step) {
            t.teleport(goal.x, 0f, goal.z);
            return true;
        }
        t.teleport(t.position.x + dx / d * step, 0f, t.position.z + dz / d * step);
        return false;
    }

    private void killHostiles(World world, HealthSystem health, int player) {
        int[] all = world.family(Health.class, Team.class).entities().items;
        int n = world.family(Health.class, Team.class).entities().size;
        for (int i = 0; i < n; i++) {
            int e = all[i];
            if (e != player && world.get(e, Team.class).id == RunScene.TEAM_ENEMY && !world.get(e, Health.class).dead) {
                health.kill(e, player);
            }
        }
    }

    private void breakBarrel(World world, HealthSystem health, int player) {
        if (barrels >= BARRELS) {
            return;
        }
        world.transforms().getWorldPosition(player, at);
        float px = at.x;
        float pz = at.z;
        int[] all = world.family(Health.class).entities().items;
        int n = world.family(Health.class).entities().size;
        for (int i = 0; i < n; i++) {
            int e = all[i];
            if (world.has(e, Team.class) || world.get(e, Health.class).dead) {
                continue;
            }
            world.transforms().getWorldPosition(e, at);
            if (Math.abs(at.x - px) < ShooterGame.CELL && Math.abs(at.z - pz) < ShooterGame.CELL) {
                health.kill(e, player);
                barrels++;
                return;
            }
        }
    }

    private void push(Target t) {
        if (queued.add(t)) {
            queue.add(t);
        }
    }

    private SectorLayout layout(int sx, int sz) {
        return layouts.computeIfAbsent(((long) sx << 32) | (sz & 0xffffffffL), k -> generator.generate(seed, sx, sz));
    }

    /** The middle of a room's footprint at floor height. */
    static Vector3 middle(SectorLayout layout, int room, float cell, Vector3 out) {
        int[] b = bounds(layout, room, new int[4]);
        return out.set((b[0] + b[2]) * cell / 2f, 0f, (b[1] + b[3]) * cell / 2f);
    }

    /** A room's footprint in world cells: min x, min z, max x, max z (inclusive). */
    static int[] bounds(SectorLayout layout, int room, int[] out) {
        SectorLayout.Room r = layout.room(room);
        out[0] = Integer.MAX_VALUE;
        out[1] = Integer.MAX_VALUE;
        out[2] = Integer.MIN_VALUE;
        out[3] = Integer.MIN_VALUE;
        for (int c = 0; c < 4; c++) {
            int i = (c & 1) == 0 ? 0 : r.module().width() - 1;
            int j = (c & 2) == 0 ? 0 : r.module().depth() - 1;
            int x = layout.worldCellX(r) + RoomGrid.turnX(i, j, r.turns());
            int z = layout.worldCellZ(r) + RoomGrid.turnZ(i, j, r.turns());
            out[0] = Math.min(out[0], x);
            out[1] = Math.min(out[1], z);
            out[2] = Math.max(out[2], x);
            out[3] = Math.max(out[3], z);
        }
        return out;
    }
}
