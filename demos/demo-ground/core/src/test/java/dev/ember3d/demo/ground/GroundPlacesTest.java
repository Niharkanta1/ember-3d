package dev.ember3d.demo.ground;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.physics.PhysicsPlaceSolids;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.GroundRule;
import dev.ember3d.kit.procgen.PlaceChecks;
import dev.ember3d.kit.procgen.Places;
import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.scene3d.MapFile;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The demo's hand-made places pass their checks wherever the generator sets them (F3-090): no floor over a floor,
 * every gate reached on foot from the first (not through water deeper than wading), and the lifts within the
 * footprint, on many seeds. The game does not check them while it plays; this test does it for every place in the data.
 */
class GroundPlacesTest {

    /** Seeds tried; 7 is the demo's own. */
    private static final long[] SEEDS = {1L, 2L, 3L, 7L, 11L};

    private final GdxAssets assets;
    private final PrefabLibrary prefabs;

    GroundPlacesTest() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8), "demo"),
                path -> Gdx.files.local(path.startsWith("assets/") ? path : "assets/" + path));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new GroundDemoComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(true));
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @AfterEach
    void close() {
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    @Test
    void everyPlacePassesItsChecksWhereverItIsSet() {
        Places places = GroundWorldData.places(id -> assets.get(id, JsonValue.class));
        assertThat(places.size()).isEqualTo(4);
        SectorGenerator generator = GroundWorldData.generator(id -> assets.get(id, JsonValue.class), places);
        Themes themes = Themes.load(assets, "theme.");
        PlaceChecks checks = new PlaceChecks(new PhysicsPlaceSolids(prefabs));
        Map<String, Integer> seen = new TreeMap<>();
        int arenasDeepest = 0;
        for (long seed : SEEDS) {
            GroundRule rule = new GroundRule(seed, themes, places);
            for (int sx = -1; sx <= 1; sx++) {
                for (int sz = -1; sz <= 0; sz++) {
                    SectorLayout layout = generator.generate(seed, sx, sz);
                    for (int r = 0; r < layout.roomCount(); r++) {
                        AreaPlan plan = rule.plan(layout, r);
                        if (plan.place() == null) {
                            continue;
                        }
                        String id = plan.place().rules().id;
                        MapFile map = MapFile.read(id, assets.get(id, JsonValue.class), new ArrayList<>());
                        checks.require(map, AreaGround.of(rule, plan));
                        seen.merge(id, 1, Integer::sum);
                        if (id.equals("map.place-arena")) {
                            arenasDeepest++;
                        }
                    }
                }
            }
        }
        assertThat(seen).as("each place is set and passes").containsOnlyKeys("map.place-arena", "map.place-lifts",
                "map.place-hollow", "map.place-ruins");
        assertThat(arenasDeepest).as("one arena in each sector, at its deepest room").isEqualTo(SEEDS.length * 3 * 2);
    }
}
