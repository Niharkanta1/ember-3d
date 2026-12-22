package dev.ember3d.terrain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.Model;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelLoader;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Terrain files, what is asked of them, and the chunks they become (F3-113). */
class TerrainTest {

    static final String STYLE = """
            { "version": 1, "data": "heights.hills", "layers": [ { "name": "grass", "color": "#6f9a4c",
                    "step": "soft" },
              { "name": "rock", "nav": "block" }, { "name": "sand" } ],
              "steep": { "layer": "rock", "from": 40, "to": 50 } }
            """;

    @TempDir
    Path folder;
    private GdxAssets assets;
    private final World world = new World(true);
    private final ComponentRegistry registry = new ComponentRegistry();
    private final Map<Integer, float[]> solid = new HashMap<>();

    @BeforeEach
    void open() {
        HeadlessGdx.install();
        registry.registerLevelWord(new LevelWord() {
            @Override
            public String key() {
                return "body";
            }

            @Override
            public List<String> values() {
                return List.of("box");
            }

            @Override
            public String apply(World world, int entity, MeshRef mesh, String value) {
                return null;
            }

            @Override
            public void applyHeights(World world, int entity, float[] heights, int side, float spacing) {
                assertThat(heights).hasSize(side * side);
                solid.put(entity, heights);
            }
        });
    }

    @AfterEach
    void close() {
        if (assets != null) {
            assets.dispose();
        }
        HeadlessGdx.clear();
    }

    /** Hills of 128 x 192 m with a hole at sample (70, 30). */
    static TerrainData hills() {
        TerrainData d = new TerrainData(128, 192, 1f, -20f, 40f);
        for (int z = 0; z < d.samplesZ(); z++) {
            for (int x = 0; x < d.samplesX(); x++) {
                d.setHeight(x, z, (float) (5 * Math.sin(x * 0.07) * Math.cos(z * 0.05) + Math.sin(x * 0.4 + z * 0.3)));
                d.setWeights(x, z, x, 0, z, 0.01f);
            }
        }
        d.setHole(70, 30, true);
        return d;
    }

    private void assets(TerrainData data, String map) throws Exception {
        Files.write(folder.resolve("hills.terrain"), data.write());
        Files.writeString(folder.resolve("hills.terrain.json"), STYLE);
        Files.writeString(folder.resolve("m.json"), map);
        assets = new GdxAssets(AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "heights.hills", "path": "hills.terrain", "type": "binary", "group": "all" },
                  { "id": "terrain.hills", "path": "hills.terrain.json", "type": "json", "group": "all" },
                  { "id": "map.m", "path": "m.json", "type": "json", "group": "all" } ] }
                """, "test"), path -> Gdx.files.absolute(folder.resolve(path).toString()));
        assets.loadGroup("all").finish();
    }

    private Terrain terrain(TerrainData data) throws Exception {
        assets(data, "{ \"version\": 5, \"objects\": [] }");
        List<String> problems = new ArrayList<>();
        Terrain out = Terrain.read(assets, "terrain.hills", new Vector3(100f, 3f, 0f), problems);
        assertThat(problems).isEmpty();
        return out;
    }

    @Test
    void aFileIsReadAsItWasWritten() {
        TerrainData d = hills();
        byte[] file = d.write();
        TerrainData back = TerrainData.read(file);
        assertThat(back.write()).isEqualTo(file);
        assertThat(back.cellsZ()).isEqualTo(192);
        for (int i = 0; i < 2000; i++) {
            int x = i * 7 % 129;
            int z = i * 13 % 193;
            assertThat(back.height(x, z)).isEqualTo(d.height(x, z));
            assertThat(back.hole(x, z)).isEqualTo(x == 70 && z == 30);
            int sum = 0;
            for (int l = 0; l < 4; l++) {
                assertThat(back.weight(x, z, l)).isEqualTo(d.weight(x, z, l));
                sum += back.weight(x, z, l);
            }
            assertThat(sum).isEqualTo(255);
        }
        assertThat(d.height(5, 5)).isCloseTo((float) (5 * Math.sin(0.35) * Math.cos(0.25) + Math.sin(3.5)),
                within(d.step()));
        assertThat(file.length).isLessThan(100_000);
    }

    @Test
    void aBadFileSaysWhatIsWrong() {
        byte[] file = hills().write();
        assertThatThrownBy(() -> TerrainData.read(new byte[40])).hasMessageContaining("no .terrain file");
        byte[] newer = file.clone();
        newer[7] = 9;
        assertThatThrownBy(() -> TerrainData.read(newer)).hasMessageContaining("version 9").hasMessageContaining(
                "newer engine");
        byte[] broken = file.clone();
        broken[file.length / 2] ^= 5;
        assertThatThrownBy(() -> TerrainData.read(broken)).hasMessageContaining("damaged");
        assertThatThrownBy(() -> TerrainData.read(java.util.Arrays.copyOf(file, file.length / 2)))
                .hasMessageContaining("damaged");
        assertThatThrownBy(() -> new TerrainData(100, 64, 1f, 0f, 10f)).hasMessageContaining("multiple of 64");
        assertThatThrownBy(() -> new TerrainData(64, 64, 3f, 0f, 10f)).hasMessageContaining("spacing");
    }

    @Test
    void whatIsAskedIsWhatIsDrawn() throws Exception {
        Terrain t = terrain(hills());
        t.place(world, registry, null);
        assertThat(t.waiting()).isEqualTo(6);
        assertThat(t.update(0L)).isTrue();
        assertThat(t.waiting()).isEqualTo(5);
        assertThat(t.update(Long.MAX_VALUE)).isFalse();
        Random random = new Random(4);
        int tested = 0;
        var chunks = world.family(Model.class).entities();
        assertThat(chunks.size).isEqualTo(6);
        for (int e = 0; e < chunks.size; e++) {
            Mesh mesh = assets.get(world.get(chunks.get(e), Model.class).asset, SceneAsset.class).scene.model.meshes
                    .first();
            Vector3 at = world.get(chunks.get(e), Transform.class).position;
            float[] v = new float[mesh.getNumVertices() * 10];
            short[] idx = new short[mesh.getNumIndices()];
            mesh.getVertices(v);
            mesh.getIndices(idx);
            for (int k = 0; k < 400; k++) {   // a place in a triangle that is drawn
                int tri = random.nextInt(idx.length / 3) * 3;
                float a = 0.1f + 0.4f * random.nextFloat();
                float b = 0.1f + 0.4f * random.nextFloat();
                float[] w = {a, b, 1f - a - b};
                Vector3 p = new Vector3(at);
                for (int c = 0; c < 3; c++) {
                    int o = (idx[tri + c] & 0xffff) * 10;
                    p.add(v[o] * w[c], v[o + 1] * w[c], v[o + 2] * w[c]);
                }
                assertThat(t.heightAt(p.x, p.z)).isCloseTo(p.y, within(0.001f));
                Vector3 hit = new Vector3();
                assertThat(t.raycast(new Vector3(p.x, 60f, p.z), new Vector3(0f, -2f, 0f), 100f, hit)).isTrue();
                assertThat(hit.y).isCloseTo(p.y, within(0.001f));
                tested++;
            }
        }
        assertThat(tested).isEqualTo(2400);
    }

    @Test
    void neighboursMeetAndAHoleIsOpen() throws Exception {
        TerrainData d = hills();
        Terrain t = terrain(d);
        List<String> names = new ArrayList<>();
        t.place(world, registry, (entity, name) -> names.add(name));
        t.update(Long.MAX_VALUE);
        assertThat(names).containsExactly("0,0", "1,0", "0,1", "1,1", "0,2", "1,2");
        Map<String, float[]> edge = new HashMap<>();
        var chunks = world.family(Model.class).entities();
        int triangles = 0;
        for (int e = 0; e < chunks.size; e++) {
            Mesh mesh = assets.get(world.get(chunks.get(e), Model.class).asset, SceneAsset.class).scene.model.meshes
                    .first();
            triangles += mesh.getNumIndices() / 3;
            Vector3 at = world.get(chunks.get(e), Transform.class).position;
            float[] v = new float[mesh.getNumVertices() * 10];
            mesh.getVertices(v);
            for (int i = 0; i < v.length; i += 10) {
                float[] own = java.util.Arrays.copyOfRange(v, i, i + 10);
                own[0] += at.x;
                own[2] += at.z;
                float[] other = edge.put(own[0] + " " + own[2], own);
                assertThat(other == null || java.util.Arrays.equals(other, own)).isTrue();   // no crack, no seam
            }
        }
        assertThat(triangles).isEqualTo(128 * 192 * 2 - 6);
        // sample (70, 30) lies at 100 - 64 + 70, -96 + 30
        assertThat(t.heightAt(106f, -66f)).isNaN();
        assertThat(t.heightAt(105.2f, -66.5f)).isNaN();
        assertThat(t.heightAt(106.9f, -66.8f)).isNotNaN();   // the far half of a cell it touches
        assertThat(t.layerAt(106f, -66f)).isEqualTo(-1);
        assertThat(t.raycast(new Vector3(106f, 60f, -66f), new Vector3(0f, -1f, 0f), 100f, new Vector3())).isFalse();
        assertThat(solid).hasSize(6);
        assertThat(solid.values().stream().mapToInt(h -> {
            int missing = 0;
            for (float each : h) {
                missing += Float.isNaN(each) ? 1 : 0;
            }
            return missing;
        }).sum()).isEqualTo(1);
        assertThat(t.heightAt(100f - 64.1f, 0f)).isNaN();
        assertThat(t.heightAt(100f + 64f, 96f)).isNotNaN();

        t.release();
        assertThat(world.family(Model.class).entities().size).isZero();
    }

    @Test
    void slopesAndLayers() throws Exception {
        TerrainData d = new TerrainData(64, 64, 1f, 0f, 100f);
        for (int z = 0; z <= 64; z++) {
            for (int x = 0; x <= 64; x++) {
                d.setHeight(x, z, Math.max(0, x - 32) * 1.2f);   // flat, then 50 degrees
                d.setWeights(x, z, z < 32 ? 1 : 0, 0, z < 32 ? 0 : 1, 0);
            }
        }
        Terrain t = terrain(d);
        assertThat(t.slopeAt(80f, 0f)).isZero();
        assertThat(t.slopeAt(110f, 0f)).isCloseTo(50.2f, within(0.1f));
        assertThat(t.normalAt(110f, 0f, new Vector3()).x).isCloseTo(-0.768f, within(0.001f));
        assertThat(t.layerName(t.layerAt(80f, -20f))).isEqualTo("grass");
        assertThat(t.layerStep(0)).isEqualTo("soft");
        assertThat(t.layerName(t.layerAt(80f, 20f))).isEqualTo("sand");
        assertThat(t.layerName(t.layerAt(110f, 20f))).isEqualTo("rock");

        Vector3 hit = new Vector3();   // along the flat ground into the slope: at 10 m of height
        assertThat(t.raycast(new Vector3(70f, 13f, 0.3f), new Vector3(1f, 0f, 0f), 100f, hit)).isTrue();
        assertThat(hit.x).isCloseTo(100f + 10f / 1.2f, within(0.001f));
        assertThat(hit.z).isEqualTo(0.3f);
        assertThat(t.raycast(new Vector3(70f, 13f, 0.3f), new Vector3(1f, 0f, 0f), 30f, hit)).isFalse();

        NavGrid grid = new NavGrid(64, 64, 1f, 68f, -32f);
        t.fillGrid(grid, new NavAgent());
        assertThat(grid.height(10, 10)).isEqualTo(3f);
        assertThat(grid.isWalkable(10, 10)).isTrue();
        assertThat(grid.link(50, 10, 0, new NavAgent())).isNotEqualTo(dev.ember3d.navgrid.LinkKind.WALK);
    }

    @Test
    void aWalkerFollowsTheGroundAndNotUpAWall() throws Exception {
        TerrainData d = new TerrainData(64, 64, 1f, 0f, 100f);
        for (int z = 0; z <= 64; z++) {
            for (int x = 0; x <= 64; x++) {
                d.setHeight(x, z, z < 32 ? Math.max(0, x - 32) * 0.5f : Math.max(0, x - 32) * 2f);
            }
        }
        Terrain t = terrain(d);
        int gentle = world.create();
        world.add(gentle, new Transform()).teleport(90f, 0f, -20f);
        world.add(gentle, new TerrainWalker());
        int steep = world.create();
        world.add(steep, new Transform()).teleport(90f, 0f, 10f);
        world.add(steep, new TerrainWalker());
        TerrainWalkSystem system = new TerrainWalkSystem(world, t);
        for (int i = 0; i < 400; i++) {
            world.get(gentle, Transform.class).position.x += 0.05f;
            world.get(steep, Transform.class).position.add(0.05f, 0f, 0.02f);
            system.process(gentle, 1f / 60f);
            system.process(steep, 1f / 60f);
        }
        Vector3 up = world.get(gentle, Transform.class).position;
        assertThat(up.x).isCloseTo(110f, within(0.01f));
        assertThat(up.y).isCloseTo(8f, within(0.05f));
        Vector3 held = world.get(steep, Transform.class).position;
        assertThat(held.x).isLessThan(100.2f);
        assertThat(held.z).isCloseTo(18f, within(0.1f));   // it slid along
        for (int i = 0; i < 4000; i++) {
            world.get(gentle, Transform.class).position.z -= 0.05f;
            system.process(gentle, 1f / 60f);
        }
        assertThat(world.get(gentle, Transform.class).position.z).isGreaterThanOrEqualTo(-32f);
    }

    @Test
    void aMapBringsItsTerrain() throws Exception {
        assets(hills(), "{ \"version\": 5, \"objects\": [], \"terrain\": { \"map\": \"terrain.hills\", \"position\": "
                + "[0, 2, 0] } }");
        LevelLoader loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
        Level level = loader.load(world, "map.m");
        assertThat(level.terrain().heightAt(0f, 0f)).isEqualTo(2f + hills().height(64, 96));
        assertThat(level.entities().size).isEqualTo(6);
        assertThat(world.name(level.entities().get(0))).isEqualTo("terrain 0,0");
        assertThat(solid.values().iterator().next()[0]).isLessThan(10f);   // over the entity, which is 2 m up
        String material = world.get(level.entities().get(0), Model.class).material;
        assertThat(assets.type(material)).isEqualTo("material");
        level.unload();
        assertThat(world.family(Transform.class).entities().size).isZero();
        assertThat(assets.contains(material)).isFalse();

        assertThatThrownBy(() -> loader.loadData(world, "m", new JsonReader().parse(
                "{ \"version\": 5, \"objects\": [], \"terrain\": { \"map\": \"terrain.none\" } }")))
                .isInstanceOf(LevelException.class).hasMessageContaining("'terrain.none' is no loaded terrain");
        assertThatThrownBy(() -> loader.loadData(world, "m", new JsonReader().parse(
                "{ \"version\": 4, \"objects\": [], \"terrain\": { \"map\": \"terrain.hills\" } }")))
                .hasMessageContaining("needs version 5");
    }

    @Test
    void settingsAreChecked() throws Exception {
        assets(hills(), "{}");
        List<String> problems = new ArrayList<>();
        assertThat(Terrain.read(assets, "t", new JsonReader().parse("""
                { "version": 1, "look": "oil", "layers": [ { "name": "a", "color": "red" }, { "name": "a" },
                  { "texture": "texture.none" }, {}, {} ], "steep": { "layer": "ice" }, "fish": 1 }
                """), hills(), null, null, problems)).isNotNull();
        assertThat(problems).anyMatch(p -> p.contains("toon or pbr")).anyMatch(p -> p.contains("#rrggbb"))
                .anyMatch(p -> p.contains("another layer is called \"a\"")).anyMatch(p -> p.contains("texture.none"))
                .anyMatch(p -> p.contains("up to 4 layers")).anyMatch(p -> p.contains("\"ice\""))
                .anyMatch(p -> p.contains("unknown key \"fish\"")).anyMatch(p -> p.contains("\"data\" is needed"));
    }

    @Test
    void askingMakesNoGarbage() throws Exception {
        Terrain t = terrain(hills());
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        Vector3 from = new Vector3();
        Vector3 way = new Vector3(1f, -0.2f, 0.4f);
        Vector3 out = new Vector3();
        long before = 0;
        float sum = 0;
        for (int i = 0; i < 20_000; i++) {
            if (i == 10_000) {
                before = threads.getThreadAllocatedBytes(Thread.currentThread().getId());
            }
            float x = 40f + i % 100;
            float z = i % 90;
            sum += t.heightAt(x, z) + t.layerAt(x, z) + t.normalAt(x, z, out).x;
            t.raycast(from.set(x, 20f, z), way, 100f, out);
        }
        assertThat(sum).isNotZero();
        assertThat(threads.getThreadAllocatedBytes(Thread.currentThread().getId()) - before).isLessThan(10_000);
    }

    @Test
    void aChangeIsDrawnInTheChunksItTouches() throws Exception {
        TerrainData d = hills();
        Terrain t = terrain(d);
        d = t.data();
        t.place(world, registry, null);
        t.update(Long.MAX_VALUE);
        solid.clear();
        d.setHeight(20, 20, 30f);
        t.changed(20, 20, 20, 20, false);
        assertThat(t.waiting()).isEqualTo(1);
        t.update(0L);
        assertThat(solid).isEmpty();
        assertThat(t.heightAt(100f - 64f + 20f, -96f + 20f)).isCloseTo(33f, within(0.001f));
        t.changed(63, 63, 64, 64, true);
        assertThat(t.waiting()).isEqualTo(4);
        t.update(Long.MAX_VALUE);
        assertThat(solid).hasSize(4);
        d.setHole(20, 20, true);
        t.changed(20, 20, 20, 20, true);
        t.update(Long.MAX_VALUE);
        assertThat(t.heightAt(100f - 64f + 20f, -96f + 20f)).isNaN();
    }
}
