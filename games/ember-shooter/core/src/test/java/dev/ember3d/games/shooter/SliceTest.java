package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.KeyTaken;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Phase 4's gate, scripted (F3-053 criterion 5): the whole first sector from a new world to the Warden's defeat, room
 * by room from shallow to deep, with the enemies thinking and shooting. The player is put into each room and does not
 * die; enemies are killed a moment after they appear, and the Warden in steps through its phases.
 */
class SliceTest {

    static final long[] SEEDS = {7, 21, 1234};

    @Test
    void theSectorPlaysFromANewWorldToTheWardensDefeat() {
        for (long seed : SEEDS) {
            play(seed);
        }
    }

    private void play(long seed) {
        String as = "seed " + seed;
        HeadlessRun run = new HeadlessRun(seed, null);
        run.addThinkingCombat();
        Health h = run.world.get(run.player, Health.class);   // outlives everything
        h.max = 1_000_000;
        h.current = 1_000_000;
        int[] hits = new int[2];
        run.events.on(Damaged.class, e -> {
            if (e.source() != run.player) {
                Team team = run.world.get(e.target(), Team.class);   // a barrel in the line of fire has none
                if (e.target() == run.player) {
                    hits[0]++;
                } else if (team != null && team.id == RunScene.TEAM_ENEMY) {
                    hits[1]++;
                }
            }
        });
        List<KeyTaken> keys = new ArrayList<>();
        List<WardenPhase> phases = new ArrayList<>();
        run.events.on(KeyTaken.class, keys::add);
        run.events.on(WardenPhase.class, phases::add);
        SectorLayout l = run.generator.generate(seed, 0, 0);
        List<SectorLayout.Room> order = new ArrayList<>();
        int boss = -1;
        for (int r = 0; r < l.roomCount(); r++) {
            if (l.room(r).role().equals("boss")) {
                boss = r;
            } else {
                order.add(l.room(r));
            }
        }
        order.sort(Comparator.comparingInt(SectorLayout.Room::depth));
        assertThat(run.rules.wardenDefeated()).as(as).isFalse();
        for (SectorLayout.Room room : order) {
            go(run, WorldWalk.middle(l, room.index(), ShooterGame.CELL, new Vector3()));
            clear(run, l, room.index(), as);
        }
        assertThat(keys).as(as + ": the boss key lay on the way").hasSize(1);
        assertThat(exit(run, l).lock).as(as).isEqualTo(RunRules.EXIT_LOCK);

        go(run, Warden.doorway(l, ShooterGame.CELL, new Vector3()));
        frames(run, 60);
        assertThat(run.warden.alive()).as(as).isTrue();
        for (int shots = 0; run.warden.alive() && shots < 200; shots++) {
            run.health.damage(run.warden.entity(), 10, run.player, 0f, 0f, 0f);
            frames(run, 10);
        }
        assertThat(run.rules.wardenDefeated()).as(as).isTrue();
        clear(run, l, boss, as);
        assertThat(phases).as(as + ": phases 2 and 3").hasSize(2);
        assertThat(exit(run, l).lock).as(as + ": the way out").isNull();
        assertThat(hits[0]).as(as + ": the enemies fought back").isPositive();
        assertThat(hits[1]).as(as + ": but not among themselves").isZero();
        assertThat(run.totals.fights).as(as).isPositive();

        SaveStore saves = new FileSaveStore(new MemorySaveFiles(), ShooterGame.SLOTS, 1, () -> 1_000L);
        int bytes = RunSave.write(saves, 1, run.state, run.flags, 0, 0, run.map.visitedRooms(), 900f, run.carry());
        assertThat(bytes).as(as).isBetween(1, 8 * 1024);
        assertThat(RunSave.read(saves, 1).summary()).as(as).endsWith(", Warden defeated");
    }

    static void go(HeadlessRun run, Vector3 at) {
        run.world.get(run.player, Transform.class).teleport(at.x, 0f, at.z);
        run.streamer.prime(at.x, at.z);
        frames(run, 5);
    }

    static void frames(HeadlessRun run, int n) {
        for (int i = 0; i < n; i++) {
            run.frame();
        }
    }

    /** Fights until the room is cleared; what spawns lives for a second. */
    static void clear(HeadlessRun run, SectorLayout l, int room, String as) {
        for (int second = 0; second < 40 && !run.state.isCleared(l, room); second++) {
            frames(run, 60);
            IntArray all = new IntArray(run.world.family(Health.class, Team.class).entities());
            for (int i = 0; i < all.size; i++) {
                int e = all.get(i);
                if (run.world.isAlive(e) && run.world.get(e, Team.class).id == RunScene.TEAM_ENEMY) {
                    run.health.kill(e, run.player);
                }
            }
            frames(run, 2);
        }
        assertThat(run.state.isCleared(l, room)).as(as + " room " + l.roomKey(room) + " depth " + l.room(room).depth())
                .isTrue();
    }

    /** The first exit's door, its room loaded. */
    static Door exit(HeadlessRun run, SectorLayout l) {
        SectorLayout.Exit x = l.exits().get(0);
        Vector3 at = WorldWalk.middle(l, x.room(), ShooterGame.CELL, new Vector3());
        run.streamer.prime(at.x, at.z);
        int piece = run.streamer.piece(run.streamer.layout(0, 0), x.room(), x.socket());
        assertThat(piece).isNotEqualTo(World.NONE);
        return run.world.get(piece, Door.class);
    }
}
