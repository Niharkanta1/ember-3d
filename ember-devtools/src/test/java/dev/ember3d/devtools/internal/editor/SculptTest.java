package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.devtools.internal.editor.TerrainStamp.Join;
import dev.ember3d.devtools.internal.editor.TerrainStamp.Kind;
import dev.ember3d.terrain.TerrainData;
import java.util.Map;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

/** What brushes, stamps, rain and height pictures do to the ground (F3-114). */
class SculptTest {

    static TerrainState hills(float hills) {
        return new TerrainState(TerrainDocument.ground(128, 1f, -40f, 160f, 0f, hills),
                TerrainDocument.empty("x", 0f));
    }

    private static int golden(TerrainState state) {
        int hash = 1;
        for (int z = 0; z <= state.cellsZ; z += 3) {
            for (int x = 0; x <= state.cellsX; x += 3) {
                hash = hash * 31 + Math.round(state.height(x, z) * 50f);
            }
        }
        return hash;
    }

    private static TerrainState brushed(TerrainState start, BiConsumer<HeightBrush, HeightField> stroke) {
        HeightField field = new HeightField(start);
        stroke.accept(new HeightBrush(12f, 0.3f, false), field);
        return field.done();
    }

    /** Strokes over the middle, where four chunks and blocks meet. */
    private static Map<String, TerrainState> strokes(TerrainState start) {
        return Map.of(
                "raise", brushed(start, (b, f) -> b.raise(f, 64f, 64f, 5f)),
                "smooth", brushed(start, (b, f) -> b.smooth(f, 64f, 64f, 0.8f)),
                "level", brushed(start, (b, f) -> b.level(f, 64f, 64f, 3f, 1f)),
                "roughen", brushed(start, (b, f) -> b.roughen(f, 64f, 64f, 4f, 7)),
                "ramp", brushed(start, (b, f) -> b.ramp(f, 50f, 64f, 0f, 90f, 70f, 10f)));
    }

    @Test
    void theSameStrokesGiveTheSameGround() {
        TerrainState start = hills(6f);
        Map<String, TerrainState> once = strokes(start);
        Map<String, TerrainState> again = strokes(hills(6f));
        once.forEach((name, state) -> {
            assertThat(golden(state)).as(name).isEqualTo(golden(again.get(name))).isNotEqualTo(golden(start));
            assertThat(state.height(5, 5)).as(name + " far away").isEqualTo(start.height(5, 5));
        });
        assertThat(once.get("raise").height(64, 64) - start.height(64, 64)).isCloseTo(5f, within(0.01f));
        assertThat(once.get("level").height(64, 64)).isCloseTo(3f, within(0.01f));
        assertThat(once.get("ramp").height(70, 67)).as("half way").isCloseTo(5f, within(0.2f));
    }

    @Test
    void aStrokeLeavesNoStepWhereChunksMeet() {
        TerrainState flat = hills(0f);
        TerrainState raised = brushed(flat, (b, f) -> b.raise(f, 64f, 64f, 5f));
        for (int i = 50; i < 78; i++) {   // the brush falls by less than its height over 8 m
            assertThat(Math.abs(raised.height(i + 1, 64) - raised.height(i, 64))).isLessThan(1.1f);
            assertThat(raised.height(i, 64)).isCloseTo(raised.height(64, i), within(0.01f));
            assertThat(raised.height(i, 64)).as("both sides alike").isCloseTo(raised.height(128 - i, 64),
                    within(0.01f));
        }
    }

    @Test
    void aSlowBrushAddsUp() {
        HeightField field = new HeightField(hills(0f));
        HeightBrush brush = new HeightBrush(5f, 1f, true);
        for (int i = 0; i < 100; i++) {   // each less than the file could tell apart
            brush.raise(field, 40f, 40f, 0.001f);
            field.done();
        }
        assertThat(field.done().height(40, 40)).isCloseTo(0.1f, within(0.005f));
    }

    @Test
    void aStepHoldsOnlyWhatItChanged() {
        TerrainDocument doc = new TerrainDocument("terrain.x", TerrainDocument.empty("x", 0f),
                TerrainDocument.ground(512, 1f, -40f, 160f, 0f, 10f), "terrain/x.terrain");
        TerrainState start = doc.content();
        for (int i = 0; i < 200; i++) {
            float x = 20f + i * 2.3f;
            doc.beginStep("Raise");
            HeightField field = new HeightField(doc.content());
            new HeightBrush(10f, 0.2f, false).raise(field, x, 100f, 2f);
            doc.change(field.done());
            doc.endStep();
        }
        assertThat(doc.history.bytes()).isLessThan(16L << 20);
        for (int i = 0; i < 200; i++) {
            assertThat(doc.history.undo()).isTrue();
        }
        assertThat(doc.content()).isSameAs(start);
    }

    @Test
    void stampsAreTheSameForTheirSeedAndJoinTheGround() {
        TerrainState start = hills(3f);
        for (Kind kind : Kind.values()) {
            HeightPicture picture = kind == Kind.PICTURE
                    ? new HeightPicture(2, 2, new float[] {0f, 1f, 1f, 0.5f}) : null;
            TerrainStamp stamp = new TerrainStamp(kind, 60f, 30f, 25f, 4, 0.6f, Join.ADD, picture);
            TerrainState once = stamp.apply(start, 64f, 64f);
            assertThat(golden(once)).as(kind.name()).isEqualTo(golden(stamp.apply(start, 64f, 64f)))
                    .isNotEqualTo(golden(start));
            assertThat(once.height(2, 2)).isEqualTo(start.height(2, 2));
            for (Join join : new Join[] {Join.HIGHER, Join.LOWER}) {
                TerrainState joined = new TerrainStamp(kind, 60f, 30f, 25f, 4, 0.6f, join, picture)
                        .apply(start, 64f, 64f);
                for (int i = 0; i <= 128; i++) {
                    float by = joined.height(i, 70) - start.height(i, 70);
                    assertThat(join == Join.HIGHER ? by : -by).as(kind + " " + join).isGreaterThanOrEqualTo(0f);
                }
            }
        }
        float top = new TerrainStamp(Kind.HILL, 60f, 30f, 0f, 4, 0f, Join.ADD, null).apply(hills(0f), 64f, 64f)
                .height(64, 64);
        assertThat(top).isCloseTo(30f, within(0.01f));
        assertThat(new TerrainStamp(Kind.VALLEY, 60f, 30f, 0f, 4, 0f, Join.ADD, null).apply(hills(0f), 64f, 64f)
                .height(64, 64)).isCloseTo(-30f, within(0.01f));
    }

    @Test
    void rainKeepsTheGroundAndFallsTheSameForASeed() {
        TerrainState start = new TerrainStamp(Kind.MOUNTAIN, 110f, 60f, 0f, 3, 0.5f, Join.ADD, null)
                .apply(hills(4f), 64f, 64f);
        Erosion rain = new Erosion(start, 0f, 0f, Float.POSITIVE_INFINITY, 4, 0.5f, 9L);
        TerrainState after = rain.run(() -> false);
        double before = 0;
        double now = 0;
        double moved = 0;
        for (int z = 0; z <= 128; z++) {
            for (int x = 0; x <= 128; x++) {
                before += start.height(x, z);
                now += rain.heights()[z * 129 + x];
                moved += Math.abs(start.height(x, z) - after.height(x, z));
            }
        }
        assertThat(moved / (129 * 129)).as("metres moved at a place").isGreaterThan(0.1);
        assertThat(now).isCloseTo(before, within(before * 1e-3));
        assertThat(golden(new Erosion(start, 0f, 0f, Float.POSITIVE_INFINITY, 4, 0.5f, 9L).run(() -> false)))
                .isEqualTo(golden(after));
        assertThat(new Erosion(start, 0f, 0f, 1e9f, 4, 0.5f, 9L).run(() -> true)).as("stopped").isNull();

        TerrainState here = new Erosion(start, 64f, 64f, 20f, 4, 0.5f, 9L).run(() -> false);
        assertThat(here.height(20, 64)).as("outside of the circle").isEqualTo(start.height(20, 64));
        assertThat(golden(here)).isNotEqualTo(golden(start));
    }

    @Test
    void heightsComeBackFromAPicture() throws Exception {
        TerrainState start = hills(12f);
        for (String name : new String[] {"h.png", "h.raw"}) {
            HeightPicture picture = HeightPicture.read(name, HeightPicture.of(start).write(name));
            TerrainState back = picture.over(hills(0f), start.low, start.high);
            for (int i = 0; i <= 128; i++) {
                assertThat(back.height(i, i / 2)).as(name).isCloseTo(start.height(i, i / 2),
                        within(start.step() * 1.01f));
            }
        }
        assertThatThrownBy(() -> HeightPicture.read("h.raw", new byte[11])).hasMessageContaining("nor a square");
        assertThatThrownBy(() -> HeightPicture.read("h.png", new byte[11])).hasMessageContaining("no PNG");
    }

    @Test
    void anotherSizeKeepsWhatFits() {
        TerrainState start = hills(8f);
        TerrainState larger = TerrainEditor.resized(start, 256, 256, 1f, -40f, 160f);
        assertThat(larger.height(128, 128)).isCloseTo(start.height(64, 64), within(0.01f));
        assertThat(larger.height(3, 3)).as("new ground").isCloseTo(0f, within(0.01f));
        TerrainState finer = TerrainEditor.resized(start, 256, 256, 0.5f, -40f, 160f);
        assertThat(finer.ground(30f, 41f)).isCloseTo(start.ground(30f, 41f), within(0.02f));
        assertThat(finer.sizeX()).isEqualTo(start.sizeX());
    }

    @Test
    void holesAreASecondLayerOfTheirOwn() {
        TerrainState start = hills(5f);
        TerrainState open = new HeightBrush(4f, 1f, true).hole(start, 64f, 64f, true);
        TerrainData data = open.data();
        assertThat(data.hole(64, 64)).isTrue();
        assertThat(data.hole(70, 64)).isFalse();
        assertThat(new HeightBrush(8f, 1f, false).hole(open, 64f, 64f, false).sameAs(start)).isTrue();
    }
}
