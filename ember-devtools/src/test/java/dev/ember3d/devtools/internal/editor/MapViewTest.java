package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PointLight;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The editor's world following the open map (F3-058), through the game's loader and prefabs. */
class MapViewTest {

    private static final Map<String, JsonValue> JSON = Map.of("prefab.crate", MapDocumentTest.json(
            "{ \"version\": 1, \"components\": { \"Transform\": { \"scale\": [2, 2, 2], \"rotation\": [90, 0, 0] }, "
                    + "\"Outline\": { \"width\": 3 } } }"), "prefab.pole", MapDocumentTest.json(
            "{ \"version\": 1, \"components\": {}, \"children\": [ { \"name\": \"top\", \"position\": [0, 3, 0], "
                    + "\"components\": { \"Outline\": { \"width\": 1 } } } ] }"));

    private final World world = new World(true);
    private final MapDocument map = new MapDocument("map.yard",
            MapDocumentTest.json(MapDocumentTest.YARD.replace("  \"base\": \"room.yard\",\n", "")));
    private final MapView view = new MapView(world, loader(), map, null, null, id -> null);

    private static LevelLoader loader() {
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "contains", "isLoaded" -> JSON.containsKey((String) args[0]);
                    case "type" -> JSON.containsKey((String) args[0]) ? "json" : null;
                    case "get" -> JSON.get((String) args[0]);
                    case "generation" -> 0;
                    case "path" -> {
                        if (!JSON.containsKey((String) args[0])) {
                            throw new IllegalArgumentException("Unknown asset " + args[0]);
                        }
                        yield args[0] + ".json";
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new);
        return new LevelLoader(assets, new PrefabLibrary(registry, assets, new QuietEvents()));
    }

    private MapDocument.Item item(String name) {
        return map.state().items().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
    }

    private int entity(String name) {
        return view.entity(item(name).number());
    }

    private void change(MapDocument.Item item) {
        map.show(map.state().with(item));
        view.follow(map.state());
    }

    @Test
    void objectsAreWhatTheLoaderMakes() {
        view.follow(map.state());

        assertThat(world.entityCount()).isEqualTo(4);
        assertThat(world.get(entity("crate-1"), Outline.class).width).isEqualTo(4f);
        assertThat(world.get(entity("crate-2"), Outline.class).width).isEqualTo(3f);
        assertThat(world.get(entity("crate-2"), Transform.class).scale.epsilonEquals(new Vector3(4f, 4f, 4f), 1e-4f)).isTrue();
        assertThat(world.get(entity("start"), SpawnPoint.class).tag).isEqualTo("player");
        assertThat(world.get(entity("lamp"), PointLight.class).range).isEqualTo(8f);
        assertThat(view.number(entity("lamp"))).isEqualTo(item("lamp").number());
        assertThat(view.number(World.NONE)).isEqualTo(-1);
        assertThat(view.problems()).isEmpty();
        assertThat(world.entityCount()).as("checked in a world of its own").isEqualTo(4);
    }

    @Test
    void onlyWhatChangedIsMadeAgain() {
        view.follow(map.state());
        int crate = entity("crate-1");
        int lamp = entity("lamp");

        change(item("crate-1").withNumbers("position", 7f, 0f, 0f).withNumbers("rotation", 45f, 0f, 0f));
        assertThat(entity("crate-1")).as("moved and turned").isEqualTo(crate);
        Transform t = world.get(crate, Transform.class);
        assertThat(t.position.x).isEqualTo(7f);
        assertThat(t.rotation.getYaw()).as("with the prefab's own turn").isCloseTo(135f, within(0.01f));

        change(item("crate-1").withNumbers("scale", 3f, 3f, 3f));
        assertThat(world.get(entity("crate-1"), Transform.class).scale.x).isCloseTo(6f, within(1e-4f));
        assertThat(world.get(entity("crate-1"), Transform.class).rotation.getYaw()).isCloseTo(135f, within(0.01f));
        assertThat(entity("lamp")).isEqualTo(lamp);

        map.show(map.state().without(Set.of(item("lamp").number())));
        view.follow(map.state());
        assertThat(world.isAlive(lamp)).isFalse();
        assertThat(world.entityCount()).isEqualTo(3);
        view.clear();
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void childrenStandWhereTheirParentsPutThem() {
        view.follow(map.state());
        int crate = entity("crate-1");
        int lamp = entity("lamp");
        map.show(new MapTree(map.state()).reparented(java.util.List.of(item("crate-1").number()),
                item("lamp").number()));
        view.follow(map.state());
        assertThat(entity("crate-1")).as("not made again").isEqualTo(crate);
        assertThat(world.get(crate, Transform.class).position.epsilonEquals(2f, 0f, 0f, 1e-3f)).isTrue();

        change(item("lamp").withNumbers("position", 0f, 3f, 5f).withNumbers("rotation", 90f, 0f, 0f));
        Transform t = world.get(crate, Transform.class);
        assertThat(entity("crate-1")).isEqualTo(crate);
        assertThat(t.position.epsilonEquals(0f, 0f, 3f, 1e-3f)).as("%s", t.position).isTrue();
        assertThat(Math.abs(t.rotation.getYaw())).as("with the prefab's own turn").isCloseTo(180f, within(0.01f));
        assertThat(t.getParent()).isEqualTo(World.NONE);

        change(item("lamp").withNumbers("scale", 2f, 2f, 2f));
        assertThat(world.get(entity("crate-1"), Transform.class).scale.x).isCloseTo(4f, within(1e-3f));
        assertThat(view.number(entity("crate-1"))).isEqualTo(item("crate-1").number());
        assertThat(view.number(lamp)).as("made again").isEqualTo(-1);
        assertThat(world.entityCount()).isEqualTo(4);
        assertThat(view.problems()).isEmpty();
    }

    @Test
    void whatTheLoaderCannotMakeIsAMarkerUntilItIsRepaired() {
        view.follow(map.state());
        change(item("crate-2").with("prefab", new JsonValue("prefab.crat")));

        int number = item("crate-2").number();
        assertThat(view.isBroken(number)).isTrue();
        assertThat(world.get(view.entity(number), Transform.class).position.x).isEqualTo(4f);
        assertThat(view.problems()).hasSize(1).allMatch(p -> p.startsWith("map.yard, object \"crate-2\": "));

        change(item("crate-2").with("prefab", new JsonValue("prefab.crate")));
        assertThat(view.isBroken(number)).isFalse();
        assertThat(world.has(view.entity(number), Outline.class)).isTrue();
        assertThat(world.entityCount()).isEqualTo(4);
    }

    @Test
    void aMissingBaseIsAProblem() {
        map.show(map.state().withBase("room.none"));
        view.follow(map.state());
        assertThat(world.entityCount()).isEqualTo(4);
        assertThat(view.baseNames()).isEmpty();
        assertThat(view.problems()).hasSize(1).allMatch(p -> p.contains("room.none"));
    }

    @Test
    void aClickOnAChildOfAPrefabIsAClickOnItsObject() {
        view.follow(map.state());
        change(item("crate-2").with("prefab", new JsonValue("prefab.pole"))
                .with("set", MapDocumentTest.json("{ \"top.Outline.width\": 6 }")));
        IntArray below = new IntArray();
        world.transforms().getChildren(entity("crate-2"), below);

        assertThat(below.size).isEqualTo(1);
        assertThat(world.get(below.get(0), Outline.class).width).isEqualTo(6f);
        assertThat(view.number(below.get(0))).isEqualTo(item("crate-2").number());
        change(item("crate-2").with("prefab", new JsonValue("prefab.crate")).with("set", null));
        assertThat(world.isAlive(below.get(0))).as("the children go with the object").isFalse();
    }

    /** Hidden in the editor only (F3-107): the map does not change. */
    @Test
    void aHiddenObjectShowsNothingAndComesBackWhole() {
        view.follow(map.state());
        int number = item("crate-1").number();
        int before = entity("crate-1");
        assertThat(world.has(before, Outline.class)).isTrue();
        view.hide(Set.of(number), Set.of(Outline.class));
        view.follow(map.state());
        assertThat(entity("crate-1")).isEqualTo(before);
        assertThat(world.has(before, Outline.class)).isFalse();
        change(item("crate-1").withNumbers("position", 1f, 2f, 3f));
        assertThat(world.has(entity("crate-1"), Outline.class)).as("moved and still hidden").isFalse();
        view.hide(Set.of(), Set.of());
        view.follow(map.state());
        assertThat(world.has(entity("crate-1"), Outline.class)).isTrue();
        assertThat(world.get(entity("crate-1"), Transform.class).position.y).isEqualTo(2f);
    }
}
