package dev.ember3d.games.tumble.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.games.tumble.player.Upgrades;
import dev.ember3d.games.tumble.weapon.TumbleWeapons;
import dev.ember3d.games.tumble.weapon.WeaponKind;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.inventory.ItemDef;
import dev.ember3d.kit.inventory.ItemStack;
import dev.ember3d.kit.stats.Stats;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * F3-093's data: the four weapons, the items with their loot tables and the upgrades read as written; every item's
 * prefab and every table the prefabs name exists, and bad values name the file.
 */
class ItemDataTest {

    private static final Map<String, String> FILES = Map.of("world.items", "items/items.json",
            "world.loot", "loot/loot.json", "world.upgrades", "upgrades.json",
            "weapon.blaster", "weapons/blaster.json", "weapon.scatter", "weapons/scatter.json",
            "weapon.lobber", "weapons/lobber.json", "weapon.rail", "weapons/rail.json");

    private static String text(String path) {
        try {
            return Files.readString(Path.of("assets", path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Function<String, JsonValue> files(Map<String, String> replaced) {
        return id -> new JsonReader().parse(replaced.containsKey(id) ? replaced.get(id) : text(FILES.get(id)));
    }

    private static String manifest() {
        return text("manifest.json");
    }

    @Test
    void theFourWeaponsReadAsWritten() {
        TumbleWeapons weapons = TumbleWeapons.read(files(Map.of()));
        assertThat(weapons.size()).isEqualTo(4);
        WeaponKind blaster = weapons.get(TumbleWeapons.BLASTER);
        assertThat(blaster.unlimited()).isTrue();
        assertThat(blaster.foundAtDepth()).isZero();
        WeaponKind scatter = weapons.get("scatter");
        assertThat(scatter.pellets()).isEqualTo(5);
        assertThat(scatter.range()).isLessThan(blaster.range());
        assertThat(scatter.push()).isGreaterThan(blaster.push());
        WeaponKind lobber = weapons.get("lobber");
        assertThat(lobber.throwsGrenades()).isTrue();
        WeaponKind rail = weapons.get("rail");
        assertThat(rail.pierce()).isGreaterThan(1);
        assertThat(rail.knocksOver()).isTrue();
        assertThat(rail.push()).isGreaterThan(scatter.push());
        assertThat(List.of(scatter.foundAtDepth(), lobber.foundAtDepth(), rail.foundAtDepth()))
                .containsExactly(1, 2, 3);
        for (WeaponKind k : weapons.all()) {
            assertThat(manifest()).as(k.id() + "'s projectile or grenade")
                    .contains("\"" + (k.throwsGrenades() ? k.grenade() : k.projectile()) + "\"");
        }
    }

    @Test
    void aBlasterWithAmmoIsRefused() {
        String limited = text("weapons/blaster.json").replaceFirst("\"ammo\": 0", "\"ammo\": 30");
        assertThatThrownBy(() -> TumbleWeapons.read(files(Map.of("weapon.blaster", limited))))
                .hasMessageContaining("blaster");
    }

    @Test
    void everyItemHasItsPrefabAndEveryWeaponAnItem() {
        TumbleItems items = TumbleItems.read(files(Map.of()));
        String manifest = manifest();
        for (ItemDef def : items.catalog().all()) {
            assertThat(manifest).as(def.id() + "'s prefab").contains("\"" + def.prefab() + "\"");
        }
        for (WeaponKind k : TumbleWeapons.read(files(Map.of())).all()) {
            if (!k.unlimited()) {
                assertThat(items.catalog().contains(k.item())).as(k.item()).isTrue();
                assertThat(items.catalog().get(k.item()).limit()).isEqualTo(1);
            }
        }
        assertThat(items.kind("repair-big").heal()).isGreaterThan(items.kind("repair-small").heal());
        assertThat(items.kind("shield-cell").shieldSeconds()).isPositive();
        assertThat(items.kind(TumbleItems.GATE_KEY).afterClears()).isEqualTo(3);
    }

    @Test
    void theTablesThePrefabsNameExistAndRollKnownItems() throws IOException {
        TumbleItems items = TumbleItems.read(files(Map.of()));
        List<String> named = new ArrayList<>();
        try (var prefabs = Files.list(Path.of("assets/prefabs"))) {
            for (Path p : prefabs.toList()) {
                JsonValue v = new JsonReader().parse(Files.readString(p, StandardCharsets.UTF_8));
                collectTables(v, named);
            }
        }
        try (var scatter = Files.list(Path.of("assets/scatter"))) {
            for (Path p : scatter.toList()) {
                collectTables(new JsonReader().parse(Files.readString(p, StandardCharsets.UTF_8)), named);
            }
        }
        assertThat(named).contains("loot.scuttler", "loot.foreman", "loot.crate");
        RandomXS128 random = new RandomXS128(3L);
        List<ItemStack> out = new ArrayList<>();
        for (String table : named) {
            assertThat(items.tables().contains(table)).as(table).isTrue();
            for (int i = 0; i < 20; i++) {
                out.clear();
                items.tables().roll(table, random, out);
                for (ItemStack s : out) {
                    assertThat(items.catalog().contains(s.item())).isTrue();
                }
            }
            String prefab = items.roller().roll(table, 5L);
            if (prefab != null) {
                assertThat(manifest()).contains("\"" + prefab + "\"");
            }
        }
    }

    private static void collectTables(JsonValue v, List<String> out) {
        for (JsonValue c = v.child; c != null; c = c.next) {
            if (c.isString() && c.asString().startsWith("loot.") && ("table".equals(c.name) || "loot".equals(c.name)
                    || c.name == null || "drops".equals(c.name))) {
                out.add(c.asString());
            }
            collectTables(c, out);
        }
    }

    @Test
    void upgradesCostMoreForEachStackAndStopAtTheirLimit() {
        TumbleItems items = TumbleItems.read(files(Map.of()));
        Upgrades upgrades = Upgrades.parse(files(Map.of()).apply("world.upgrades"), "world.upgrades");
        assertThat(upgrades.all()).hasSize(6);
        Stats stats = new Stats();
        Inventory purse = new Inventory();
        purse.add(items.catalog(), TumbleItems.SCRAP, 200);
        purse.add(items.catalog(), TumbleItems.CHIP, 1);
        int first = upgrades.scrapPrice(stats, "plating");
        assertThat(upgrades.buy(stats, purse, "plating")).isTrue();
        assertThat(upgrades.stacks(stats, "plating")).isEqualTo(1);
        assertThat(purse.count(TumbleItems.SCRAP)).isEqualTo(200 - first);
        assertThat(upgrades.scrapPrice(stats, "plating")).isGreaterThan(first);
        assertThat(upgrades.buy(stats, purse, "plating")).as("no chip left").isFalse();
        purse.add(items.catalog(), TumbleItems.CHIP, 5);
        int limit = upgrades.get("plating").limit();
        while (upgrades.buy(stats, purse, "plating")) {
            assertThat(upgrades.stacks(stats, "plating")).isLessThanOrEqualTo(limit);
        }
        assertThat(upgrades.atLimit(stats, "plating")).isTrue();
    }
}
