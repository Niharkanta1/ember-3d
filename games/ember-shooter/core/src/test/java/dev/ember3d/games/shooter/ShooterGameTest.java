package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.procgen.ProcgenRules;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModules;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The game's setup and content (F3-044, from demo-world's F3-043): config, manifest, rules, rooms, prefabs, bindings. */
class ShooterGameTest {

    final Map<String, String> manifest = new LinkedHashMap<>();

    ShooterGameTest() throws IOException {
        for (JsonValue a = json("manifest.json").get("assets").child; a != null; a = a.next) {
            manifest.put(a.getString("id"), a.getString("path"));
        }
    }

    static JsonValue json(String path) throws IOException {
        return new JsonReader().parse(Files.readString(Path.of("assets", path), StandardCharsets.UTF_8));
    }

    @Test
    void configStartsAtTheTitleOrAFreshWorldForTheDevOptions() {
        EngineConfig config = ShooterGame.config(false);
        assertThat(config.firstScene.get()).isInstanceOf(TitleScene.class);
        assertThat(config.components).isInstanceOf(ShooterComponents.class);
        assertThat(config.defaultShader).isEqualTo("ember.toon");
        assertThat(config.saveFolder).as("saves outlive the session").isEqualTo("ember-shooter");
        assertThat(config.saveSlots).isEqualTo(3);
        assertThat(manifest).containsKey(config.inputBindings);
        config.validate();
        ShooterGame.Options walk = new ShooterGame.Options();
        walk.walk = 50;
        assertThat(ShooterGame.config(true, walk).firstScene.get()).isInstanceOf(RunScene.class);
        ShooterGame.Options fresh = new ShooterGame.Options();
        fresh.fresh = true;
        fresh.slot = 2;
        assertThat(ShooterGame.config(true, fresh).firstScene.get()).isInstanceOf(RunScene.class);
        ShooterGame.Options bad = new ShooterGame.Options();
        bad.slot = 4;
        assertThatThrownBy(() -> ShooterGame.config(true, bad)).hasMessageContaining("slot must be 1 to 3 (was 4)");
    }

    @Test
    void everyManifestPathExists() {
        for (String path : manifest.values()) {
            assertThat(Path.of("assets", path)).exists();
        }
        assertThat(Path.of("assets", "models", "KayKit-License.txt")).exists();
    }

    @Test
    void theRulesNameTheTenRoomsAndThePiecesAllInTheManifest() {
        ProcgenRules rules = HeadlessRun.rules();
        assertThat(rules.modules()).hasSize(10);
        assertThat(rules.grid()).as("GD3-001: the slice's sector").isEqualTo(6);
        assertThat(manifest).containsKeys(rules.modules().toArray(String[]::new));
        assertThat(manifest).containsKeys("prefab.door", "prefab.locked", "prefab.cap", "prefab.exit", "prefab.key");
    }

    /** Criterion 4: the rooms the add-on exported load as modules, with the roles, sizes and sockets of the spec. */
    @Test
    void theExportedRoomsAreModulesWithTheirRolesSizesAndSockets() {
        RoomModules modules = new RoomModules(HeadlessRun.assets(), ShooterGame.CELL);
        String[][] expected = {
            {"room.safe", "safe", "1", "1", "4"}, {"room.cross", "normal", "1", "1", "4"},
            {"room.corridor", "normal", "1", "1", "2"}, {"room.corner", "normal", "1", "1", "2"},
            {"room.tee", "normal", "1", "1", "3"}, {"room.hall", "normal", "2", "1", "4"},
            {"room.yard", "normal", "2", "2", "6"}, {"room.nook", "normal", "1", "1", "1"},
            {"room.boss", "boss", "2", "2", "1"}, {"room.treasure", "treasure", "1", "1", "1"}};
        for (String[] e : expected) {
            RoomModule m = modules.get(e[0]);
            assertThat(m.role()).as(e[0]).isEqualTo(e[1]);
            assertThat(m.width()).as(e[0]).isEqualTo(Integer.parseInt(e[2]));
            assertThat(m.depth()).as(e[0]).isEqualTo(Integer.parseInt(e[3]));
            assertThat(m.socketCount()).as(e[0]).isEqualTo(Integer.parseInt(e[4]));
        }
    }

    @Test
    void everyPrefabSpawnsAndFightSpawnersWaitForTheRoom() {
        HeadlessRun w = new HeadlessRun(1, null);
        World world = w.world;
        for (String id : manifest.keySet()) {
            if (!id.startsWith("prefab.")) {
                continue;
            }
            int e = w.prefabs.spawn(world, id, 0f, 0f, 0f);
            Model m = world.get(e, Model.class);
            if (m != null) {
                assertThat(manifest).as(id).containsKey(m.asset);
                if (m.material != null) {
                    assertThat(manifest).as(id).containsKey(m.material);
                }
            }
        }
        int spawner = w.prefabs.spawn(world, "prefab.spawner", 0f, 0f, 0f);
        assertThat(world.get(spawner, Spawner.class).waitFor).isEqualTo("room.fight");
        assertThat(world.get(spawner, Spawner.class).total).isEqualTo(1);
        for (String enemy : new String[] {"prefab.chaser", "prefab.shooter"}) {
            int e = w.prefabs.spawn(world, enemy, 0f, 0f, 0f);
            assertThat(world.get(e, Swarm.class).directDistance).as(enemy).isEqualTo(40f);
        }
    }

    @Test
    void theBindingsHaveEveryActionTheSceneUsesAndAMapButton() throws IOException {
        JsonValue input = json(manifest.get("input.world"));
        JsonValue gameplay = input.get("contexts").get("gameplay");
        for (String action : new String[] {"fire", "dodge", "pause", "map", "interact"}) {
            assertThat(gameplay.get("actions").has(action)).as(action).isTrue();
        }
        boolean mapButton = false;
        boolean useButton = false;
        for (JsonValue b = input.get("touchControls").get("buttons").child; b != null; b = b.next) {
            mapButton |= b.getString("action").equals("map");
            useButton |= b.getString("action").equals("interact");   // F3-047: shown while something is in reach
        }
        assertThat(mapButton).isTrue();
        assertThat(useButton).isTrue();
    }
}
