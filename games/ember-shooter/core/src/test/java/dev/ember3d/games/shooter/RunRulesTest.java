package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.procgen.Door;
import dev.ember3d.kit.procgen.DoorLocked;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The run's rules (F3-050): the locked way out, what a death costs, the totals, and their save. */
class RunRulesTest {

    final SaveStore saves = new FileSaveStore(new MemorySaveFiles(), ShooterGame.SLOTS, 1, () -> 1_000L);
    final List<DoorLocked> locked = new ArrayList<>();
    HeadlessRun run = start(null);

    HeadlessRun start(RunSave.Slot slot) {
        HeadlessRun r = new HeadlessRun(7, slot == null ? null : slot.data());
        r.events.on(DoorLocked.class, locked::add);
        return r;
    }

    RunSave.Slot saved() {
        RunSave.write(saves, 1, run.state, run.flags, 0, 0, run.map.visitedRooms(), 60f, run.carry());
        return RunSave.read(saves, 1);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            run.frame();
        }
    }

    Health health() {
        return run.world.get(run.player, Health.class);
    }

    /** Stands at an exit of a sector's side of the door for a second; returns its door. */
    Door standAtExit(int sx, int sz) {
        SectorLayout layout = run.generator.generate(run.state.seed(), sx, sz);
        SectorLayout.Exit x = layout.exits().get(0);
        SectorLayout.Room room = layout.room(x.room());
        float cx = layout.worldCellX(room) * ShooterGame.CELL;
        float cz = layout.worldCellZ(room) * ShooterGame.CELL;
        run.streamer.prime(cx, cz);
        int piece = run.streamer.piece(run.streamer.layout(sx, sz), x.room(), x.socket());
        assertThat(piece).isNotEqualTo(World.NONE);
        Transform t = run.world.get(piece, Transform.class);
        Transform p = run.world.get(run.player, Transform.class);
        for (int i = 0; i < 60; i++) {
            p.teleport(t.position.x, 0f, t.position.z);   // in the doorway: between rooms, so no fight starts
            run.frame();
        }
        return run.world.get(piece, Door.class);
    }

    void killWarden() {
        SectorLayout layout = run.generator.generate(run.state.seed(), 0, 0);
        com.badlogic.gdx.math.Vector3 door = Warden.doorway(layout, ShooterGame.CELL,
                new com.badlogic.gdx.math.Vector3());
        run.world.get(run.player, Transform.class).teleport(door.x, 0f, door.z);
        run.streamer.prime(door.x, door.z);
        frames(60);
        run.health.kill(run.warden.entity(), run.player);
        frames(5);
    }

    // ---- criterion 1 ----

    @Test
    void theWayOutOpensWhenTheWardenFalls() {
        Door door = standAtExit(0, 0);
        assertThat(door.open).isFalse();
        assertThat(locked).extracting(DoorLocked::lock).contains("warden").containsOnly("warden");

        killWarden();
        assertThat(run.rules.wardenDefeated()).isTrue();
        assertThat(standAtExit(0, 0).open).isTrue();

        run = start(saved());
        locked.clear();
        assertThat(run.rules.wardenDefeated()).isTrue();
        assertThat(standAtExit(0, 0).open).isTrue();
        assertThat(locked).isEmpty();
    }

    @Test
    void theLockSurvivesALoadAndOtherSectorsHaveNone() {
        run = start(saved());
        assertThat(standAtExit(0, 0).open).isFalse();
        locked.clear();
        SectorLayout far = run.generator.generate(run.state.seed(), 3, 0);
        assertThat(far.exits()).isNotEmpty();
        assertThat(standAtExit(3, 0).open).isTrue();
        assertThat(locked).isEmpty();
    }

    // ---- criterion 2 ----

    @Test
    void aDeathCostsHalfTheScrapOnce() {
        run.inventory().add(run.loot.items, ShooterLoot.SCRAP, 15);
        run.upgrades.take(run.stats(), "quick-hands");
        run.weapons.equip(run.world, run.prefabs, run.player, "rifle");
        frames(2);
        run.health.kill(run.player, World.NONE);
        frames(30);
        assertThat(run.inventory().count(ShooterLoot.SCRAP)).isEqualTo(8);
        assertThat(run.rules.lastLoss()).isEqualTo(7);
        assertThat(run.totals.deaths).isEqualTo(1);
        assertThat(run.upgrades.stacks(run.stats(), "quick-hands")).isEqualTo(1);
        assertThat(run.weapons.held()).isEqualTo("rifle");
    }

    @Test
    void aDeathWithoutScrapCostsNothing() {
        run.inventory().add(run.loot.items, ShooterLoot.SCRAP, 1);
        run.health.kill(run.player, World.NONE);
        assertThat(run.rules.lastLoss()).isZero();
        assertThat(run.inventory().count(ShooterLoot.SCRAP)).isEqualTo(1);
    }

    // ---- criterion 3 ----

    @Test
    void theTotalsCountTheRunAndSurviveALoad() {
        List<Object> won = new ArrayList<>();
        run.events.on(dev.ember3d.kit.procgen.RoomFightStarted.class, won::add);
        List<Integer> enemies = new ArrayList<>();
        run.events.on(dev.ember3d.kit.common.Spawned.class, e -> enemies.add(e.entity()));
        run.walk(8, 60 * 60);
        assertThat(won).isNotEmpty();
        assertThat(run.totals.fights).isEqualTo(won.size());
        assertThat(run.totals.kills).isEqualTo(enemies.size()).isPositive();
        run.events.publish(new dev.ember3d.kit.inventory.ItemTaken(run.player, ShooterLoot.SCRAP, 4));
        run.events.publish(new dev.ember3d.kit.inventory.ItemTaken(run.player, "weapon.rifle", 1));
        int scrap = run.totals.scrap;
        assertThat(scrap).isGreaterThanOrEqualTo(4);
        RunTotals before = run.totals;
        run = start(saved());
        assertThat(run.totals.fights).isEqualTo(before.fights);
        assertThat(run.totals.kills).isEqualTo(before.kills);
        assertThat(run.totals.scrap).isEqualTo(scrap);
    }

    // ---- criterion 4 ----

    @Test
    void theHealthComesBackAndADeadPlayerResumesAtFull() {
        frames(2);
        run.health.damage(run.player, 4, World.NONE, 0f, 0f, 0f);
        run = start(saved());
        frames(5);
        assertThat(health().current).isEqualTo(2);

        run.health.kill(run.player, World.NONE);
        run = start(saved());
        frames(5);
        assertThat(health().current).isEqualTo(6);
        assertThat(health().dead).isFalse();
        assertThat(run.totals.deaths).isEqualTo(1);
    }

    @Test
    void healthAboveTheBaseComesBackWithItsUpgrade() {
        run.upgrades.take(run.stats(), "vitality");
        frames(5);
        assertThat(health().current).isEqualTo(8);
        RunSave.Slot slot = saved();
        run = start(slot);
        run.stats().load(slot.data().child(RunSave.STATS));
        frames(5);
        assertThat(health().max).isEqualTo(8);
        assertThat(health().current).isEqualTo(8);
    }

    // ---- criterion 5 ----

    @Test
    void theSlotSaysTheWardenIsDefeatedAndRemembersTheVictoryScreen() {
        assertThat(saved().summary()).doesNotContain("Warden");
        killWarden();
        assertThat(saved().summary()).endsWith(", Warden defeated");
        run.totals.victoryShown = true;
        run = start(saved());
        assertThat(run.totals.victoryShown).isTrue();
        assertThat(RunRules.summary(run.totals, 1080f, 4)).contains("Time  18 min", "Fights won  1", "Upgrades  4");
    }
}
