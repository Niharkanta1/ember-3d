package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.WorldMap;
import dev.ember3d.kit.procgen.WorldState;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.SlotState;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * demo-world's criterion 2 and the save budget, carried over (F3-044 criterion 4), headless with the real rooms: walk
 * 50 rooms of seed 7, clearing fights and breaking barrels; save; start a second session from the slot and find the
 * same world. Then the slots: a run saved in slot 2 resumes from slot 2.
 */
class RunSessionTest {

    static final int FRAMES = 60 * 60 * 10;

    @Test
    void aWalkOfFiftyRoomsSavesUnderFourKilobytesAndResumesTheSame() {
        HeadlessRun first = new HeadlessRun(7, null);
        WorldWalk walk = first.walk(50, FRAMES);
        assertThat(walk.finished()).isTrue();
        assertThat(walk.done()).isEqualTo(50);
        assertThat(walk.skipped()).isZero();
        assertThat(first.liveHostiles()).isZero();
        assertThat(first.map.visitedRooms()).isEqualTo(50);
        SaveData slot = first.save();
        int bytes = slot.toJson().length();
        assertThat(bytes).as("save after 50 rooms, bytes").isLessThan(4096);

        List<String> cleared = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        for (String key : first.flags.keys()) {
            String v = first.flags.getString(key, "");
            if (key.matches("s-?\\d+_-?\\d+r\\d+") && (Integer.parseInt(v.split(",")[0], 36) & 2) != 0) {
                cleared.add(key);
            }
            if (key.matches("s-?\\d+_-?\\d+r\\d+") && v.split(",").length > 2 && !v.split(",")[2].equals("0")) {
                removed.add(key);
            }
        }
        assertThat(removed).as("rooms with broken barrels").isNotEmpty();
        List<String> shownBefore = shown(first.map);

        HeadlessRun second = new HeadlessRun(0, SaveData.parse(slot.toJson()));
        assertThat(second.state.seed()).isEqualTo(7);
        assertThat(second.map.visitedRooms()).isEqualTo(50);
        assertThat(shown(second.map)).containsExactlyInAnyOrderElementsOf(shownBefore);
        for (String key : cleared) {
            String[] p = key.substring(1).split("[_r]");
            SectorLayout l = second.generator.generate(7, Integer.parseInt(p[0]), Integer.parseInt(p[1]));
            assertThat(second.state.isCleared(l, Integer.parseInt(p[2]))).as(key).isTrue();
        }
        // a room with a broken barrel: load it and count its live barrels against a fresh world's
        String key = removed.get(0);
        String[] p = key.substring(1).split("[_r]");
        int sx = Integer.parseInt(p[0]);
        int sz = Integer.parseInt(p[1]);
        int room = Integer.parseInt(p[2]);
        HeadlessRun fresh = new HeadlessRun(7, null);
        assertThat(barrelsIn(second, sx, sz, room)).isLessThan(barrelsIn(fresh, sx, sz, room));
        // cleared rooms do not fight again: walking into the first cleared fight room spawns nothing
        second.frame();
        assertThat(second.liveHostiles()).isZero();
    }

    /** Props with health and no team (barrels, crates) alive in a room once it has streamed in. */
    static int barrelsIn(HeadlessRun w, int sx, int sz, int room) {
        SectorLayout l = w.generator.generate(7, sx, sz);
        Vector3 at = WorldWalk.middle(l, room, ShooterGame.CELL, new Vector3());
        w.world.get(w.player, dev.ember3d.ecs.Transform.class).teleport(at.x, 0f, at.z);
        w.streamer.prime(at.x, at.z);
        assertThat(w.streamer.isLoaded(sx, sz, room)).isTrue();
        int n = 0;
        IntArray all = w.world.family(Health.class).entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (w.world.has(e, Team.class)) {
                continue;
            }
            Vector3 q = w.world.get(e, dev.ember3d.ecs.Transform.class).position;
            int[] b = WorldWalk.bounds(l, room, new int[4]);
            float half = ShooterGame.CELL / 2f;
            if (q.x >= b[0] * ShooterGame.CELL - half && q.x <= b[2] * ShooterGame.CELL + half
                    && q.z >= b[1] * ShooterGame.CELL - half && q.z <= b[3] * ShooterGame.CELL + half) {
                n++;
            }
        }
        return n;
    }

    static List<String> shown(WorldMap map) {
        List<String> out = new ArrayList<>();
        map.visit(-200, -200, 200, 200, new WorldMap.Visitor() {
            @Override
            public void room(SectorLayout layout, int room, WorldMap.Shown shown, boolean cleared,
                    WorldMap.Mark mark) {
                out.add(layout.roomKey(room) + " " + shown + " " + cleared + " " + mark);
            }

            @Override
            public void door(SectorLayout layout, int room, int socket, int worldCellX, int worldCellZ, int side,
                    WorldMap.DoorKind door) {
                out.add(layout.roomKey(room) + "/" + socket + " " + door);
            }

            @Override
            public void key(SectorLayout layout, int room) {
                out.add(layout.roomKey(room) + " key");
            }
        });
        return out;
    }

    /** F3-044: a walk saved into slot 2 resumes from slot 2; slots 1 and 3 stay empty. */
    @Test
    void aRunSavedInSlotTwoResumesFromSlotTwo() {
        SaveStore saves = new FileSaveStore(new MemorySaveFiles(), ShooterGame.SLOTS, 1, () -> 1_000L);
        HeadlessRun first = new HeadlessRun(7, null);
        first.walk(5, 60 * 60 * 2);
        first.stats().add(Modifier.multiply(ShooterStats.WEAPON_RATE, 0.2f, "upgrade.quick-hands"));
        first.inventory().add(first.loot.items, ShooterLoot.SCRAP, 13);
        first.frame();
        int visited = first.map.visitedRooms();
        assertThat(RunSave.write(saves, 2, first.state, first.flags, 0, 0, visited, 95f, first.stats(),
                first.inventory()))
                .isPositive();

        assertThat(RunSave.read(saves, 1).state()).isEqualTo(SlotState.EMPTY);
        assertThat(RunSave.read(saves, 3).state()).isEqualTo(SlotState.EMPTY);
        RunSave.Slot two = RunSave.read(saves, 2);
        RunScene.Start start = RunScene.Start.resume(two);
        assertThat(start.slot()).isEqualTo(2);
        assertThat(start.playSeconds()).isEqualTo(95f);
        HeadlessRun second = new HeadlessRun(0, start.data());
        assertThat(second.state.seed()).isEqualTo(7);
        assertThat(second.map.visitedRooms()).isEqualTo(visited);
        assertThat(shown(second.map)).containsExactlyInAnyOrderElementsOf(shown(first.map));
        second.stats().load(start.data().child(RunSave.STATS));
        second.frame();
        second.inventory().load(start.data().child(RunSave.INVENTORY), second.loot.items);
        assertThat(second.inventory().count(ShooterLoot.SCRAP)).as("F3-046: scrap comes back (13 plus what the walk picked up)")
                .isEqualTo(first.inventory().count(ShooterLoot.SCRAP)).isGreaterThanOrEqualTo(13);
        assertThat(second.stats().count("upgrade.quick-hands")).as("F3-045: upgrades come back").isEqualTo(1);
        assertThat(second.world.get(second.player, Weapon.class).rate).isCloseTo(7.2f, within(1e-4f));
    }

    @Test
    void resumingTheSaveIsTheSameGenerator() {
        HeadlessRun first = new HeadlessRun(7, null);
        first.walk(3, 60 * 60);
        HeadlessRun second = new HeadlessRun(0, SaveData.parse(first.save().toJson()));
        assertThat(second.state.resume()).isEqualTo(WorldState.Resume.SAME);
    }
}
