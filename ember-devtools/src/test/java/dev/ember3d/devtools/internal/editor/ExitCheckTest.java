package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.travel.TravelKit;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** What the editor says about exits, and the ones it makes (F3-126). */
class ExitCheckTest {

    private static final String ZONE = "\"Collider.trigger\": true, \"TriggerZone.tag\": \"player\"";

    private final Map<String, JsonValue> json = new TreeMap<>(Map.of(
            "map.works", map("{ \"name\": \"from-yard\", \"spawn\": \"gate\" }"),
            "map.home", map("{ \"name\": \"start\", \"spawn\": \"player\" }, "
                    + "{ \"name\": \"b\", \"spawn\": \"back\" }"),
            "prefab.crate", MapDocumentTest.json("{ \"version\": 1, \"components\": {} }")));
    private final ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new)
            .register(SpawnPoint.class, SpawnPoint::new);
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains" -> json.containsKey((String) args[0]) || args[0].equals("map.later");
                case "isLoaded" -> json.containsKey((String) args[0]);
                case "type" -> "json";
                case "get" -> json.get((String) args[0]);
                case "ids" -> List.copyOf(json.keySet());
                case "generation" -> 0;
                case "path" -> args[0] + ".json";
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final PrefabLibrary prefabs;
    private final Exits exits;

    ExitCheckTest() {
        CommonKit.register(registry);
        TravelKit.register(registry);
        prefabs = new PrefabLibrary(registry, assets, new QuietEvents());
        exits = new Exits(assets, prefabs);
    }

    private static JsonValue map(String objects) {
        return MapDocumentTest.json("{ \"version\": 1, \"objects\": [ " + objects + " ] }");
    }

    private List<String> check(String set) {
        json.put("map.yard", map("{ \"name\": \"door\", \"set\": { " + set + " } }, "
                + "{ \"name\": \"s\", \"spawn\": \"player\" }"));
        World world = new World(false);
        new LevelLoader(assets, prefabs).load(world, "map.yard");
        return exits.check(world, "map.yard");
    }

    private static String to(String map, String arrival) {
        return "\"MapExit.map\": \"" + map + "\", \"MapExit.arrival\": \"" + arrival + "\"";
    }

    @Test
    void aRightExitHasNoWarning() {
        assertThat(check(ZONE + ", " + to("map.works", "gate"))).isEmpty();
        assertThat(check(ZONE + ", " + to("map.home", ""))).as("the player's place").isEmpty();
        assertThat(check(ZONE + ", " + to("map.yard", ""))).as("the same map").isEmpty();
        assertThat(check(ZONE + ", " + to("map.later", "x"))).as("of a group that is not loaded").isEmpty();
    }

    @Test
    void aTargetOrArrivalThatIsNotThereIsNamed() {
        assertThat(check(ZONE + ", " + to("map.none", "gate"))).singleElement().asString()
                .startsWith("map.yard, object \"door\": ").contains("\"map.none\", which does not exist");
        assertThat(check(ZONE + ", " + to("", "gate"))).singleElement().asString().contains("no map to lead to");
        assertThat(check(ZONE + ", " + to("prefab.crate", "gate"))).singleElement().asString().contains("is no map");
        assertThat(check(ZONE + ", " + to("map.works", ""))).singleElement().asString()
                .contains("spawn point \"player\", which map.works does not have");
    }

    @Test
    void anExitNeedsAZoneThatOnlyThePlayerSetsOff() {
        String works = to("map.works", "gate");
        assertThat(check(works)).singleElement().asString().contains("no TriggerZone");
        assertThat(check("\"TriggerZone.tag\": \"player\", " + works)).singleElement().asString()
                .contains("no trigger");
        assertThat(check("\"Collider.trigger\": true, \"TriggerZone.once\": true, " + works)).singleElement()
                .asString().contains("rolling barrel");
        assertThat(check("\"Collider.trigger\": true, \"TriggerZone.team\": 1, " + works)).isEmpty();
    }

    @Test
    void aNewExitIsRightAtOnce() {
        Schema schema = new Schema(registry);
        assertThat(Exits.canBeMade(schema)).isTrue();
        assertThat(exits.maps()).containsExactly("map.home", "map.works");
        for (String target : List.of("map.works", "map.home")) {
            JsonValue set = exits.make(target, schema).get("set");
            assertThat(set.getString("MapExit.arrival", null)).isEqualTo(target.equals("map.works") ? "gate" : null);
            String text = set.toJson(JsonWriter.OutputType.json);
            assertThat(check(text.substring(1, text.length() - 1))).isEmpty();
        }
    }
}
