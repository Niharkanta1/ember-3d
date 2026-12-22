package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.devtools.internal.editor.CurveMath.Point;
import dev.ember3d.devtools.internal.editor.CurveMath.Stop;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Points of curves and gradients (F3-122). */
class CurveWidgetMathTest {

    @Test
    void pointsStayInOrder() {
        List<Point> all = CurveMath.curve(EffectDocument.parse("[[0, 0], [0.5, 1], [1, 0]]"));
        assertThat(CurveMath.move(all, 1, 2f, -3f, 0f).get(1)).isEqualTo(new Point(1f, 0f));
        assertThat(CurveMath.move(all, 0, 0.7f, 2f, 0f).get(0)).isEqualTo(new Point(0.5f, 2f));
        List<Point> more = CurveMath.add(all, 0.25f, 0.4f, 0f);
        assertThat(more).hasSize(4).element(1).isEqualTo(new Point(0.25f, 0.4f));
        assertThat(CurveMath.remove(more, 1)).isEqualTo(all);
        assertThat(CurveMath.remove(List.of(new Point(0f, 1f)), 0)).as("one stays").hasSize(1);
        assertThat(PrefabFiles.inline(CurveMath.json(more))).isEqualTo("[[0, 0], [0.25, 0.4], [0.5, 1], [1, 0]]");
    }

    @Test
    void valuesAreBetweenPoints() {
        List<Point> all = CurveMath.curve(EffectDocument.parse("[[0.2, 1], [0.6, 3]]"));
        assertThat(CurveMath.at(all, 0f)).isEqualTo(1f);
        assertThat(CurveMath.at(all, 0.4f)).isCloseTo(2f, within(1e-5f));
        assertThat(CurveMath.at(all, 1f)).isEqualTo(3f);
        CurveMath.READY.forEach((name, shape) -> {
            assertThat(CurveMath.highest(shape)).as(name).isEqualTo(1f);
            assertThat(shape.get(0).time()).as(name).isZero();
        });
        assertThat(CurveMath.highest(CurveMath.scaled(CurveMath.READY.get("Bump"), 4f))).isEqualTo(4f);
    }

    @Test
    void aNewStopHasTheColourThatWasThere() {
        List<Stop> all = CurveMath.gradient(EffectDocument.parse("[[0, \"#ff0000\"], [1, \"#0000ff00\"]]"));
        List<Stop> more = CurveMath.addStop(all, 0.5f);
        Color middle = more.get(1).color();
        assertThat(middle.r).isCloseTo(0.5f, within(0.01f));
        assertThat(middle.a).isCloseTo(0.5f, within(0.01f));
        assertThat(PrefabFiles.inline(CurveMath.gradientJson(all))).isEqualTo("[[0, \"#ff0000\"], [1, \"#0000ff00\"]]");
        assertThat(CurveMath.moveStop(more, 1, 4f).get(1).time()).isEqualTo(1f);
    }

    @Test
    void theTimeLineKnowsWhatIsUnderTheMouse() {
        List<float[]> bursts = EffectEditor.burstList(EffectDocument.parse("[[0, 10], [0.5, 5, 8]]"));
        assertThat(PrefabFiles.inline(EffectEditor.burstJson(bursts))).isEqualTo("[[0, 10], [0.5, 5, 8]]");
        assertThat(EffectEditor.part(bursts, 1f, 2f, 1.52f, 0.05f)).isEqualTo("burst 1");
        assertThat(EffectEditor.part(bursts, 1f, 2f, 2.98f, 0.05f)).isEqualTo("length");
        assertThat(EffectEditor.part(bursts, 1f, 2f, 2f, 0.05f)).isEqualTo("delay");
        assertThat(EffectEditor.part(bursts, 1f, 2f, 5f, 0.05f)).isNull();
    }
}
