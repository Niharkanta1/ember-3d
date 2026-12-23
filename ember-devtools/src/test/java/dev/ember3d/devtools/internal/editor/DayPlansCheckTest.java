package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.Animator;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Schedule;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the editor says about schedules (F3-136, criterion 6). */
class DayPlansCheckTest {

    private static final String SMITH = """
            { "version": 1, "id": "smith", "day": [ { "from": "06:30", "place": "forge", "clip": "Hammer" },
                { "from": "22:00", "place": "bed", "by": "door" } ] }
            """;

    private final Map<String, Object> all = new TreeMap<>(Map.of(
            "schedule.smith", MapDocumentTest.json(SMITH),
            "map.inn", MapDocumentTest.json("{ \"version\": 1, \"objects\": [ { \"name\": \"b\", \"spawn\": \"bed\" }"
                    + " ] }"),
            "map.mill", MapDocumentTest.json("{ \"version\": 1, \"objects\": [ { \"name\": \"f\", "
                    + "\"spawn\": \"forge\" }, { \"name\": \"d\", \"spawn\": \"door\" } ] }")));
    private final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(),
            new Class<?>[] {Assets.class}, (proxy, method, args) -> switch (method.getName()) {
                case "contains", "isLoaded" -> all.containsKey((String) args[0]);
                case "type" -> all.get((String) args[0]) instanceof SceneAsset ? "model" : "json";
                case "get" -> all.get((String) args[0]);
                case "ids" -> List.copyOf(all.keySet());
                case "generation" -> 0;
                case "path" -> args[0].toString().replace("map.", "maps/") + ".map.json";
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final World world = new World(false);
    private int smith;
    private DayPlans plans;

    @BeforeEach
    void load() {
        SceneAsset model = new SceneAsset();
        model.animations = new Array<>();
        Animation hammer = new Animation();
        hammer.id = "Hammer";
        model.animations.add(hammer);
        ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new);
        if (!registry.types().contains(SpawnPoint.class)) {
            registry.register(SpawnPoint.class, SpawnPoint::new);
        }
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new QuietEvents());
        new LevelLoader(assets, prefabs).load(world, "map.mill");
        all.put("model.smith", model);
        smith = world.create();
        world.setName(smith, "smith");
        world.add(smith, new Transform());
        world.add(smith, new Model("model.smith"));
        world.add(smith, new Animator());
        world.add(smith, new Brain());
        world.add(smith, new Walker());
        world.add(smith, new Intent());
        world.add(smith, new Schedule()).id = "smith";
        plans = new DayPlans(assets, new Quests(assets, new Exits(assets, prefabs)));
    }

    private List<String> check() {
        return plans.check(world, "map.mill");
    }

    private void change(String from, String to) {
        all.put("schedule.smith", MapDocumentTest.json(SMITH.replace(from, to)));
    }

    @Test
    void whatIsRightHasNoWarning() {
        assertThat(check()).isEmpty();
        assertThat(plans.ids()).containsExactly("smith");
    }

    @Test
    void aPlaceThatNoMapHasIsNamed() {
        change("\"bed\"", "\"bde\"");
        assertThat(check()).containsExactly("schedule.smith: no map has a spawn point \"bde\"");
        change("\"door\"", "\"dor\"");
        assertThat(check()).containsExactly("schedule.smith: no map has a spawn point \"dor\"");
    }

    @Test
    void mistakesInFilesAndPeopleAreNamed() {
        change("Hammer", "Hamer");
        assertThat(check()).singleElement().asString().contains("\"smith\"", "has no clip \"Hamer\"");
        change("06:30", "6");
        assertThat(check()).hasSize(2).first().asString().contains("entry 1: from must be an hour");
        change("", "");
        all.put("schedule.other", all.get("schedule.smith"));
        assertThat(check()).singleElement().asString().contains("in another file too");
        all.remove("schedule.other");
        world.remove(smith, Walker.class);
        world.get(smith, Schedule.class).id = "smiht";
        assertThat(check()).hasSize(2).anyMatch(w -> w.contains("no schedule \"smiht\""))
                .anyMatch(w -> w.contains("no Walker"));
    }
}
