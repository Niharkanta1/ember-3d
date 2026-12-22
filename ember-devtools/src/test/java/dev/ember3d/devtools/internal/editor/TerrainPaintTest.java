package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.LayerRules.Rule;
import dev.ember3d.terrain.TerrainData;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Layers by brush and by rule, and paths over the ground (F3-115). */
class TerrainPaintTest {

    private static final int GRASS = 0;
    private static final int ROCK = 1;
    private static final int SAND = 2;
    private static final int EARTH = 3;

    private static int sum(TerrainState s, int x, int z) {
        return s.weight(x, z, 0) + s.weight(x, z, 1) + s.weight(x, z, 2) + s.weight(x, z, 3);
    }

    private static void sumsAreWhole(TerrainState s) {
        for (int z = 0; z <= s.cellsZ; z++) {
            for (int x = 0; x <= s.cellsX; x++) {
                assertThat(sum(s, x, z)).isEqualTo(255);
            }
        }
    }

    @Test
    void whatIsPaintedAlwaysComesToOne() {
        TerrainState start = SculptTest.hills(4f);
        LayerPaint paint = new LayerPaint(start);
        HeightBrush brush = new HeightBrush(12f, 0.2f, false);
        for (int i = 0; i < 60; i++) {
            paint.paint(brush, 50f + i * 0.5f, 64f, i < 30 ? ROCK : SAND, 0.07f, 0.8f);
        }
        TerrainState painted = paint.done();
        sumsAreWhole(painted);
        assertThat(painted.weight(78, 64, SAND)).isGreaterThan(150);
        assertThat(painted.weight(20, 64, GRASS)).isEqualTo(255);
        for (int i = 0; i < 80; i++) {
            paint.takeAway(brush, 70f, 64f, SAND, 0.2f, 0f);
        }
        TerrainState less = paint.done();
        sumsAreWhole(less);
        assertThat(less.weight(70, 64, SAND)).isLessThan(3);
        paint.smooth(brush, 70f, 64f, 1f);
        sumsAreWhole(paint.done());
    }

    @Test
    void aSlowBrushPaintsToo() {
        LayerPaint paint = new LayerPaint(SculptTest.hills(0f));
        HeightBrush brush = new HeightBrush(5f, 1f, true);
        for (int i = 0; i < 400; i++) {   // each less than a file can keep
            paint.paint(brush, 40f, 40f, ROCK, 0.002f, 0f);
            paint.done();
        }
        assertThat(paint.done().weight(40, 40, ROCK) / 255f).isCloseTo(0.55f, within(0.02f));
    }

    /** A plain at 0 m, a slope of 45 degrees up to 30 m, and a lake below x = 20. */
    private static TerrainState slope() {
        TerrainData d = new TerrainData(128, 128, 1f, -40f, 60f);
        for (int z = 0; z <= 128; z++) {
            for (int x = 0; x <= 128; x++) {
                d.setHeight(x, z, x < 70 ? 0f : Math.min(30f, x - 70f));
            }
        }
        JsonValue json = TerrainDocument.empty("x", 0f);
        json = LayerRules.with(json, "rock", new Rule(-1000f, 1000f, 35f, 90f, 0f, 0f));
        json = LayerRules.with(json, "sand", new Rule(-1000f, 1000f, 0f, 90f, 0f, 3f));
        json = LayerRules.with(json, "earth", new Rule(20f, 1000f, 0f, 20f, 0f, 0f));
        return new TerrainState(d, json);
    }

    @Test
    void rulesPaintBySlopeHeightAndWater() {
        TerrainState ground = slope();
        TerrainState filled = new LayerRules(ground, (x, z) -> x < 20).fill();
        sumsAreWhole(filled);
        for (int z = 5; z < 120; z += 23) {
            assertThat(filled.weight(50, z, GRASS)).as("plain").isEqualTo(255);
            assertThat(filled.weight(85, z, ROCK)).as("slope").isEqualTo(255);
            assertThat(filled.weight(21, z, SAND)).as("shore").isEqualTo(255);
            assertThat(filled.weight(10, z, SAND)).as("under water").isEqualTo(255);
            assertThat(filled.weight(24, z, SAND)).as("far from the shore").isZero();
            assertThat(filled.weight(115, z, EARTH)).as("on top").isEqualTo(255);
        }
        // painted by hand it stays, until the rules are run again
        LayerPaint paint = new LayerPaint(filled);
        paint.paint(new HeightBrush(4f, 1f, true), 50f, 50f, ROCK, 1f, 0f);
        TerrainState byHand = paint.done();
        assertThat(byHand.weight(50, 50, ROCK)).isEqualTo(255);
        assertThat(new LayerRules(byHand, (x, z) -> x < 20).fill().weight(50, 50, GRASS)).isEqualTo(255);
    }

    @Test
    void layersInAnotherOrderLookTheSame() {
        TerrainState filled = new LayerRules(slope(), (x, z) -> false).fill();
        TerrainState other = filled.layers(new int[] {1, 0, 2, 3});
        assertThat(other.weight(85, 9, 0)).isEqualTo(255);
        assertThat(other.weight(50, 9, 1)).isEqualTo(255);
        TerrainState less = filled.layers(new int[] {0, 2, 3});   // no rock
        sumsAreWhole(less);
        assertThat(less.weight(85, 9, 0)).isEqualTo(255);
        assertThat(less.weight(115, 9, 2)).isEqualTo(255);
    }

    private static TerrainState with(TerrainState state, float[]... points) {
        List<TerrainPath> paths = points.length == 0 ? List.of()
                : List.of(new TerrainPath("earth", 4f, 3f, List.of(points)));
        return TerrainPath.over(state.under().withSettings(TerrainPath.with(state.settings, paths)));
    }

    @Test
    void aPathIsLevelAcrossAndPainted() {
        TerrainState ground = SculptTest.hills(8f);
        TerrainState with = with(ground, new float[] {-50f, 0f}, new float[] {0f, 4f}, new float[] {50f, -10f});
        TerrainPath path = TerrainPath.of(with.settings).get(0);
        float[] line = path.line(3f);
        for (int i = 6; i < line.length - 6; i += 2) {
            float x = line[i] + 64f;
            float z = line[i + 1] + 64f;
            assertThat(with.ground(x, z - 1f)).as("level across").isCloseTo(with.ground(x, z + 1f), within(0.35f));
            assertThat(with.weight(Math.round(x), Math.round(z), EARTH)).isGreaterThan(200);
        }
        assertThat(with.height(64, 100)).isEqualTo(ground.height(64, 100));
        sumsAreWhole(with);
    }

    @Test
    void aPathThatIsMovedLeavesNoTrace() {
        TerrainState ground = SculptTest.hills(8f);
        TerrainState once = with(ground, new float[] {-50f, 0f}, new float[] {50f, 0f});
        TerrainState moved = with(once, new float[] {-50f, 30f}, new float[] {50f, 30f});
        assertThat(moved.sameAs(once)).isFalse();
        assertThat(moved.sameAs(with(ground, new float[] {-50f, 30f}, new float[] {50f, 30f}))).isTrue();
        TerrainState gone = with(moved);
        assertThat(gone.sameAs(ground.withSettings(gone.settings))).isTrue();

        // what is sculpted after the path is there without it too
        HeightField field = new HeightField(once.under());
        new HeightBrush(15f, 0.5f, false).raise(field, 64f, 64f, 6f);
        TerrainState raised = TerrainPath.over(field.done()).sharing(once);
        assertThat(raised.height(64, 64)).isGreaterThan(once.height(64, 64) + 3f);
        assertThat(with(raised).height(64, 64)).isCloseTo(ground.height(64, 64) + 6f, within(0.01f));
        int[] changed = {0};
        raised.different(once, (x0, z0, x1, z1) -> changed[0]++);
        assertThat(changed[0]).as("only the blocks round the brush").isLessThanOrEqualTo(6);
    }

    @Test
    void theGroundUnderAPathIsInTheFile() {
        TerrainDocument doc = new TerrainDocument("terrain.x", TerrainDocument.empty("x", 0f),
                TerrainDocument.ground(128, 1f, -40f, 160f, 0f, 8f), "terrain/x.terrain");
        TerrainState ground = doc.content();
        doc.beginStep("Draw a path");
        doc.change(with(ground, new float[] {-50f, 0f}, new float[] {50f, 0f}));
        doc.endStep();
        String saved = doc.text().get();
        assertThat(saved.length()).as("a path of 100 m").isLessThan(12_000);
        TerrainDocument back = new TerrainDocument("terrain.x", new JsonReader().parse(saved), doc.content().data(),
                "terrain/x.terrain");
        assertThat(back.content().sameAs(doc.content())).isTrue();
        assertThat(with(back.content()).height(64, 64)).isEqualTo(ground.height(64, 64));
        TerrainDocument whole = new TerrainDocument("terrain.x", new JsonReader().parse(doc.whole().get()), null,
                "terrain/x.terrain");
        assertThat(whole.content().sameAs(doc.content())).isTrue();
        doc.history.undo();
        assertThat(doc.content()).isSameAs(ground);
    }
}
