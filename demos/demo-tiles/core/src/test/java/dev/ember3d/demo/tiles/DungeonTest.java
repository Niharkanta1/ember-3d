package dev.ember3d.demo.tiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.DungeonBuild;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.testing.Workers;
import dev.ember3d.tiles.TileMap;
import dev.ember3d.tiles.TileSide;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Dungeons of the crypt's rules, built and played without a window (F3-111, criteria 2 to 4). */
class DungeonTest extends HeadlessTiles {

    private DungeonPlay play;

    DungeonTest() throws Exception {
    }

    @AfterEach
    void close() {
        world.clear();
        if (play != null) {
            play.dispose();
        }
    }

    private void begin(long seed) throws InterruptedException {
        play = new DungeonPlay(world, assets, prefabs, events, DungeonPlay.layout(assets, DungeonPlay.RULES, seed));
        for (int i = 0; !play.load(System.nanoTime() + 2_000_000L); i++) {
            assertThat(i).isLessThan(8000);
            Thread.sleep(2);
        }
        Workers.first();
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
        play.update(1f / 60f);
    }

    private void removeGuards() {
        for (int i = 0; i < play.guards.size; i++) {
            world.destroy(play.guards.get(i));
        }
    }

    /** The phone writes the same number (criterion 2). */
    @Test
    void theFirstDungeonsAreTheOnesOfThePhone() {
        assertThat(DungeonGenerator.VERSION).isEqualTo(1);
        assertThat(String.format("%016x", DungeonScene.golden(DungeonPlay.generator(assets))))
                .isEqualTo("c03ca61c9615e0ec");
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, 3L, 4L})
    void aDungeonIsPlayedFromStartToBoss(long seed) throws InterruptedException {
        begin(seed);
        removeGuards();
        DungeonLayout.Room boss = play.layout.room(play.build.room("boss"));
        DungeonLayout.Door gate = play.layout.doorsOf(boss.index()).get(0);
        int beforeX = gate.x() + RoomGrid.stepX(gate.side());
        int beforeZ = gate.z() + RoomGrid.stepZ(gate.side());

        if (seed == 1) {   // the gate holds without the key
            world.get(play.player, Transform.class).teleport(play.build.cell(beforeX, beforeZ, gate.storey(),
                    new Vector3()));
            assertThat(walk(play.build.cell(gate.x(), gate.z(), gate.storey(), new Vector3()))).isFalse();
            assertThat(play.told).isEqualTo("Locked: it needs key.boss");
            assertThat(play.won).isFalse();
            world.get(play.player, Transform.class).teleport(play.build.middle(play.layout.start(),
                    new Vector3()));
        }
        DungeonLayout.Key key = play.layout.keys().get(0);
        follow("the key of " + seed, key.x(), key.z(), play.layout.room(key.room()).storey());
        assertThat(play.held).containsExactly("key.boss");
        follow("the gate of " + seed, beforeX, beforeZ, gate.storey());
        for (int i = 0; i < 60; i++) {
            step();
        }
        assertThat(world.get(play.build.door(gate), Door.class).open).isTrue();
        follow("the boss of " + seed, boss.middleX(), boss.middleZ(), boss.storey());
        assertThat(play.won).isTrue();
        assertThat(at(play.player).y).isBetween(boss.storey() * 3f - 0.1f, boss.storey() * 3f + 0.1f);

        int side = 0;
        while (play.layout.edge(edgeX(boss, side), edgeZ(boss, side), side, boss.storey()) == DungeonLayout.Edge.DOOR) {
            side++;
        }
        Vector3 beyond = play.build.cell(boss.middleX() + RoomGrid.stepX(side) * boss.width(), boss.middleZ()
                + RoomGrid.stepZ(side)
                * boss.depth(), boss.storey(), new Vector3());
        assertThat(walk(beyond)).as("the wall stops the player").isFalse();
        assertThat(roomOf(play.player)).isEqualTo(boss.index());
    }

    /** The cell at the wall of that side, in line with the room's middle. */
    private static int edgeX(DungeonLayout.Room room, int side) {
        return side == RoomGrid.PLUS_X ? room.x() + room.width() - 1 : side == RoomGrid.MINUS_X ? room.x()
                : room.middleX();
    }

    private static int edgeZ(DungeonLayout.Room room, int side) {
        return side == RoomGrid.PLUS_Z ? room.z() + room.depth() - 1 : side == RoomGrid.MINUS_Z ? room.z()
                : room.middleZ();
    }

    /** Walks along the cells of the layout. */
    private void follow(String what, int x, int z, int storey) {
        for (int[] cell : way(x, z, storey)) {
            assertThat(walk(play.build.cell(cell[0], cell[1], cell[2], new Vector3())))
                    .as("to " + what + ", at " + Arrays.toString(cell) + ", from " + at(play.player)).isTrue();
        }
    }

    private List<int[]> way(int x, int z, int storey) {
        DungeonLayout l = play.layout;
        int w = l.width();
        int d = l.depth();
        Vector3 here = at(play.player);
        int first = (play.build.tiles().storey(here.y + 0.5f) * d + play.build.tiles().cellZ(here.x, here.z)) * w
                + play.build.tiles().cellX(here.x, here.z);
        int[] from = new int[w * d * l.storeys()];
        Arrays.fill(from, -1);
        for (DungeonLayout.Content each : l.contents()) {   // round what stands there
            from[(l.room(each.room()).storey() * d + each.z()) * w + each.x()] = -2;
        }
        from[(storey * d + z) * w + x] = -1;
        from[first] = first;
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(first));
        while (!queue.isEmpty()) {
            int at = queue.remove();
            int s = at / (w * d);
            int cx = at % w;
            int cz = at / w % d;
            List<Integer> next = new ArrayList<>();
            for (int side = 0; side < 4; side++) {
                int nx = cx + RoomGrid.stepX(side);
                int nz = cz + RoomGrid.stepZ(side);
                if (l.at(nx, nz, s) != DungeonLayout.NOTHING && l.edge(cx, cz, side, s) != DungeonLayout.Edge.WALL) {
                    next.add((s * d + nz) * w + nx);
                }
            }
            if (l.at(cx, cz, s) < 0) {
                next.add(((l.stairs().get(-1 - l.at(cx, cz, s)).storey() == s ? s + 1 : s - 1) * d + cz) * w + cx);
            }
            for (int each : next) {
                if (from[each] == -1) {
                    from[each] = at;
                    queue.add(each);
                }
            }
        }
        List<int[]> out = new ArrayList<>();
        for (int at = (storey * d + z) * w + x; at != first; at = from[at]) {
            assertThat(from[at]).isNotNegative();
            out.add(0, new int[] {at % w, at / w % d, at / (w * d)});
        }
        return out;
    }

    /** Straight; false when it does not get there. */
    private boolean walk(Vector3 to) {
        CharacterController walker = world.get(play.player, CharacterController.class);
        for (int i = 0; i < 200; i++) {
            float dx = to.x - at(play.player).x;
            float dz = to.z - at(play.player).z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (away < 0.15f) {
                walker.moveX = 0f;
                walker.moveZ = 0f;
                return true;
            }
            float part = Math.min(1f, away * 4f) / away;
            walker.moveX = dx * part;
            walker.moveZ = dz * part;
            step();
        }
        walker.moveX = 0f;
        walker.moveZ = 0f;
        return false;
    }

    @Test
    void guardsWalkFromRoomToRoomButNotThroughTheGate() throws InterruptedException {
        begin(1);
        world.get(play.player, Transform.class).teleport(-50f, 0f, -50f);   // out of their sight
        world.remove(play.player, CharacterController.class);
        int[] rooms = new int[play.guards.size];
        assertThat(rooms.length).isGreaterThan(1);
        int boss = play.build.room("boss");
        boolean[] seen = new boolean[play.layout.rooms().size()];
        for (int i = 0; i < 60 * 60; i++) {
            step();
            for (int g = 0; g < rooms.length; g++) {
                int room = roomOf(play.guards.get(g));
                if (i == 0) {
                    rooms[g] = room;
                } else if (rooms[g] == boss) {
                    assertThat(room).as("the boss's guard is locked in").isEqualTo(boss);
                } else {
                    assertThat(room).isNotEqualTo(boss);
                    seen[Math.max(0, room)] |= room >= 0 && room != rooms[g];
                }
            }
        }
        int count = 0;
        for (boolean each : seen) {
            count += each ? 1 : 0;
        }
        assertThat(count).as("other rooms that guards came to").isGreaterThan(2);
    }

    private int roomOf(int entity) {
        TileMap tiles = play.build.tiles();
        Vector3 at = at(entity);
        return play.layout.roomAt(tiles.cellX(at.x, at.z), tiles.cellZ(at.x, at.z), tiles.storey(at.y + 0.5f));
    }

    /** Criterion 4, moved and turned as a whole. */
    @Test
    void aRoomMadeByHandStandsAtItsDoor() {
        DungeonLayout layout = DungeonPlay.generator(assets).generate(4L);
        Matrix4 placement = new Matrix4().setToTranslation(100f, 5f, -40f).rotate(Vector3.Y, 90f);
        DungeonBuild build = new DungeonBuilder(assets, prefabs).begin(world, layout, placement);
        int calls = 0;
        while (!build.step(0L)) {
            calls++;
        }
        assertThat(calls).isGreaterThan(20);
        assertThat(build.levels()).hasSize(1);
        DungeonLayout.Room room = layout.room(build.room("vault"));
        DungeonLayout.Door door = layout.doorsOf(room.index()).get(0);
        Vector3 inside = build.cell(door.x(), door.z(), door.storey(), new Vector3());
        Vector3 before = build.cell(door.x() + RoomGrid.stepX(door.side()), door.z() + RoomGrid.stepZ(door.side()),
                door.storey(), new Vector3());
        Vector3 socket = at(build.levels().get(0).find("way-in"));
        assertThat(socket.dst(inside.cpy().lerp(before, 0.5f))).as(socket + " between " + inside + " and " + before)
                .isLessThan(0.01f);
        TileMap own = build.levels().get(0).tileMaps().iterator().next();
        assertThat(own.floor(own.cellX(inside.x, inside.z), own.cellZ(inside.x, inside.z), 0)).isNotZero();
        assertThat(own.wall(3, 4, TileSide.PLUS_Z, 0)).as("open where the door is").isZero();
        assertThat(build.tiles().floor(door.x(), door.z(), door.storey())).as("no floor twice").isZero();
        assertThat(build.tiles().wall(door.x(), door.z(), TileSide.values()[door.side()], door.storey())).isNotZero();

        build.unload();
        int left = 0;
        for (int i = 0; i < 4000; i++) {
            left += world.isAlive(i) && world.has(i, Transform.class) ? 1 : 0;
        }
        assertThat(left).isZero();
        assertThatThrownBy(() -> build.step(0L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void whatTheSetLacksIsSaidAtOnce() {
        String text = assets.get("dungeon.crypt", JsonValue.class).toJson(JsonWriter.OutputType.json)
                .replace("tileset.stone\"", "tileset.stone\",\"door\":\"arch\",\"stairs\":\"steps\"")
                .replace("prefab.barrel", "prefab.keg");
        DungeonRules rules = DungeonRules.parse(new JsonReader().parse(text), "dungeon.wrong");
        DungeonLayout layout = new DungeonGenerator(rules, new RoomModules(assets, 2f)).generate(1L);
        assertThatThrownBy(() -> new DungeonBuilder(assets, prefabs).begin(world, layout, null))
                .isInstanceOf(ProcgenException.class).hasMessageContaining("steps").hasMessageContaining("prefab.keg");
        String shorter = assets.get("dungeon.crypt", JsonValue.class)
                .toJson(JsonWriter.OutputType.json).replace("\"length\":2", "\"length\":3");
        DungeonLayout longer = new DungeonGenerator(DungeonRules.parse(new JsonReader().parse(shorter), "dungeon.long"),
                new RoomModules(assets, 2f)).generate(1L);
        assertThatThrownBy(() -> new DungeonBuilder(assets, prefabs).begin(world, longer, null))
                .hasMessageContaining("2 cells long");
    }
}
