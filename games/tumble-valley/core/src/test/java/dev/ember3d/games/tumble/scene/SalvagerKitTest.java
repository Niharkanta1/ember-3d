package dev.ember3d.games.tumble.scene;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.item.AreaRewards;
import dev.ember3d.games.tumble.item.TumbleItems;
import dev.ember3d.games.tumble.save.ValleySave;
import dev.ember3d.games.tumble.save.ValleyState;
import dev.ember3d.games.tumble.weapon.Arsenal;
import dev.ember3d.games.tumble.weapon.Grenade;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.world.HeadlessValley;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.inventory.Pickup;
import dev.ember3d.kit.physics.Breakable;
import dev.ember3d.kit.physics.Exploded;
import dev.ember3d.kit.physics.Explosive;
import dev.ember3d.kit.procgen.RoomCleared;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * F3-093 on a headless valley: the four weapons with their ammo and the lobber's grenades, the items picked up and
 * what they do, what a cleared area leaves, and the kit saved and read back.
 */
class SalvagerKitTest {

    private static final long SEED = 7L;

    @Test
    void theBlasterIsHeldAtTheStartAndNeverRunsDry() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            Arsenal a = s.arsenal();
            assertThat(a.held().id()).isEqualTo(TumbleWeapons.BLASTER);
            Vector3 p = s.f.position(s.f.player);
            int before = s.f.h.world.get(s.f.player, Weapon.class).shots;
            for (int i = 0; i < 120; i++) {
                s.fireAt(p.x + 8f, p.y + 1f, p.z);
                s.f.step();
            }
            int shots = s.f.h.world.get(s.f.player, Weapon.class).shots - before;
            assertThat(shots).isGreaterThan(5);
            assertThat(a.held().id()).isEqualTo(TumbleWeapons.BLASTER);
            assertThat(a.equip("scatter")).as("not owned yet").isFalse();
        }
    }

    @Test
    void aWeaponIsTakenFromItsPickupUsesAmmoAndFallsBackWhenDry() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            Vector3 p = s.f.position(s.f.player);
            s.f.h.prefabs.spawn(s.f.h.world, "prefab.weapon.scatter", p.x, p.y + 0.5f, p.z);
            s.f.seconds(0.2f);
            Arsenal a = s.arsenal();
            assertThat(a.owns("scatter")).isTrue();
            assertThat(s.said).contains("Found the Scatter");
            assertThat(a.held().id()).as("a found weapon is taken up").isEqualTo("scatter");
            int full = a.ammo();
            assertThat(full).isEqualTo(a.capacity("scatter"));
            s.fireAt(p.x + 8f, p.y + 1f, p.z);
            s.f.step();
            s.f.step();
            assertThat(a.ammo()).as("one volley of five pellets costs one").isEqualTo(full - 1);
            for (int i = 0; i < 60 * 30 && a.held().id().equals("scatter"); i++) {
                s.fireAt(p.x + 8f, p.y + 1f, p.z);
                s.f.step();
            }
            assertThat(a.ammo("scatter")).isZero();
            assertThat(a.held().id()).isEqualTo(TumbleWeapons.BLASTER);
            a.refill(0.5f);
            assertThat(a.ammo("scatter")).isEqualTo(a.capacity("scatter") / 2);
        }
    }

    @Test
    void theLobbersGrenadeLandsNearThePointAndExplodes() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            Arsenal a = s.arsenal();
            assertThat(a.give("lobber")).isTrue();
            assertThat(a.equip("lobber")).isTrue();
            List<Exploded> blasts = new ArrayList<>();
            s.f.h.events.on(Exploded.class, blasts::add);
            Vector3 p = new Vector3(s.f.position(s.f.player));
            Vector3 target = new Vector3(p.x + 8f, p.y, p.z + 2f);
            target.y = s.f.valley.ground().heightAt(target.x, target.z);
            int ammo = a.ammo();
            s.fireAt(target);
            assertThat(a.thrown()).isEqualTo(1);
            assertThat(a.ammo()).isEqualTo(ammo - 1);
            s.fireAt(target);
            assertThat(a.thrown()).as("one throw at a time").isEqualTo(1);
            s.f.seconds(3f);
            assertThat(blasts).hasSize(1);
            Exploded e = blasts.get(0);
            float off = Vector3.dst(e.x(), 0f, e.z(), target.x, 0f, target.z);
            System.out.printf("grenade: blast %.2f m from the point%n", off);
            assertThat(off).isLessThan(3f);
            assertThat(s.f.h.world.family(Grenade.class).size()).isZero();
        }
    }

    /** On average: a shot of the scatter gun moves it between 0.3 m and 6 m, as its pellets happen to hit (F3-175). */
    @Test
    void heavierWeaponsPushPropsFurther() throws Exception {
        MathUtils.random.setSeed(5);
        float[] moved = new float[TumbleWeapons.ORDER.size()];
        for (int w = 0; w < moved.length; w++) {
            String id = TumbleWeapons.ORDER.get(w);
            if (id.equals("lobber")) {
                continue;
            }
            int shots = id.equals("scatter") ? 10 : 1;
            for (int i = 0; i < shots; i++) {
                moved[w] += pushed(id) / shots;
            }
            System.out.printf("%s moves a crate %.2f m%n", id, moved[w]);
        }
        assertThat(moved[1]).as("scatter beats blaster").isGreaterThan(moved[0]);
        assertThat(moved[3]).as("rail beats scatter").isGreaterThan(moved[1]);
    }

    /** How far one shot moves a crate, m. */
    private static float pushed(String id) throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            Arsenal a = s.arsenal();
            a.give(id);
            a.equip(id);
            Vector3 p = new Vector3(s.f.position(s.f.player));
            float x = p.x + 5f;
            float z = p.z;
            int crate = s.f.h.prefabs.spawn(s.f.h.world, "prefab.crate", x,
                    s.f.valley.ground().heightAt(x, z) + 0.6f, z);
            Health h = s.f.h.world.get(crate, Health.class);
            h.max = 1000;
            h.current = 1000;
            s.f.seconds(1f);
            Vector3 before = new Vector3(s.f.position(crate));
            s.fireAt(before.x, before.y, before.z);
            s.f.seconds(1.5f);
            Vector3 after = s.f.position(crate);
            return Vector3.dst(before.x, 0f, before.z, after.x, 0f, after.z);
        }
    }

    @Test
    void itemsHealShieldAndRefill() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            Health h = s.f.health(s.f.player);
            h.current = 2;
            Vector3 p = s.f.position(s.f.player);
            s.f.h.prefabs.spawn(s.f.h.world, "prefab.item.repair-small", p.x, p.y + 0.5f, p.z);
            s.f.seconds(0.2f);
            assertThat(h.current).isEqualTo(Math.min(h.max, 2 + s.items.kind("repair-small").heal()));
            assertThat(s.kit.count("repair-small")).as("used at once").isZero();
            s.f.h.prefabs.spawn(s.f.h.world, "prefab.item.shield-cell", p.x, p.y + 0.5f, p.z);
            s.f.seconds(0.2f);
            assertThat(s.kit.shielded()).isTrue();
            int was = h.current;
            s.f.combat.health().damage(s.f.player, 3, -1, 0f, 0f, 0f);
            assertThat(h.current).as("the shield takes the hit").isEqualTo(was);
            s.f.seconds(s.items.kind("shield-cell").shieldSeconds() + 0.5f);
            assertThat(s.kit.shielded()).isFalse();
            assertThat(h.damageMultiplier).isEqualTo(1);
            s.arsenal().give("rail");
            s.arsenal().addGrenades(2);
            assertThat(s.arsenal().ammo("lobber")).as("no lobber, no grenades").isZero();
            s.f.h.prefabs.spawn(s.f.h.world, "prefab.item.scrap", p.x, p.y + 0.5f, p.z);
            s.f.seconds(0.2f);
            assertThat(s.kit.count(TumbleItems.SCRAP)).isEqualTo(3);
        }
    }

    @Test
    void aClearedAreaLeavesScrapItsWeaponsAndInTimeTheKey() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            SectorLayout layout = s.f.valley.layout();
            int deep = -1;
            for (int r = 0; r < layout.roomCount(); r++) {
                if (deep < 0 || layout.room(r).depth() > layout.room(deep).depth()) {
                    deep = r;
                }
            }
            assertThat(layout.room(deep).depth()).as("the rail can be found").isGreaterThanOrEqualTo(3);
            int pickups = s.f.h.world.family(Pickup.class).size();
            s.f.h.events.publish(new RoomCleared(layout, deep));
            s.f.step();
            assertThat(s.kit.rewards().rewards()).isEqualTo(1);
            List<String> left = new ArrayList<>();
            var all = s.f.h.world.family(Pickup.class).entities();
            for (int i = 0; i < all.size; i++) {
                left.add(s.f.h.world.get(all.get(i), Pickup.class).item);
            }
            assertThat(all.size).as("the three weapons around; the table's roll at the feet is taken at once")
                    .isGreaterThanOrEqualTo(pickups + 3);
            assertThat(left).contains("weapon.scatter", "weapon.lobber", "weapon.rail");
            for (int i = 0; i < all.size; i++) {   // walks to each, each is taken
                int e = all.get(i);
                if (s.f.h.world.isAlive(e) && s.f.h.world.get(e, Pickup.class).item.equals("weapon.rail")) {
                    s.f.putPlayer(s.f.position(e));
                }
            }
            s.f.seconds(0.5f);
            assertThat(s.arsenal().owns("rail")).isTrue();
            assertThat(s.kit.rewards().found("weapon.rail")).isTrue();
            assertThat(s.flags.getBool(AreaRewards.FOUND_PREFIX + TumbleItems.GATE_KEY, false))
                    .as("no key before three areas are cleared").isFalse();
        }
    }

    @Test
    void theDetoursHoldItemsHoveringOverTheGround() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            var all = s.f.h.world.family(Pickup.class).entities();
            assertThat(all.size).as("items of the areas around the start").isPositive();
            for (int i = 0; i < all.size; i++) {
                Vector3 p = s.f.position(all.get(i));
                float ground = s.f.valley.ground().heightAt(p.x, p.z);
                if (!Float.isNaN(ground)) {
                    assertThat(p.y - ground).as(s.f.h.world.get(all.get(i), Pickup.class).item).isBetween(0.2f, 3f);
                }
            }
        }
    }

    @Test
    void everySeedReachesTheRailsDepth() throws Exception {
        try (HeadlessValley h = new HeadlessValley()) {
            for (long seed = 1; seed <= 12; seed++) {
                var valley = h.valley(seed);
                SectorLayout layout = valley.layout();
                int deepest = 0;
                for (int r = 0; r < layout.roomCount(); r++) {
                    deepest = Math.max(deepest, layout.room(r).depth());
                }
                assertThat(deepest).as("seed " + seed).isGreaterThanOrEqualTo(3);
                valley.dispose();
                h.world.clear();
            }
        }
    }

    @Test
    void aPropBrokenBeforeSavingStaysBroken() throws Exception {
        SaveData saved = new SaveData();
        int props;
        float bx;
        float bz;
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            var all = s.f.h.world.family(Breakable.class).entities();
            props = all.size;
            assertThat(props).as("props near the start").isPositive();
            int prop = World.NONE;
            for (int i = 0; i < all.size && prop == World.NONE; i++) {
                if (!s.f.h.world.has(all.get(i), Explosive.class)) {
                    prop = all.get(i);
                }
            }
            assertThat(prop).isNotEqualTo(World.NONE);
            bx = s.f.position(prop).x;
            bz = s.f.position(prop).z;
            s.f.combat.health().kill(prop, s.f.player);
            s.f.seconds(0.5f);
            s.f.valley.state().capture();
            s.flags.save(saved);
        }
        HeadlessValley h = new HeadlessValley();
        WorldFlags flags = new WorldFlags(h.events);
        flags.load(SaveData.parse(saved.toJson()));
        try (HeadlessSalvager s = new HeadlessSalvager(h, SEED, flags)) {
            var all = s.f.h.world.family(Breakable.class).entities();
            assertThat(all.size).isEqualTo(props - 1);
            for (int i = 0; i < all.size; i++) {
                Vector3 p = s.f.position(all.get(i));
                assertThat(Vector3.dst(p.x, 0f, p.z, bx, 0f, bz)).as("the broken one is not made again")
                        .isGreaterThan(0.01f);
            }
        }
    }

    @Test
    @Tag("timing")
    void savingTakesLittleTime() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            ValleySave saves = new ValleySave(new FileSaveStore(new MemorySaveFiles(), 3, 1, () -> 0L), 1, 1);
            s.f.seconds(1f);
            long[] times = new long[30];
            int bytes = 0;
            for (int i = 0; i < times.length; i++) {
                long t0 = System.nanoTime();
                s.f.valley.state().capture();
                SaveData flags = new SaveData();
                s.flags.save(flags);
                SaveData arsenal = new SaveData();
                SaveData inventory = new SaveData();
                SaveData stats = new SaveData();
                s.kit.save(arsenal, inventory, stats);
                bytes = saves.write(new ValleyState(SEED, 1, 1, s.f.valley.layout().attempt(), flags, 10, arsenal,
                        inventory, stats, 0, 60f, false));
                times[i] = System.nanoTime() - t0;
            }
            Arrays.sort(times);
            float median = times[times.length / 2] / 1e6f;
            System.out.printf("a save: %d bytes, median %.3f ms%n", bytes, median);
            assertThat(bytes).isPositive();
            assertThat(median).as("ms on desktop; the phone allows 5").isLessThan(5f);
        }
    }

    @Test
    void theKitIsSavedAndReadBack() throws Exception {
        SaveData arsenal = new SaveData();
        SaveData inventory = new SaveData();
        SaveData stats = new SaveData();
        int bought;
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            int base = s.f.health(s.f.player).max;
            s.arsenal().give("scatter");
            s.arsenal().give("lobber");
            s.arsenal().equip("lobber");
            s.kit.inventory().add(s.items.catalog(), TumbleItems.SCRAP, 40);
            s.kit.inventory().add(s.items.catalog(), TumbleItems.CHIP, 2);
            assertThat(s.kit.shop().buy(0)).isTrue();
            s.f.step();
            bought = s.f.health(s.f.player).max;
            assertThat(bought).as("plating adds to the most health").isGreaterThan(base);
            s.kit.save(arsenal, inventory, stats);
        }
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            s.kit.load(SaveData.parse(arsenal.toJson()), SaveData.parse(inventory.toJson()),
                    SaveData.parse(stats.toJson()));
            s.f.step();
            assertThat(s.arsenal().owns("scatter")).isTrue();
            assertThat(s.arsenal().owns("rail")).isFalse();
            assertThat(s.arsenal().held().id()).isEqualTo("lobber");
            assertThat(s.kit.count(TumbleItems.CHIP)).isEqualTo(1);
            assertThat(s.kit.count(TumbleItems.SCRAP)).isEqualTo(40 - 12);
            assertThat(s.f.health(s.f.player).max).as("the plating bought before").isEqualTo(bought);
            assertThat(s.kit.shop().offers().get(0).label()).contains("24");
        }
    }
}
