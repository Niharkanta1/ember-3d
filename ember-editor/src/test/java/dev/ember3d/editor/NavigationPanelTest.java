package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavLinkKind;
import dev.ember3d.nav.NavLinkRules;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.tools.assets.AssetTools;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the Navigation panel does (F3-117), with the house and the cottage of demo-tiles. */
class NavigationPanelTest {

    private static final Path DEMO = Path.of("..", "demos", "demo-tiles", "core", "assets");
    private static final String MAP = "maps/house.map.json";

    @TempDir
    Path dir;

    private GdxAssets assets;

    @BeforeEach
    void open() throws IOException {
        for (String each : List.of("maps", "tilemaps", "tilesets", "models")) {   // no pictures: there is no window
            try (Stream<Path> files = Files.list(DEMO.resolve(each))) {
                Files.createDirectories(dir.resolve(each));
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    Files.copy(file, dir.resolve(each).resolve(file.getFileName()));
                }
            }
        }
        StringBuilder manifest = new StringBuilder("{ \"version\": 1, \"assets\": [");
        for (String line : Files.readAllLines(DEMO.resolve("manifest.json"))) {
            if (line.matches(".*\"path\": \"(maps|tilemaps|tilesets|models)/.*")) {
                manifest.append(manifest.toString().endsWith("[") ? "\n" : ",\n").append(line.replaceAll(",\\s*$", ""));
            }
        }
        Files.writeString(dir.resolve("manifest.json"), manifest + "\n] }\n");
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(dir.resolve("manifest.json")), "test"),
                path -> Gdx.files.absolute(dir.resolve(path).toAbsolutePath().toString()));
        assets.loadGroup("global").finish();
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

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    private NavInput input(String text) {
        return NavFiles.input(assets, new DefaultEventBus(false), "map.house", text);
    }

    @Test
    void aMapIsBuiltBakedAndKnownAsOldAfterAChange() throws IOException {
        String text = Files.readString(dir.resolve(MAP));
        NavMeshSettings settings = new NavMeshSettings();
        settings.cellSize = 0.2f;
        settings.agentHeight = 1.7f;
        assertThat(NavFiles.settings(dir, "map.house", MAP)).as("not baked yet").isNull();

        NavInput input = input(text);
        NavMesh mesh = new NavMeshBuilder(settings).build(input);
        assertThat(mesh.polygonCount()).isPositive();
        assertThat(NavFiles.bake(dir, "map.house", MAP, mesh, input, settings)).isEqualTo("maps/house.navmesh");

        assertThat(Files.readString(dir.resolve("manifest.json"))).contains("\"nav.house\"");
        NavMeshSettings read = NavFiles.settings(dir, "map.house", MAP);
        assertThat(read.hash()).isEqualTo(settings.hash());
        byte[] bytes = Files.readAllBytes(dir.resolve("maps/house.navmesh"));
        NavMesh again = NavMeshBytes.readBaked(bytes, read, input(text));
        assertThat(again).as("read as a game does").isNotNull();
        NavMeshPath way = new NavMeshPath();
        new NavQuery(again).findPath(new Vector3(15f, 0f, 17f), new Vector3(15f, 3f, 17f), new NavFilter(), way);
        assertThat(way.partial()).as("up the stairs").isFalse();
        assertThat(way.length()).isGreaterThan(5f);

        String moved = text.replaceFirst("\"tilemap.house\"", "\"tilemap.house\", \"position\": [1, 0, 0]");
        assertThat(moved).isNotEqualTo(text);
        assertThat(NavMeshBytes.readBaked(bytes, read, input(moved))).as("the house stands elsewhere").isNull();

        String bake = Files.readString(dir.resolve(NavFiles.BAKE));
        NavFiles.bake(dir, "map.house", MAP, mesh, input, settings);
        assertThat(Files.readString(dir.resolve(NavFiles.BAKE))).as("the same again").isEqualTo(bake);
    }

    /** The Gradle task bakes maps with tiles too, to the same bytes. */
    @Test
    void theTaskBakesTheSame() throws IOException {
        NavMeshSettings settings = new NavMeshSettings();
        NavInput input = input(Files.readString(dir.resolve(MAP)));
        NavFiles.bake(dir, "map.house", MAP, new NavMeshBuilder(settings).build(input), input, settings);
        byte[] ours = Files.readAllBytes(dir.resolve("maps/house.navmesh"));
        Files.delete(dir.resolve("maps/house.navmesh"));

        AssetTools.main(new String[] {"bake", "--assets=" + dir});

        assertThat(Files.readAllBytes(dir.resolve("maps/house.navmesh"))).isEqualTo(ours);
        Gdx.app = stub(Application.class);   // the task has put its own away
        Gdx.gl = stub(GL20.class);
        Gdx.gl20 = Gdx.gl;
    }

    @Test
    void theRulesForFoundLinksAreKept() throws IOException {
        String text = Files.readString(dir.resolve(MAP));
        NavMeshSettings settings = new NavMeshSettings();
        settings.links = new NavLinkRules();
        for (float drop : new float[] {3f, 4.5f}) {
            settings.links.maxDrop = drop;
            NavInput input = input(text);
            NavFiles.bake(dir, "map.house", MAP, new NavMeshBuilder(settings).build(input), input, settings);
            assertThat(Files.readString(dir.resolve(NavFiles.BAKE)))
                    .contains(drop == 3f ? "\"links\": true" : "\"links\": { \"maxDrop\": 4.5 }");
            NavMeshSettings read = NavFiles.settings(dir, "map.house", MAP);
            assertThat(read.hash()).isEqualTo(settings.hash());
            assertThat(NavMeshBytes.readBaked(Files.readAllBytes(dir.resolve("maps/house.navmesh")), read,
                    input(text))).as("read as a game does").isNotNull();
        }
    }

    @Test
    void otherMapsStayInTheBakeFile() throws IOException {
        Files.createDirectories(dir.resolve("nav"));
        Files.writeString(dir.resolve(NavFiles.BAKE), "{ \"areas\": [\"mud\"], \"meshes\": [\n"
                + "  { \"level\": \"maps/other.map.json\", \"settings\": { \"cellSize\": 0.5 } } ] }");
        NavInput input = input(Files.readString(dir.resolve(MAP)));
        NavMeshSettings settings = new NavMeshSettings();
        NavFiles.bake(dir, "map.house", MAP, new NavMeshBuilder(settings).build(input), input, settings);

        assertThat(Files.readString(dir.resolve(NavFiles.BAKE))).contains("\"areas\": [\"mud\"]")
                .contains("{ \"level\": \"maps/other.map.json\", \"settings\": { \"cellSize\": 0.5 } }")
                .contains("{ \"level\": \"" + MAP + "\", \"settings\": {} }");
    }

    @Test
    void aLinksEndsAreMovedInTheWorldAndKeptInItsOwnFrame() {
        JsonValue link = NavFiles.link(NavLinkKind.LADDER, true, new Vector3(), new Vector3(0f, 3f, 1f));
        Matrix4 pose = new Matrix4().setToTranslation(10f, 0f, 5f).rotate(Vector3.Y, 90f);

        assertThat(link.getString("kind")).isEqualTo("ladder");
        assertThat(link.getBoolean("bothWays")).isTrue();
        Vector3 end = NavFiles.end(link, "end", pose);
        assertThat(end.epsilonEquals(11f, 3f, 5f, 0.01f)).as(end.toString()).isTrue();

        JsonValue moved = NavFiles.withEnd(link, "end", new Vector3(12f, 1f, 5f), pose);
        assertThat(NavFiles.end(moved, "end", pose).epsilonEquals(12f, 1f, 5f, 0.02f)).isTrue();
        assertThat(NavFiles.end(moved, "start", pose).epsilonEquals(10f, 0f, 5f, 0.02f)).isTrue();
        assertThat(moved.getString("kind")).isEqualTo("ladder");
        assertThat(NavFiles.end(link, "end", pose)).as("the old one is as it was").isEqualTo(end);
    }
}
