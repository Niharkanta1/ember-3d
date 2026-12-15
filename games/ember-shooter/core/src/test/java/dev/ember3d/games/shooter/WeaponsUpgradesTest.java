package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.shooter.ShooterUpgrades.UpgradeDef;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.interaction.Interactable;
import dev.ember3d.kit.interaction.Interacted;
import dev.ember3d.kit.inventory.Container;
import dev.ember3d.kit.inventory.Pickup;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Weapons, upgrades and the stations (F3-048), headless on the game's real data and rooms. */
class WeaponsUpgradesTest {

    final HeadlessRun run = new HeadlessRun(7, null);

    Weapon weapon() {
        return run.world.get(run.player, Weapon.class);
    }

    // ---- weapons ----

    @Test
    void theFourWeaponsMatchTheDesign() {
        assertThat(run.weapons.all()).extracting(ShooterWeapons.WeaponDef::id)
                .containsExactly("pistol", "rifle", "scatter", "lance");
        var rifle = run.weapons.get("rifle");
        assertThat(rifle.rate()).isEqualTo(11f);
        assertThat(rifle.spread()).isEqualTo(5f);
        var scatter = run.weapons.get("scatter");
        assertThat(scatter.count()).isEqualTo(6);
        assertThat(scatter.arc()).isEqualTo(40f);
        var lance = run.weapons.get("lance");
        assertThat(lance.damage()).isEqualTo(5);
        assertThat(lance.pierce()).isEqualTo(3);
        for (var d : run.weapons.all()) {
            assertThat(run.loot.items.contains("weapon." + d.id())).as(d.id()).isTrue();
        }
    }

    @Test
    void equippingKeepsTheUpgradesAndShowsTheGun() {
        run.frame();
        assertThat(run.weapons.held()).isEqualTo("pistol");
        assertThat(run.world.get(run.weapons.gun(), Transform.class).getParent()).isEqualTo(run.player);
        run.upgrades.take(run.stats(), "quick-hands");
        run.upgrades.take(run.stats(), "heavy-rounds");
        run.frame();
        assertThat(weapon().rate).isCloseTo(7.2f, within(1e-4f));
        int oldGun = run.weapons.gun();
        run.weapons.equip(run.world, run.prefabs, run.player, "rifle");
        run.frame();
        assertThat(weapon().rate).isCloseTo(13.2f, within(1e-4f));
        assertThat(weapon().damage).as("1 + 1 on the rifle too").isEqualTo(2);
        assertThat(weapon().spread).isEqualTo(5f);
        assertThat(run.world.isAlive(oldGun)).isFalse();
        run.weapons.equip(run.world, run.prefabs, run.player, "lance");
        run.frame();
        assertThat(weapon().damage).isEqualTo(6);
        assertThat(weapon().pierce).isEqualTo(3);
        run.weapons.equip(run.world, run.prefabs, run.player, "unknown");
        assertThat(run.weapons.held()).as("an old save's unknown weapon").isEqualTo("pistol");
    }

    // ---- upgrades ----

    @Test
    void everyUpgradeDoesWhatItSays() {
        run.frame();
        Stats s = run.stats();
        for (UpgradeDef u : run.upgrades.all()) {
            assertThat(run.upgrades.take(s, u.id())).as(u.id()).isTrue();
        }
        run.frame();
        Weapon w = weapon();
        CharacterMotor m = run.world.get(run.player, CharacterMotor.class);
        Health h = run.world.get(run.player, Health.class);
        assertThat(w.rate).isCloseTo(7.2f, within(1e-4f));
        assertThat(w.damage).isEqualTo(2);
        assertThat(w.speed).isCloseTo(22.5f, within(1e-4f));
        assertThat(w.range).isCloseTo(21.6f, within(1e-4f));
        assertThat(w.pierce).isEqualTo(1);
        assertThat(w.count).isEqualTo(2);
        assertThat(w.arc).isEqualTo(8f);
        assertThat(h.max).isEqualTo(8);
        assertThat(h.current).as("heals 2").isEqualTo(8);
        assertThat(m.speed).isCloseTo(6.72f, within(1e-4f));
        assertThat(m.dodgeCooldown).isCloseTo(0.42f, within(1e-4f));
    }

    @Test
    void upgradesStopAtTheirLimitAndAreNotOffered() {
        Stats s = run.stats();
        assertThat(run.upgrades.take(s, "twin-shot")).isTrue();
        assertThat(run.upgrades.take(s, "twin-shot")).as("limit 1").isFalse();
        for (int i = 0; i < 3; i++) {
            run.upgrades.take(s, "quick-hands");
        }
        assertThat(run.upgrades.stacks(s, "quick-hands")).isEqualTo(3);
        for (int seed = 0; seed < 50; seed++) {
            List<UpgradeDef> offer = run.upgrades.offer(new RandomXS128(seed), s, 3);
            assertThat(offer).hasSize(3).doesNotHaveDuplicates();
            assertThat(offer).extracting(UpgradeDef::id).doesNotContain("twin-shot", "quick-hands");
        }
        for (UpgradeDef u : run.upgrades.all()) {
            while (run.upgrades.take(s, u.id())) {
                // to the limit
            }
        }
        assertThat(run.upgrades.offer(new RandomXS128(1), s, 3)).isEmpty();
    }

    // ---- stations ----

    int find(Stations.Kind kind) {
        for (var e : run.stations.placed()) {
            if (e.value == kind) {
                return e.key;
            }
        }
        return World.NONE;
    }

    @Test
    void stationsStandClearOfEveryOtherCollider() {
        IntArray colliders = run.world.family(dev.ember3d.collision.Collider.class, Transform.class).entities();
        java.util.EnumSet<Stations.Kind> checked = java.util.EnumSet.noneOf(Stations.Kind.class);
        SectorLayout layout = run.streamer.layout(0, 0);
        for (int r = 0; r < layout.roomCount(); r++) {
            SectorLayout.Room room = layout.room(r);
            run.streamer.prime((layout.worldCellX(room) + 0.5f) * ShooterGame.CELL,
                    (layout.worldCellZ(room) + 0.5f) * ShooterGame.CELL);
            for (var s : run.stations.placed()) {
                checked.add(s.value);
                for (int i = 0; i < colliders.size; i++) {
                    int other = colliders.get(i);
                    if (other != s.key && other != run.player) {
                        assertThat(com.badlogic.gdx.math.Intersector.overlapConvexPolygons(outline(s.key),
                                outline(other), null)).as(s.value + " against entity " + other).isFalse();
                    }
                }
            }
        }
        assertThat(checked).containsExactlyInAnyOrder(Stations.Kind.values());
    }

    float[] outline(int entity) {
        return dev.ember3d.collision.Collision.outline(run.world, entity, new com.badlogic.gdx.utils.FloatArray())
                .toArray();
    }

    @Test
    void theWorkbenchSellsAtARisingPriceAndKeepsItsOffer() {
        int bench = find(Stations.Kind.WORKBENCH);
        assertThat(bench).as("the safe room's workbench").isNotEqualTo(World.NONE);
        List<String> said = new ArrayList<>();
        List<List<UpgradeDef>> opened = new ArrayList<>();
        run.stations.say(said::add).shop((title, offer, price, take) -> opened.add(offer));
        run.events.publish(new Interacted(run.player, bench));
        run.events.publish(new Interacted(run.player, bench));
        assertThat(opened).hasSize(2);
        assertThat(opened.get(0)).isEqualTo(opened.get(1)).hasSize(3);

        UpgradeDef first = opened.get(0).get(0);
        assertThat(run.stations.buy(first)).as("no scrap").isFalse();
        assertThat(said).last().asString().contains("10 needed");
        run.inventory().add(run.loot.items, ShooterLoot.SCRAP, 30);
        assertThat(run.stations.buy(first)).isTrue();
        assertThat(run.inventory().count(ShooterLoot.SCRAP)).isEqualTo(20);
        assertThat(run.stations.price()).isEqualTo(15);
        assertThat(run.stations.buy(run.stations.workbenchOffer().get(0))).isTrue();
        assertThat(run.inventory().count(ShooterLoot.SCRAP)).isEqualTo(5);
        assertThat(run.stations.price()).isEqualTo(20);
    }

    @Test
    void theTreasureRoomHasARackWeaponAndAFreeUpgradeOnce() {
        SectorLayout layout = run.streamer.layout(0, 0);
        int treasure = -1;
        for (int i = 0; i < layout.roomCount(); i++) {
            if (layout.room(i).role().equals("treasure")) {
                treasure = i;
            }
        }
        // walk the streamer to the treasure room so it loads
        com.badlogic.gdx.math.Vector3 at = new com.badlogic.gdx.math.Vector3();
        SectorLayout.Room r = layout.room(treasure);
        at.set((layout.worldCellX(r) + 0.5f) * ShooterGame.CELL, 0f, (layout.worldCellZ(r) + 0.5f) * ShooterGame.CELL);
        run.streamer.prime(at.x, at.z);
        int cache = find(Stations.Kind.CACHE);
        assertThat(cache).isNotEqualTo(World.NONE);
        assertThat(find(Stations.Kind.RACK)).isNotEqualTo(World.NONE);

        int rackWeapon = World.NONE;
        IntArray pickups = run.world.family(Pickup.class).entities();
        for (int i = 0; i < pickups.size; i++) {
            String w = ShooterWeapons.weaponOf(run.world.get(pickups.get(i), Pickup.class).item);
            if (w != null) {
                rackWeapon = pickups.get(i);
                assertThat(w).isNotEqualTo("pistol");
            }
        }
        assertThat(rackWeapon).isNotEqualTo(World.NONE);
        String w = ShooterWeapons.weaponOf(run.world.get(rackWeapon, Pickup.class).item);
        run.events.publish(new Interacted(run.player, rackWeapon));
        assertThat(run.weapons.held()).isEqualTo(w);
        assertThat(run.world.isAlive(rackWeapon)).isFalse();
        assertThat(run.flags.keys()).as("the rack's weapon stays taken").anyMatch(k -> k.startsWith("shooter.rack."));

        List<UpgradeDef> offered = new ArrayList<>();
        run.stations.shop((title, offer, price, take) -> {
            assertThat(price).isZero();
            offered.addAll(offer);
            assertThat(take.test(offer.get(0))).isTrue();
        });
        run.events.publish(new Interacted(run.player, cache));
        assertThat(offered).hasSize(3);
        assertThat(run.world.get(cache, Interactable.class).enabled).isFalse();
        offered.clear();
        run.events.publish(new Interacted(run.player, cache));
        assertThat(offered).as("once").isEmpty();
    }

    @Test
    void twoLockerRoomsASectorAndLockersOpenOnce() {
        SectorLayout layout = run.streamer.layout(0, 0);
        int lockerRooms = 0;
        for (int i = 0; i < layout.roomCount(); i++) {
            lockerRooms += Stations.isLockerRoom(layout, i) ? 1 : 0;
        }
        assertThat(lockerRooms).isEqualTo(2);
        for (int i = 0; i < layout.roomCount(); i++) {
            SectorLayout.Room r = layout.room(i);
            run.streamer.prime((layout.worldCellX(r) + 0.5f) * ShooterGame.CELL,
                    (layout.worldCellZ(r) + 0.5f) * ShooterGame.CELL);
            if (find(Stations.Kind.LOCKER) != World.NONE) {
                break;
            }
        }
        int locker = find(Stations.Kind.LOCKER);
        assertThat(locker).as("a locker in a clear corner").isNotEqualTo(World.NONE);
        int before = run.world.family(Pickup.class).size();
        run.events.publish(new Interacted(run.player, locker));
        assertThat(run.world.get(locker, Container.class).opened).isTrue();
        assertThat(run.world.family(Pickup.class).size()).isGreaterThan(before);
        assertThat(run.world.get(locker, Interactable.class).enabled).isFalse();
        int after = run.world.family(Pickup.class).size();
        run.events.publish(new Interacted(run.player, locker));
        assertThat(run.world.family(Pickup.class).size()).isEqualTo(after);
    }

    @Test
    void theWeaponAndPurchasesAreSaved() {
        run.inventory().add(run.loot.items, ShooterLoot.SCRAP, 10);
        assertThat(run.stations.buy(run.stations.workbenchOffer().get(0))).isTrue();
        run.weapons.equip(run.world, run.prefabs, run.player, "scatter");
        SaveData data = new SaveData();
        RunSave.Carry c = run.carry();
        data.set(RunSave.WEAPON, c.weapon());
        data.set(RunSave.PURCHASES, c.purchases());
        run.flags.save(data);
        HeadlessRun back = new HeadlessRun(7, SaveData.parse(data.toJson()));
        assertThat(back.weapons.held()).isEqualTo("scatter");
        assertThat(back.stations.price()).isEqualTo(15);
    }
}
