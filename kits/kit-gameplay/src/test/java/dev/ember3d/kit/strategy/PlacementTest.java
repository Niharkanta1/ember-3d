package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.render.Model;
import org.junit.jupiter.api.Test;

/** Where buildings stand, and how they grow (F3-148, criterion 3). */
class PlacementTest {

    private final EconomyWorld e = new EconomyWorld();
    private final int keep = e.buildings.place(e.types.building("keep"), 28, 28, 0, 1);
    private final BuildingType barracks = e.types.building("barracks");

    PlacementTest() {
        e.stocks.of(1).add("wood", 300);
        e.stocks.of(1).add("gold", 100);
        e.w.steps(1);
    }

    private Refusal why(BuildingType type, int x, int z, int turns) {
        return e.buildings.check(type, x, z, turns, 1).refusal();
    }

    @Test
    void itStandsOnlyWhereEveryCellIsFree() {
        assertThat(why(barracks, 25, 30, 0)).isEqualTo(Refusal.NONE);
        BuildCheck half = e.buildings.check(barracks, 26, 30, 0, 1);
        assertThat(half.refusal()).isEqualTo(Refusal.TAKEN);
        assertThat(half.cells()).containsExactly(Refusal.NONE, Refusal.NONE, Refusal.TAKEN, Refusal.NONE,
                Refusal.NONE, Refusal.TAKEN);
        assertThat(why(barracks, 26, 30, 1)).as("turned it is narrower").isEqualTo(Refusal.NONE);
        assertThat(why(barracks, 58, 30, 0)).isIn(Refusal.TAKEN, Refusal.OUTSIDE);
        assertThat(why(barracks, 2, 30, 0)).isEqualTo(Refusal.TOO_FAR);
        assertThat(e.buildings.check(e.types.building("tower"), 25, 30, 0, 1).missing()).isEqualTo("barracks");
        assertThat(e.buildings.check(barracks, 25, 30, 0, 2).refusal()).isEqualTo(Refusal.NEEDS_BUILDING);
        e.stocks.of(1).tryPay(Price.of("wood", 250));
        assertThat(why(barracks, 25, 30, 0)).isEqualTo(Refusal.TOO_EXPENSIVE);
        assertThat(e.buildings.tryPlace(barracks, 25, 30, 0, 1)).isEqualTo(World.NONE);
        assertThat(e.stocks.of(1).get("wood")).isEqualTo(50);

        e.stocks.of(1).add("wood", 250);
        e.buildings.setGround((x, z) -> x > 26f ? 2f : 0f);
        assertThat(why(barracks, 24, 30, 0)).isEqualTo(Refusal.TOO_STEEP);
        FogOfWar fog = new FogOfWar(e.w.world, 1, 0f, 0f, 60, 60);
        e.buildings.setGround(null).setFog(new FogSystem(e.w.world).add(fog));
        assertThat(why(barracks, 24, 30, 0)).isEqualTo(Refusal.NOT_EXPLORED);
    }

    @Test
    void unitsStepOutAndTheSiteGrowsWithTheWorkers() {
        IntArray inside = new IntArray();
        for (int i = 0; i < 6; i++) {
            inside.add(e.worker(1, 24.5f + i % 3, 30.5f + i / 3));
        }
        e.w.steps(5);
        int site = e.buildings.tryPlace(barracks, 24, 30, 0, 1);
        assertThat(site).isNotEqualTo(World.NONE);
        assertThat(e.stocks.of(1).get("wood")).isEqualTo(240);
        assertThat(e.w.world.get(site, Health.class).current).isEqualTo(10);
        e.w.steps(180);
        for (int i = 0; i < 6; i++) {
            float x = e.w.x(inside.get(i));
            float z = e.w.z(inside.get(i));
            assertThat(e.w.grid.isWalkable(e.w.grid.cellX(x), e.w.grid.cellZ(z))).as("%s %s", x, z).isTrue();
        }
        assertThat(e.w.world.get(site, Construction.class).progress).as("nobody works").isZero();
        assertThat(e.buildings.count(1, "barracks")).isZero();

        IntArray three = IntArray.with(inside.get(0), inside.get(1), inside.get(2));
        int next = e.buildings.tryPlace(e.types.building("store"), 24, 25, 0, 1);
        e.build(three, site);
        e.w.steps(120);
        Construction c = e.w.world.get(site, Construction.class);
        assertThat(c.progress).isBetween(0.1f, 0.95f);
        assertThat(e.w.world.get(site, Health.class).current).isBetween(15, 98);
        assertThat(e.w.world.get(site, Transform.class).scale.y).isBetween(0.2f, 0.98f);
        e.w.steps(180);
        assertThat(e.buildings.finished(site)).isTrue();
        assertThat(e.w.world.get(site, Health.class).current).isBetween(99, 100);
        assertThat(e.w.world.get(site, Transform.class).scale.y).isEqualTo(1f);
        e.w.steps(600);
        assertThat(e.buildings.finished(next)).as("the next site near by").isTrue();
        assertThat(e.w.done.size).isEqualTo(3);
        assertThat(e.buildings.room(1)).isEqualTo(12);

        e.w.world.destroy(site);
        e.w.steps(2);
        assertThat(e.w.grid.isWalkable(25, 30)).isTrue();
        assertThat(e.buildings.count(1, "barracks")).isZero();
    }

    @Test
    void aSystemCanPlaceThemToo() {
        int[] site = {World.NONE};
        e.w.world.addSystem(new EntitySystem(Phase.FIXED, e.w.world.family(Transform.class)) {
            @Override
            protected void begin() {
                if (site[0] == World.NONE) {
                    site[0] = e.buildings.tryPlace(barracks, 24, 30, 1, 1);
                    assertThat(e.buildings.tryPlace(barracks, 24, 30, 1, 1)).isEqualTo(World.NONE);
                }
            }

            @Override
            protected void process(int entity, float delta) {
            }
        });
        e.w.steps(2);
        assertThat(e.w.world.get(site[0], Health.class).current).isEqualTo(10);
        assertThat(e.w.world.get(site[0], Team.class).id).isEqualTo(1);
        assertThat(e.w.world.get(site[0], Transform.class).position.z).isEqualTo(31.5f);
        assertThat(e.w.world.get(site[0], Transform.class).scale.y).isLessThan(0.2f);
        e.build(IntArray.with(e.worker(1, 23f, 29f)), site[0]);
        e.w.steps(600);
        assertThat(e.buildings.count(1, "barracks")).isEqualTo(1);
        assertThat(e.w.world.get(site[0], Transform.class).scale.y).isEqualTo(1f);
    }

    @Test
    void aBuildingOfTheMapStandsFromTheBeginning() {
        int found = e.w.world.create();
        Transform t = e.w.world.add(found, new Transform());
        t.setRotation(90f, 0f, 0f);
        t.teleport(11f, 0f, 11.5f);
        e.w.world.add(found, new Building()).type = "barracks";
        e.w.world.add(found, new Team()).id = 3;
        e.w.steps(1);
        assertThat(e.buildings.count(3, "barracks")).isEqualTo(1);
        assertThat(e.w.grid.isWalkable(10, 10)).isFalse();
        assertThat(e.w.grid.isWalkable(11, 12)).isFalse();
        assertThat(e.w.grid.isWalkable(12, 11)).isTrue();
        assertThat(e.w.world.has(found, Production.class)).isTrue();
        assertThat(keep).isNotEqualTo(found);
    }

    @Test
    void theOneInHandShowsItsCellsAndWallsAreDrawn() {
        e.files.put("house", "{ version: 1, components: { Model: { asset: \"model.house\" }, Health: {} } }");
        EconomyWorld f = e;
        BuildPlacer placer = new BuildPlacer(f.w.world, f.buildings, f.prefabs, 1, "model.tile", null, "ghost");
        int before = f.w.world.family(Building.class).size();
        placer.begin(barracks);
        placer.pointAt(26.5f, 31f);
        f.w.steps(1);
        assertThat(f.w.world.family(Building.class).size()).isEqualTo(before);
        assertThat(placer.check().ok()).isTrue();
        assertThat(f.w.world.family(Model.class).size()).as("the ghost and six cells").isEqualTo(7);
        placer.pointAt(27.5f, 31f);
        assertThat(placer.check().refusal()).isEqualTo(Refusal.TAKEN);
        IntArray sites = new IntArray();
        placer.press();
        assertThat(placer.release(sites)).isFalse();
        placer.begin(f.types.building("wall"));
        placer.pointAt(10.5f, 10.5f);
        placer.press();
        placer.pointAt(14.5f, 12.5f);
        assertThat(placer.release(sites)).isTrue();
        assertThat(sites.size).isEqualTo(7);
        placer.end();
        f.w.steps(1);
        assertThat(placer.type()).isNull();
        assertThat(f.w.grid.isWalkable(10, 10)).isFalse();
        assertThat(f.w.grid.isWalkable(14, 12)).isFalse();
    }

    @Test
    void mistakesInTheFilesAreNamed() {
        assertThatThrownBy(() -> parse("\"prefab\": \"keep\"", "\"prefab\": \"kep\""))
                .hasMessage("buildings.json: keep.prefab: no prefab \"kep\"");
        assertThatThrownBy(() -> parse("\"wood\": 25", "\"wod\": 25"))
                .hasMessage("buildings.json: store.price: no resource \"wod\"; there are [wood, gold]");
        assertThatThrownBy(() -> parse("[\"barracks\"]", "[\"baracks\"]"))
                .hasMessage("buildings.json: tower.needs: no building \"baracks\"");
        assertThatThrownBy(() -> parse("[\"soldier\", ", "[\"soldiers\", "))
                .hasMessage("buildings.json: barracks.makes: no unit \"soldiers\" in units.json");
        assertThatThrownBy(() -> parse("\"size\": [2, 2]", "\"size\": [2]"))
                .hasMessage("buildings.json: store.size must be two whole numbers above 0");
    }

    private void parse(String old, String now) {
        assertThat(EconomyWorld.BUILDINGS).contains(old);
        StrategyTypes.parse(new JsonReader().parse(EconomyWorld.BUILDINGS.replace(old, now)), "buildings.json",
                new JsonReader().parse(EconomyWorld.UNITS), "units.json", e.prefabs::contains);
    }
}
