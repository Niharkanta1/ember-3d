package dev.ember3d.demo.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.RoomLoaded;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.navgrid.FlowField;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Enemies find their way in the demo's real rooms (F3-177): from every spawner to every door, round a row of crates,
 * and through a door only when it is open.
 */
class RoomWaysTest {

    static final int ROOMS = 200;
    /** Thirty chasers a metre apart stand no nearer than this around the player, metres. */
    static final float THERE = 4.5f;

    @Test
    void inTwoHundredRoomsEverySpawnerHasAWayToEveryDoorThatIsOpen() {
        int rooms = 0;
        int ways = 0;
        List<String> faults = new ArrayList<>();
        for (long seed = 1; rooms < ROOMS; seed++) {
            HeadlessWorld game = new HeadlessWorld(seed, null);
            SectorLayout layout = game.streamer.layout(0, 0);
            List<IntArray> spawners = new ArrayList<>();
            for (int r = 0; r < layout.roomCount(); r++) {
                spawners.add(new IntArray());
            }
            game.events.on(RoomLoaded.class, e -> {
                if (e.layout().sectorX() == 0 && e.layout().sectorZ() == 0) {
                    spawners.get(e.room()).addAll(e.entities());
                }
            });
            game.streamer.unloadAll();
            for (int r = 0; r < layout.roomCount() && rooms < ROOMS; r++, rooms++) {
                SectorLayout.Room room = layout.room(r);
                Vector3 middle = WorldWalk.middle(layout, r, WorldDemo.CELL, new Vector3());
                game.streamer.prime(middle.x, middle.z);
                SectorLayout now = game.streamer.layout(0, 0);
                IntArray doors = doors(game, now, r);
                for (int i = 0; i < doors.size; i++) {
                    game.world.get(doors.get(i), Transform.class).position.y = -3f;
                }
                game.nav.updateAll(middle.x, middle.z);
                settle(game, middle);
                for (int i = 0; i < doors.size; i++) {
                    Vector3 door = at(game.world, doors.get(i));
                    FlowField way = new FlowField(game.nav.grid());
                    way.setGoal(door.x, door.z);
                    way.update();
                    IntArray entities = spawners.get(r);
                    for (int k = 0; k < entities.size; k++) {
                        int e = entities.get(k);
                        if (game.world.isAlive(e) && game.world.has(e, Spawner.class)) {
                            Vector3 from = at(game.world, e);
                            ways++;
                            if (!way.reachable(from.x, from.z)) {
                                faults.add("seed " + seed + ", " + room.module().asset() + ", "
                                        + game.world.name(e) + " to " + door);
                            }
                        }
                    }
                }
            }
        }
        assertThat(faults).as("of " + ways + " ways").isEmpty();
        assertThat(ways).isGreaterThan(ROOMS);
    }

    @Test
    void thirtyChasersComeRoundARowOfCratesInTwiceTheTimeOfTheStraightWay() {
        int straight = fight(false);
        int round = fight(true);
        assertThat(round).as("frames round the crates; straight on " + straight).isBetween(straight, 2 * straight);
    }

    /** Frames until all thirty are with the player, from one side of a yard to the other. */
    private static int fight(boolean crates) {
        Yard y = new Yard();
        for (int i = 0; crates && i < 11; i++) {
            y.game.prefabs.spawn(y.world, "prefab.crate", y.middle.x - 6f + i * 1.2f, 0f, y.middle.z);
        }
        y.start(y.middle.x, y.middle.z + 8f);
        IntArray chasers = new IntArray();
        for (int i = 0; i < 30; i++) {
            chasers.add(y.chaser(y.middle.x - 4.5f + i % 10, y.middle.z - 9f + i / 10));
        }
        for (int frame = 1; frame <= 1200; frame++) {
            y.frame();
            boolean all = true;
            for (int i = 0; i < chasers.size && all; i++) {
                all = at(y.world, chasers.get(i)).dst(at(y.world, y.game.player)) < THERE;
            }
            if (all) {
                return frame;
            }
        }
        throw new AssertionError("not all chasers came" + (crates ? " round the crates" : ""));
    }

    @Test
    void nobodyGoesThroughAShutDoorAndAllDoOnceItOpens() {
        Yard y = new Yard();
        IntArray doors = doors(y.game, y.layout, y.room);
        int door = doors.first();
        Vector3 d = at(y.world, door);
        Vector3 in = new Vector3(y.middle).sub(d);
        in.set(Math.abs(d.x - y.middle.x) > 11.5f ? Math.signum(in.x) : 0f, 0f,
                Math.abs(d.x - y.middle.x) > 11.5f ? 0f : Math.signum(in.z));
        Vector3 out = new Vector3(d).mulAdd(in, -5f);
        y.start(out.x, out.z);
        IntArray chasers = new IntArray();
        for (int i = 0; i < 6; i++) {
            chasers.add(y.chaser(d.x + in.x * (3f + i % 3) + in.z * (i / 3), d.z + in.z * (3f + i % 3)
                    + in.x * (i / 3)));
        }
        for (int i = 0; i < 180; i++) {
            y.frame();
            for (int k = 0; k < chasers.size; k++) {
                assertThat(side(y, chasers.get(k), d, in)).as("frame " + i).isPositive();
            }
        }
        y.world.get(door, Door.class).open = true;
        y.world.get(door, Transform.class).position.y = -3f;
        y.world.get(door, Door.class).slide = 3f;
        for (int i = 0; i < 360; i++) {
            y.frame();
        }
        for (int k = 0; k < chasers.size; k++) {
            assertThat(side(y, chasers.get(k), d, in)).as("chaser " + k).isNegative();
        }
    }

    /** Metres on the room's side of a door; negative beyond it. */
    private static float side(Yard y, int e, Vector3 door, Vector3 in) {
        return at(y.world, e).sub(door).dot(in);
    }

    static Vector3 at(World world, int e) {
        return world.transforms().getWorldPosition(e, new Vector3());
    }

    /** A room's pieces that are doors. */
    static IntArray doors(HeadlessWorld game, SectorLayout layout, int room) {
        IntArray out = new IntArray();
        for (int s = 0; s < layout.room(room).module().socketCount(); s++) {
            int piece = game.streamer.piece(layout, room, s);
            if (piece != World.NONE && game.world.has(piece, Door.class)) {
                out.add(piece);
            }
        }
        return out;
    }

    static void settle(HeadlessWorld game, Vector3 middle) {
        for (int i = 0; i < 20; i++) {
            game.nav.update(middle.x, middle.z);
        }
    }

    /** The first yard (24 x 24 m) of seed 7 without its props and spawners, and the systems of a chase. */
    private static final class Yard {
        final HeadlessWorld game = new HeadlessWorld(7, null);
        final World world = game.world;
        final IntArray own = new IntArray();
        SectorLayout layout;
        int room = -1;
        Vector3 middle;

        Yard() {
            Collision collision = new Collision(world, game.events);
            world.addSystem(new PerceptionSystem(world, collision));
            world.addSystem(new SwarmSystem(world, collision, game.nav.grid()).spreadFields());
            world.addSystem(new CharacterSystem(world, game.events, collision));
            world.addSystem(new CollisionSystem(world, collision));
            layout = game.streamer.layout(0, 0);
            for (int r = 0; r < layout.roomCount(); r++) {
                if (layout.room(r).module().asset().equals("room.yard")) {
                    room = r;
                }
            }
            assertThat(room).as("a yard in seed 7").isNotNegative();
            middle = WorldWalk.middle(layout, room, WorldDemo.CELL, new Vector3());
            game.events.on(RoomLoaded.class, e -> {
                if (e.room() == room && e.layout().sectorX() == 0 && e.layout().sectorZ() == 0) {
                    for (int i = 0; i < e.entities().size; i++) {
                        String name = world.name(e.entities().get(i));
                        if (name != null && name.matches("(barrel|crate|block|spawner)-.*")) {
                            own.add(e.entities().get(i));
                        }
                    }
                }
            });
            game.streamer.unloadAll();
            game.streamer.prime(middle.x, middle.z);
            layout = game.streamer.layout(0, 0);
            for (int i = 0; i < own.size; i++) {
                world.destroy(own.get(i));
            }
        }

        void start(float x, float z) {
            world.get(game.player, Transform.class).teleport(x, 0f, z);
            game.nav.updateAll(x, z);
        }

        int chaser(float x, float z) {
            int e = game.prefabs.spawn(world, "prefab.chaser", x, 0f, z);
            world.get(e, Swarm.class).active = true;   // no brains here
            Senses s = world.get(e, Senses.class);
            s.target = game.player;
            s.aware = true;
            return e;
        }

        void frame() {
            Vector3 p = at(world, game.player);
            game.nav.update(p.x, p.z);
            game.loop.frame();
        }
    }
}
