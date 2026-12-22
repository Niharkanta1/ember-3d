package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.devtools.internal.editor.PlantState.Tree;
import dev.ember3d.devtools.internal.editor.TerrainEditor.Tool;
import dev.ember3d.devtools.internal.editor.TerrainPlanting.What;
import dev.ember3d.terrain.TerrainData;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Grass, trees and prefabs by brush and by rule (F3-116). */
class PlantingTest {

    private static final String KINDS = """
            { "version": 1, "data": "heights.x", "layers": [ { "name": "grass" }, { "name": "rock" } ],
              "paths": [ { "layer": "rock", "width": 4, "ease": 1, "points": [[-60, 0], [60, 0]] } ],
              "grass": [ { "name": "meadow" } ],
              "trees": [ { "name": "oak", "model": "m", "spacing": 5, "trunk": 0.4 },
                         { "name": "birch", "model": "m", "spacing": 3 } ],
              "editor": { "objects": [ { "prefab": "prefab.rock", "spacing": 6, "weight": 3, "tilt": 1 },
                                       { "prefab": "prefab.log", "spacing": 6 } ] } }
            """;

    private final TerrainDocument document;
    private final TerrainEditor editor;
    private String step;

    /** Flat until x = 80 from the corner, then a slope of 45 degrees. */
    PlantingTest() {
        TerrainData d = new TerrainData(128, 128, 1f, -10f, 90f);
        for (int z = 0; z <= 128; z++) {
            for (int x = 0; x <= 128; x++) {
                d.setHeight(x, z, Math.max(0f, x - 80f));
            }
        }
        document = new TerrainDocument("terrain.x", new JsonReader().parse(KINDS), d, "terrain/x.terrain");
        Assets none = (Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> method.getName().equals("ids") ? List.of() : null);
        editor = new TerrainEditor(document, none, null, null, null, null, null, (entity, box) -> false,
                (key, label, change) -> {
                    if (!key.equals(step)) {
                        finish();
                        step = key;
                        document.beginStep(label);
                    }
                    document.change(change.apply(document.stepStart()));
                });
        editor.edit("lay", "Lay the path", ground -> ground);   // as every saved terrain has it
        finish();
    }

    private void finish() {
        if (step != null) {
            document.endStep();
            step = null;
        }
    }

    private void stroke(Tool tool, float x0, float z0, float x1, float z1, boolean ctrl) {
        editor.tool(tool);
        editor.act(new Vector3(x0, 0f, z0), true, true, ctrl, false, 0.05f);
        for (int i = 1; i <= 20; i++) {
            editor.act(new Vector3(x0 + (x1 - x0) * i / 20f, 0f, z0 + (z1 - z0) * i / 20f), false, i < 20, ctrl, false,
                    0.05f);
        }
        finish();
    }

    private List<Tree> trees() {
        List<Tree> out = new ArrayList<>();
        document.content().plants.each(out::add);
        return out;
    }

    /** Criterion 1. */
    @Test
    void treesKeepTheirSpacingAndTheirRule() {
        editor.size(40f);
        editor.planting().set(1f, 1f, false, 3);
        stroke(Tool.TREES, 10f, 64f, 118f, 64f, false);
        stroke(Tool.TREES, 10f, 70f, 118f, 50f, false);
        List<Tree> all = trees();
        assertThat(all.size()).isGreaterThan(100);
        assertThat(all).extracting(Tree::kind).contains("oak", "birch");
        for (Tree a : all) {
            assertThat(a.x()).as("not on the slope").isLessThan(17f);
            assertThat(Math.abs(a.z()) > 2f || a.x() < -60f).as("not on the path").isTrue();
            for (Tree b : all) {
                float apart = (a.kind().equals("oak") ? 2.5f : 1.5f) + (b.kind().equals("oak") ? 2.5f : 1.5f);
                assertThat(a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) >= apart - 0.001).isTrue();
            }
        }
        editor.planting().rule(What.TREES, 0, "oak", new PlantRule(List.of("rock"), -1000f, 1000f, 0f, 90f, 0f, 1000f,
                0f, 0f, true));
        finish();
        stroke(Tool.TREES, 10f, 64f, 118f, 64f, true);
        assertThat(trees()).noneMatch(t -> Math.abs(t.z()) < 15f && Math.abs(t.x()) < 50f);
        stroke(Tool.TREES, 10f, 64f, 118f, 64f, false);
        assertThat(trees()).filteredOn(t -> t.kind().equals("oak") && Math.abs(t.z()) < 15f)
                .allMatch(t -> Math.abs(t.z()) < 3f).isNotEmpty();
    }

    /** Criterion 5. */
    @Test
    void aForestIsOneStep() {
        editor.planting().set(1f, 1f, false, 3);
        editor.planting().fill(What.TREES);
        finish();
        int count = trees().size();
        assertThat(count).isGreaterThan(400);
        document.history.undo();
        assertThat(trees()).isEmpty();
        document.history.redo();
        assertThat(trees()).hasSize(count);
        editor.planting().fill(What.TREES);
        finish();
        assertThat(trees()).as("the same forest again").hasSize(count);
        editor.planting().rename(What.TREES, 0, "oak", "elm");
        finish();
        assertThat(trees()).extracting(Tree::kind).contains("elm").doesNotContain("oak");
        editor.planting().remove(What.TREES, 0, "elm");
        finish();
        assertThat(trees()).extracting(Tree::kind).containsOnly("birch");
    }

    @Test
    void aClickPutsOneTreeJustThere() {
        editor.planting().set(1f, 1f, true, 1);
        editor.tool(Tool.TREES);
        editor.act(new Vector3(100f, 20f, 64f), true, true, false, false, 0.05f);
        editor.act(new Vector3(103f, 20f, 64f), false, false, false, false, 0.05f);
        finish();
        assertThat(trees()).hasSize(1);
        assertThat(trees().get(0).x()).isEqualTo(36f);
    }

    @Test
    void grassIsPaintedErasedAndClearedFromPaths() {
        editor.size(20f);
        editor.strength(100f);
        editor.planting().set(0.5f, 1f, false, 1);
        stroke(Tool.GRASS, 40f, 40f, 40f, 90f, false);
        PlantState p = document.content().plants;
        assertThat(p.grass("meadow", 40, 50)).isEqualTo(128);
        assertThat(p.grass("meadow", 40, 63)).as("on the path").isZero();
        assertThat(p.grass("meadow", 60, 50)).isZero();
        assertThat(editor.planting().phoneTufts(40f, 50f)).isPositive();
        stroke(Tool.GRASS, 40f, 50f, 40f, 50f, true);
        assertThat(document.content().plants.grass("meadow", 40, 50)).isZero();

        stroke(Tool.GRASS, 40f, 40f, 40f, 90f, false);
        editor.editSettings("path", "Path", json -> TerrainPath.with(json, List.of(new TerrainPath("rock", 4f, 1f,
                List.of(new float[] {-60f, -14f}, new float[] {60f, -14f})))));
        finish();
        assertThat(document.content().plants.grass("meadow", 40, 50)).isPositive();
        editor.planting().clear();
        finish();
        assertThat(document.content().plants.grass("meadow", 40, 50)).isZero();
        assertThat(document.content().plants.grass("meadow", 40, 80)).isPositive();
    }

    /** What each layer, height, building and patch lets through. */
    @Test
    void buildingsWaterAndPatchesAreKeptClear() {
        TerrainState s = document.content();
        JsonValue wet = EnvironmentDocument.withList(s.settings, "waters", all -> {
            all.add(new JsonReader().parse("{ \"height\": 1, \"from\": [0, 0] }"));
            return all;
        });
        PlantGround g = new PlantGround(s.withSettings(wet), (x, z) -> x < 20, List.of(
                new float[] {40f, 20f, 50f, 30f}));
        PlantRule all = PlantRule.ALL;
        assertThat(g.fits(all, 45f, 25f, 0.3f, 1)).as("in the house").isFalse();
        assertThat(g.fits(all, 50.2f, 25f, 0.3f, 1)).as("in its wall").isFalse();
        assertThat(g.fits(all, 52f, 25f, 0.3f, 1)).isTrue();
        assertThat(g.fits(all, 10f, 25f, 0f, 1)).as("in the water").isFalse();
        PlantRule shore = new PlantRule(List.of("grass"), -5f, 5f, 0f, 40f, 0f, 3f, 0.3f, 0f, false);
        assertThat(g.fits(shore, 21f, 25f, 0f, 1)).isTrue();
        assertThat(g.fits(shore, 30f, 25f, 0f, 1)).as("far from the water").isFalse();
        PlantRule read = PlantRule.of(new JsonReader().parse(shore.json().toString()));
        assertThat(read).isEqualTo(shore);
        PlantRule patches = new PlantRule(List.of(), -1000f, 1000f, 0f, 40f, 0f, 1000f, 0.3f, 0.5f, false);
        int some = 0;
        for (int i = 0; i < 2000; i++) {
            some += g.fits(patches, 22f + i % 50, 70f + i / 50, 0f, 1) ? 1 : 0;
        }
        assertThat(some).isBetween(300, 1700);
    }

    /** Mix, tilt and size of what the prefab brush makes. */
    @Test
    void prefabsComeByWeightAndLeanWithTheSlope() {
        TerrainState s = document.content();
        List<Scatter.Kind> mix = List.of(
                new Scatter.Kind("prefab.rock", 3f, 2f, 0.5f, 2f, 0.5f, new PlantRule(List.of(), -100f, 100f, 0f, 60f,
                        0f, 1000f, 0f, 0f, false)),
                new Scatter.Kind("prefab.log", 1f, 2f, 1f, 1f, 0.5f, new PlantRule(List.of(), -100f, 5f, 0f, 60f, 0f,
                        1000f, 0f, 0f, false)));
        List<Scatter.Place> made = new ArrayList<>();
        Scatter.over(s, new PlantGround(s, (x, z) -> false, List.of()), mix, 1, 1f, null, 0f, 0f, (x, z, k) -> true,
                made::add);
        long low = made.stream().filter(p -> p.x() < 80f).count();
        long rocks = made.stream().filter(p -> p.x() < 80f && p.kind() == mix.get(0)).count();
        assertThat((float) rocks / low).isCloseTo(0.75f, within(0.05f));
        assertThat(made).filteredOn(p -> p.x() > 87f).isNotEmpty().allMatch(p -> p.kind() == mix.get(0));
        assertThat(made).allMatch(p -> p.size() >= 0.5f && p.size() <= 2f);

        Scatter.Place high = made.stream().filter(p -> p.x() > 100f).findFirst().orElseThrow();
        JsonValue json = TerrainPlanting.object(s, new JsonReader().parse("{ \"tilt\": 1 }"), high);
        float[] r = json.get("rotation").asFloatArray();
        Vector3 up = new Vector3(0f, 1f, 0f).mul(new Quaternion().setEulerAngles(r[0], r[1],
                r[2]));
        assertThat(up.y).isCloseTo(0.707f, within(0.02f));
        assertThat(up.x).isCloseTo(-0.707f, within(0.02f));
        json = TerrainPlanting.object(s, new JsonReader().parse("{ \"turn\": false }"), high);
        assertThat(json.get("rotation").asFloatArray()).containsOnly(0f);
    }

    @Test
    void plantsAreAFileOfTheirOwnOnceThereAreSome(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n"
                + "    { \"id\": \"map.x\", \"path\": \"x.map.json\", \"type\": \"json\", \"group\": \"all\" }\n] }\n");
        document.path = "terrain/x.terrain.json";
        document.manifest = "manifest.json";
        document.isNew = true;
        document.save(dir);
        assertThat(dir.resolve("terrain/x.plants")).doesNotExist();
        assertThat(PlayedFiles.of(dir, "manifest.json", List.of(document))).doesNotContainKey("terrain/x.plants");
        editor.planting().fill(What.TREES);
        finish();
        assertThat(PlayedFiles.of(dir, "manifest.json", List.of(document))).containsKeys("terrain/x.plants",
                "manifest.json");
        document.save(dir);
        assertThat(Files.readString(dir.resolve("manifest.json"))).contains("\"plants.x\"", "terrain/x.plants");
        assertThat(Files.readString(dir.resolve("terrain/x.terrain.json"))).contains("\"plants\": \"plants.x\"");
        JsonValue whole = new JsonReader().parse(document.whole().get());
        TerrainDocument copy = new TerrainDocument("terrain.x", whole, null, "terrain/x.terrain");
        assertThat(copy.content().plants.trees()).isEqualTo(trees().size());
        assertThat(copy.content().settings.has("planted")).isFalse();
        editor.resize(64, 1f, -10f, 90f);
        finish();
        assertThat(document.content().plants.width).isEqualTo(64);
        assertThat(trees()).isNotEmpty().allMatch(t -> Math.abs(t.x()) <= 32f);
    }
}
