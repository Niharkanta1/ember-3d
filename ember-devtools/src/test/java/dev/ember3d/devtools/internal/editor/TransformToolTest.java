package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.devtools.internal.editor.TransformTool.Kind;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Moving, turning and scaling with the keys (F3-107). */
class TransformToolTest {

    /** Looks along -Z from (0, 0, 10) without perspective; 100 pixels are a metre and (500, 500) is the origin. */
    private static final TransformTool.View FRONT = new TransformTool.View() {
        @Override
        public Ray ray(float x, float y) {
            return new Ray(new Vector3((x - 500f) / 100f, (500f - y) / 100f, 10f), new Vector3(0f, 0f, -1f));
        }

        @Override
        public Vector2 onScreen(Vector3 p) {
            return new Vector2(500f + p.x * 100f, 500f - p.y * 100f);
        }

        @Override
        public Vector3 direction() {
            return new Vector3(0f, 0f, -1f);
        }
    };

    private static final Quaternion QUARTER = new Quaternion(Vector3.Y, 90f);

    private static TransformTool tool(Kind kind) {
        return new TransformTool(kind, new Vector3(), QUARTER, false, FRONT, 600f, 500f);
    }

    private static void type(TransformTool tool, String text) {
        for (char c : text.toCharArray()) {
            tool.type(c);
        }
    }

    private static void same(Vector3 a, float x, float y, float z) {
        assertThat(a.epsilonEquals(x, y, z, 1e-4f)).as(a + " is " + x + ", " + y + ", " + z).isTrue();
    }

    @Test
    void thePointerMovesInThePictureAndAlongAnAxis() {
        TransformTool t = tool(Kind.MOVE);
        t.pointer(120f, -70f, false);
        same(t.change(0f).move(), 1.2f, 0.7f, 0f);
        assertThat(t.text()).isEqualTo("Move  X 1.20  Y 0.70  Z 0.00 m");
        t.axis(1, false);
        same(t.change(0f).move(), 0f, 0.7f, 0f);
        assertThat(t.text()).isEqualTo("Move Y 0.70 m");
        same(t.change(0.5f).move(), 0f, 0.5f, 0f);
    }

    @Test
    void theSameKeyAgainIsTheOwnAxisAndThenFree() {
        TransformTool t = tool(Kind.MOVE);
        type(t, "2");
        t.axis(0, false);
        same(t.change(0f).move(), 2f, 0f, 0f);
        t.axis(0, false);
        same(t.change(0f).move(), 0f, 0f, -2f);
        assertThat(t.text()).isEqualTo("Move own X [2] m");
        t.axis(0, false);
        assertThat(t.text()).isEqualTo("Move [2] m");
    }

    @Test
    void withShiftAnAxisStaysAsItIs() {
        TransformTool t = tool(Kind.MOVE);
        t.pointer(100f, -100f, false);
        t.axis(2, true);
        same(t.change(0f).move(), 1f, 1f, 0f);
        assertThat(t.text()).startsWith("Move in XY");
        TransformTool s = tool(Kind.SCALE);
        type(s, "3");
        s.axis(1, true);
        same(s.change(0f).factor(), 3f, 1f, 3f);
    }

    @Test
    void numbersAreTypedTakenBackAndTurnedRound() {
        TransformTool t = tool(Kind.MOVE);
        t.pointer(100f, 0f, false);
        t.axis(1, false);
        type(t, "1.5");
        assertThat(t.change(0.5f).move().y).as("not snapped").isEqualTo(1.5f);
        t.type('-');
        assertThat(t.change(0f).move().y).isEqualTo(-1.5f);
        t.type('.');
        assertThat(t.text()).as("one point only").isEqualTo("Move Y [-1.5] m");
        for (int i = 0; i < 4; i++) {
            t.untype();
        }
        t.axis(0, false);
        same(t.change(0f).move(), 1f, 0f, 0f);
    }

    @Test
    void shiftIsFinerFromWhereItIsPressed() {
        TransformTool t = tool(Kind.MOVE);
        t.pointer(100f, 0f, false);
        t.pointer(100f, 0f, true);
        same(t.change(0f).move(), 1.1f, 0f, 0f);
    }

    @Test
    void thePointerTurnsRoundThePivotAsOftenAsItGoesRound() {
        TransformTool t = tool(Kind.ROTATE);
        t.axis(2, false);
        t.pointer(-100f, -100f, false);   // to straight above: a quarter, counterclockwise
        assertThat(t.change(0f).turn().getAngleAround(Vector3.Z)).isCloseTo(90f, within(1e-3f));
        t.pointer(-100f, 100f, false);
        t.pointer(100f, 100f, false);
        t.pointer(100f, -100f, false);
        t.pointer(-100f, -100f, false);
        t.change(0f);
        assertThat(t.text()).isEqualTo("Rotate Z 450.0 deg");
    }

    @Test
    void turningIsTypedAndSnaps() {
        TransformTool t = tool(Kind.ROTATE);
        t.axis(1, false);
        type(t, "90");
        Transform thing = new Transform();
        t.change(0f).applyTo(thing);
        assertThat(thing.rotation.getYaw()).isCloseTo(90f, within(1e-3f));
        TransformTool s = tool(Kind.ROTATE);
        s.pointer(-5f, -60f, false);
        s.change(15f);
        assertThat(s.text()).isEqualTo("Rotate 30.0 deg");
    }

    @Test
    void thePointersDistanceScales() {
        TransformTool t = tool(Kind.SCALE);
        t.pointer(100f, 0f, false);
        same(t.change(0f).factor(), 2f, 2f, 2f);
        assertThat(t.text()).isEqualTo("Scale 2.000");
        type(t, "0");
        assertThat(t.change(0f).factor().x).as("never nothing").isGreaterThan(0f);
    }

    @Test
    void severalTurnRoundTheirMiddleOrEachRoundItself() {
        MapDocument map = map();
        List<Integer> both = map.state().items().stream().map(MapDocument.Item::number).toList();
        for (boolean each : new boolean[] {false, true}) {
            TransformTool t = new TransformTool(Kind.ROTATE, new Vector3(1f, 0f, 0f), new Quaternion(), each, FRONT,
                    600f, 500f);
            t.axis(1, false);
            type(t, "180");
            MapDocument.State now = MapDocument.transformed(map.state(), both, t.change(0f));
            float[] a = now.item(both.get(0)).numbers("position");
            assertThat(a[0]).isCloseTo(each ? 0f : 2f, within(1e-4f));
            assertThat(Math.abs(now.item(both.get(0)).numbers("rotation")[0])).isCloseTo(180f, within(1e-3f));
        }
    }

    @Test
    void scalingAlongTheWorldFollowsATurnedThing() {
        Transform thing = new Transform();
        thing.rotation.set(QUARTER);
        TransformTool t = tool(Kind.SCALE);
        t.axis(0, false);
        type(t, "2");
        t.change(0f).applyTo(thing);
        same(thing.scale, 1f, 1f, 2f);
    }

    /** The spec's G, Y, 1.5: the number in the file is exactly that much more, and the others keep their text. */
    @Test
    void aTypedMoveIsExact() {
        MapDocument map = map();
        TransformTool t = tool(Kind.MOVE);
        t.axis(1, false);
        type(t, "1.5");
        MapDocument.State now = MapDocument.transformed(map.state(), List.of(map.state().items().get(1).number()),
                t.change(0.5f));
        assertThat(now.items().get(1).numbers("position")).containsExactly(2f, 1.75f, 0f);
        assertThat(now.items().get(0).json()).isSameAs(map.state().items().get(0).json());
    }

    private static MapDocument map() {
        return new MapDocument("map.test", new JsonReader().parse("""
                { "version": 3, "objects": [
                  { "name": "a", "model": "model.a", "position": [0, 0, 0] },
                  { "name": "b", "model": "model.a", "position": [2, 0.25, 0] } ] }"""));
    }
}
