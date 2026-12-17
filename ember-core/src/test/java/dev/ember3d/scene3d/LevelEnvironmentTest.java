package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The environment a level or map names (F3-072). */
class LevelEnvironmentTest {

    @TempDir
    Path dir;
    private GdxAssets assets;
    private LevelLoader loader;
    private final World world = new World(true);

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void load() throws IOException {
        level("plain", "");
        level("day", ", \"extras\": { \"environment\": \"env.day\" }");
        level("twice", ", \"extras\": { \"environment\": \"env.day\" } }, { \"name\": \"b\","
                + " \"extras\": { \"environment\": \"env.day\" }");
        level("torn", ", \"extras\": { \"environment\": \"env.day\" } }, { \"name\": \"b\","
                + " \"extras\": { \"environment\": \"env.dusk\" }");
        level("lost", ", \"extras\": { \"environment\": \"env.dawn\" }");
        Files.writeString(dir.resolve("any.env.json"), "{ \"version\": 1 }");
        StringBuilder m = new StringBuilder("{ \"version\": 1, \"assets\": [");
        for (String id : new String[] {"plain", "day", "twice", "torn", "lost"}) {
            m.append("{ \"id\": \"level.").append(id).append("\", \"path\": \"").append(id)
                    .append(".gltf\", \"type\": \"model\", \"group\": \"g\" },");
        }
        m.append("{ \"id\": \"env.day\", \"path\": \"any.env.json\", \"type\": \"environment\", \"group\": \"g\" },"
                + "{ \"id\": \"env.dusk\", \"path\": \"any.env.json\", \"type\": \"environment\", \"group\": \"g\" }"
                + "] }");
        assets = new GdxAssets(AssetManifest.parse(m.toString(), "test manifest"),
                path -> new FileHandle(dir.resolve(path).toFile()));
        assets.loadGroup("g").finish();
        ComponentRegistry registry = new ComponentRegistry()
                .register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new);
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    private void level(String name, String extras) throws IOException {
        int nodes = extras.contains("}, {") ? 2 : 1;
        Files.writeString(dir.resolve(name + ".gltf"), "{ \"asset\": { \"version\": \"2.0\" }, \"scene\": 0, "
                + "\"scenes\": [{ \"nodes\": [" + (nodes == 2 ? "0, 1" : "0") + "] }], "
                + "\"nodes\": [{ \"name\": \"a\"" + extras + " }] }");
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private static JsonValue map(String keys) {
        return new JsonReader().parse("{ \"version\": 1, " + keys.replace('\'', '"') + " \"objects\": [] }");
    }

    private LevelException refused(JsonValue map) {
        return catchThrowableOfType(LevelException.class, () -> loader.loadData(world, "map.yard", map));
    }

    @Test
    void aNodeNamesTheLevelsEnvironment() {
        assertThat(loader.load(world, "level.plain").environment()).isNull();
        assertThat(loader.load(world, "level.day").environment()).isEqualTo("env.day");
        assertThat(loader.load(world, "level.twice").environment()).as("the same one twice").isEqualTo("env.day");
        assertThat(Gdx.app).isNotNull();
    }

    @Test
    void twoNodesMustNotNameDifferentOnes() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader.load(world, "level.torn"));

        assertThat(e.problems()).containsExactly("level.torn, node \"b\": names the environment 'env.dusk', but "
                + "level.torn, node \"a\" names 'env.day'");
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void itMustBeInTheManifestAndBeOne() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader.load(world, "level.lost"));
        assertThat(e.problems())
                .containsExactly("level.lost, node \"a\": the manifest has no environment 'env.dawn'");
        assertThat(refused(map("'environment': 'level.day',")).problems())
                .containsExactly("map.yard: the manifest has no environment 'level.day'");
    }

    @Test
    void aMapNamesItBesideItsBase() {
        assertThat(loader.loadData(world, "map.yard", map("")).environment()).isNull();
        assertThat(loader.loadData(world, "map.yard", map("'environment': 'env.dusk',")).environment())
                .isEqualTo("env.dusk");
    }

    @Test
    void aMapTakesItsBasesAndMustNotNameAnother() {
        assertThat(loader.loadData(world, "map.yard", map("'base': 'level.day',")).environment())
                .isEqualTo("env.day");
        assertThat(refused(map("'base': 'level.day', 'environment': 'env.dusk',")).problems())
                .containsExactly("level.day, node \"a\": names the environment 'env.day', but map.yard names "
                        + "'env.dusk'");
    }

    @Test
    void aLoaderThatIsNotStrictKeepsTheFirst() {
        Level level = loader.setStrict(false).load(world, "level.torn");

        assertThat(level.environment()).isEqualTo("env.day");
        assertThat(level.problems()).hasSize(1);
    }

    @Test
    void itMustBeText() {
        assertThat(refused(map("'environment': 4,")).problems())
                .containsExactly("map.yard: \"environment\" must be text");
    }
}
