package dev.ember3d.debug;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DebugOverlayTest {

    /** Records drawing as readable strings. */
    private static final class FakeCanvas implements DebugCanvas {
        final List<String> calls = new ArrayList<>();

        @Override
        public void beginLines(Matrix4 projection) {
            calls.add("beginLines");
        }

        @Override
        public void line(float x1, float y1, float z1, float x2, float y2, float z2, Color color) {
            calls.add(f(x1) + "," + f(y1) + "," + f(z1) + " " + f(x2) + "," + f(y2) + "," + f(z2) + " " + color);
        }

        private static String f(float v) {
            return String.valueOf(Math.round(v * 1000f) / 1000f);
        }

        @Override
        public void endLines() {
            calls.add("endLines");
        }

        @Override
        public void panel(float x, float y, float width, float height, Color color, Matrix4 projection) {
            calls.add("panel " + x + "," + y + " " + width + "x" + height);
        }

        @Override
        public void beginText(Matrix4 projection) {
            calls.add("beginText");
        }

        @Override
        public void text(CharSequence text, float x, float y, Color color) {
            calls.add("text " + x + "," + y + " " + text);
        }

        @Override
        public void endText() {
            calls.add("endText");
        }

        @Override
        public float lineHeight() {
            return 20f;
        }
    }

    private final FakeCanvas canvas = new FakeCanvas();
    private final Matrix4 world = new Matrix4();

    @Test
    void availabilityAndToggle() {
        DebugOverlay dev = new DebugOverlay(true, false);
        assertThat(dev.isVisible()).isFalse();
        dev.toggle();
        assertThat(dev.isVisible()).isTrue();
        dev.toggle();
        assertThat(dev.isVisible()).isFalse();

        DebugOverlay release = new DebugOverlay(false, true);
        assertThat(release.isAvailable()).isFalse();
        assertThat(release.isVisible()).as("visibleAtStart ignored when unavailable").isFalse();
        release.toggle();
        release.setVisible(true);
        assertThat(release.isVisible()).isFalse();

        assertThat(new DebugOverlay(true, true).isVisible()).isTrue();
    }

    @Test
    void shapesAreDrawnInOrderAsSegmentsThenForgotten() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        overlay.line(0, 1, 2, 3, 4, 5, Color.RED);
        overlay.line(0, 0, 5, 5, Color.BLUE);   // on the ground: X and Z

        overlay.renderWorld(canvas, world);
        overlay.renderWorld(canvas, world);

        assertThat(canvas.calls).containsExactly(
                "beginLines",
                "0.0,1.0,2.0 3.0,4.0,5.0 " + Color.RED,
                "0.0,0.0,0.0 5.0,0.0,5.0 " + Color.BLUE,
                "endLines");
    }

    @Test
    void groundShapesLieOnTheFloorInXAndZ() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        overlay.rect(1, 2, 3, 4, Color.GREEN);
        overlay.circle(2, 2, 1.5f, Color.BLUE);
        assertThat(overlay.segmentCount()).isEqualTo(4 + DebugOverlay.CIRCLE_SEGMENTS);

        overlay.renderWorld(canvas, world);

        assertThat(canvas.calls.subList(1, 5)).containsExactly(
                "1.0,0.0,2.0 4.0,0.0,2.0 " + Color.GREEN,
                "4.0,0.0,2.0 4.0,0.0,6.0 " + Color.GREEN,
                "4.0,0.0,6.0 1.0,0.0,6.0 " + Color.GREEN,
                "1.0,0.0,6.0 1.0,0.0,2.0 " + Color.GREEN);
        assertThat(canvas.calls.get(5)).startsWith("3.5,0.0,2.0 ");   // the circle starts at +X
        assertThat(canvas.calls.subList(1, canvas.calls.size() - 1)).allMatch(c -> c.split(" ")[0].split(",")[1]
                .equals("0.0") && c.split(" ")[1].split(",")[1].equals("0.0"));
    }

    @Test
    void boxesSpheresAxesRaysAndCrossesBecomeSegments() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        overlay.box(new BoundingBox(new Vector3(0, 0, 0), new Vector3(1, 2, 3)), Color.YELLOW);
        assertThat(overlay.segmentCount()).isEqualTo(12);
        overlay.renderWorld(canvas, world);
        assertThat(canvas.calls).contains("0.0,0.0,0.0 1.0,0.0,0.0 " + Color.YELLOW,
                "1.0,2.0,0.0 1.0,2.0,3.0 " + Color.YELLOW);

        canvas.calls.clear();
        Matrix4 moved = new Matrix4().setToTranslation(10, 0, 0);
        overlay.box(new BoundingBox(new Vector3(0, 0, 0), new Vector3(1, 1, 1)), moved, Color.YELLOW);
        overlay.renderWorld(canvas, world);
        assertThat(canvas.calls).contains("10.0,0.0,0.0 11.0,0.0,0.0 " + Color.YELLOW);

        overlay.sphere(0, 0, 0, 1, Color.WHITE);
        assertThat(overlay.segmentCount()).isEqualTo(3 * DebugOverlay.CIRCLE_SEGMENTS);
        overlay.renderWorld(canvas, world);

        canvas.calls.clear();
        overlay.axes(1, 2, 3, 2);
        overlay.ray(new Ray(new Vector3(0, 1, 0), new Vector3(0, 0, 1)), 5, Color.RED);
        overlay.cross(0, 0, 0, 2, Color.CYAN);
        assertThat(overlay.segmentCount()).isEqualTo(3 + 1 + 3);
        overlay.renderWorld(canvas, world);
        assertThat(canvas.calls.get(1)).startsWith("1.0,2.0,3.0 3.0,2.0,3.0 ");   // X
        assertThat(canvas.calls.get(2)).startsWith("1.0,2.0,3.0 1.0,4.0,3.0 ");   // Y
        assertThat(canvas.calls.get(3)).startsWith("1.0,2.0,3.0 1.0,2.0,5.0 ");   // Z
        assertThat(canvas.calls.get(4)).isEqualTo("0.0,1.0,0.0 0.0,1.0,5.0 " + Color.RED);
        assertThat(canvas.calls.get(5)).isEqualTo("-1.0,0.0,0.0 1.0,0.0,0.0 " + Color.CYAN);
    }

    @Test
    void segmentsPastTheCapAreDropped() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        for (int i = 0; i < DebugOverlay.MAX_SEGMENTS + 10; i++) {
            overlay.line(0, 0, 0, 1, 1, 1, Color.RED);
        }

        assertThat(overlay.segmentCount()).isEqualTo(DebugOverlay.MAX_SEGMENTS);
    }

    @Test
    void hiddenOverlayIgnoresShapesMetricsAndDrawing() {
        DebugOverlay overlay = new DebugOverlay(true, false);
        overlay.rect(1, 2, 3, 4, Color.GREEN);
        for (int i = 0; i < 120; i++) {
            overlay.recordFrame(1f / 60f, 1_000_000L, i, 0, 5, 2, 0);
        }

        overlay.renderWorld(canvas, world);
        overlay.renderPanel(canvas, 1280, 720);

        assertThat(canvas.calls).isEmpty();
        assertThat(overlay.panelLines()[0]).isEqualTo("FPS 0   frame 0.00 ms (max 0.00)");
    }

    @Test
    void shapesQueuedBeforeHidingAreDropped() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        overlay.rect(1, 2, 3, 4, Color.GREEN);
        overlay.setVisible(false);
        overlay.setVisible(true);

        overlay.renderWorld(canvas, world);

        assertThat(canvas.calls).isEmpty();
    }

    @Test
    void metricsArePublishedForEachOneSecondWindow() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        long tick = 0;
        for (int i = 0; i < 60; i++) {
            float frame = i == 30 ? 0.05f : (1f - 0.05f) / 59f;   // one 50 ms hitch in a one-second window
            tick += i == 30 ? 3 : 1;
            overlay.recordFrame(frame, i == 30 ? 4_000_000L : 1_000_000L, tick, 2, 18, 3, 0);
        }

        String[] lines = overlay.panelLines();

        assertThat(lines[0]).isEqualTo("FPS 60   frame 16.67 ms (max 50.00)");
        assertThat(lines[1]).isEqualTo("engine 1.05 ms (max 4.00)");
        assertThat(lines[2]).isEqualTo("fixed steps 1   dropped 2");
        assertThat(lines[3]).isEqualTo("entities 18   render calls 3");
    }

    @Test
    void culledModelsFollowTheRenderCalls() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        for (int i = 0; i < 60; i++) {
            overlay.recordFrame(1f / 60f, 1_000_000L, i, 0, 650, 140, 410);
        }

        assertThat(overlay.panelLines()[3]).isEqualTo("entities 650   render calls 140 (culled 410)");
    }

    @Test
    void stepsLastFrameComeFromTheFixedTickDifference() {
        DebugOverlay overlay = new DebugOverlay(true, true);
        overlay.recordFrame(0.01f, 0, 10, 0, 0, 0, 0);
        assertThat(overlay.panelLines()[2]).startsWith("fixed steps 0");   // first frame: no previous tick

        overlay.recordFrame(0.01f, 0, 13, 0, 0, 0, 0);

        assertThat(overlay.panelLines()[2]).startsWith("fixed steps 3");
    }

    @Test
    void panelIsDrawnTopLeftWithFourLines() {
        DebugOverlay overlay = new DebugOverlay(true, true);

        overlay.renderPanel(canvas, 1280, 720);

        assertThat(canvas.calls).hasSize(7);
        assertThat(canvas.calls.get(0)).isEqualTo("panel 0.0,628.0 300.0x92.0");   // 4 lines x 20 + 2 x 6 padding
        assertThat(canvas.calls.get(1)).isEqualTo("beginText");
        assertThat(canvas.calls.get(2)).startsWith("text 6.0,714.0 FPS");
        assertThat(canvas.calls.get(5)).startsWith("text 6.0,654.0 entities");
        assertThat(canvas.calls.get(6)).isEqualTo("endText");
    }
}
