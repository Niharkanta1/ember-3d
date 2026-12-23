package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.math.Vector2;
import dev.ember3d.input.Gestures;
import dev.ember3d.input.InputCapture;
import org.junit.jupiter.api.Test;

/** What the fingers do, told apart (F3-144, criterion 4). Here because it uses the cameras' harness. */
class GesturesTest {

    static final double FRAME = 1.0 / 60.0;

    final CameraHarness h = new CameraHarness();
    final Gestures g = new Gestures(h.input, h.time);
    final Vector2 a = new Vector2();
    final Vector2 b = new Vector2();
    int taps;
    int doubles;
    int holds;
    int drags;
    int drops;
    int pairs;

    private void frames(int count) {
        for (int i = 0; i < count; i++) {
            h.frame(FRAME);
            g.update();
            taps += g.tapped(a) ? 1 : 0;
            doubles += g.doubleTapped() ? 1 : 0;
            holds += g.held(a) ? 1 : 0;
            drags += g.dragging(a, b) ? 1 : 0;
            drops += g.dropped(a, b) ? 1 : 0;
            pairs += g.twoFingers(a) ? 1 : 0;
        }
    }

    private void counts(int taps, int doubles, int holds, int drops) {
        assertThat(new int[] {this.taps, this.doubles, this.holds, this.drops})
                .containsExactly(taps, doubles, holds, drops);
    }

    @Test
    void aTapAndADoubleTap() {
        h.source.touchDown(300, 200, 0, Buttons.LEFT);
        frames(5);
        h.source.touchUp(303, 200, 0, Buttons.LEFT);
        frames(1);
        counts(1, 0, 0, 0);
        assertThat(a).isEqualTo(new Vector2(303f, 200f));
        frames(5);
        h.source.touchDown(302, 200, 0, Buttons.LEFT);   // down and up in one frame
        h.source.touchUp(302, 200, 0, Buttons.LEFT);
        frames(10);
        counts(2, 1, 0, 0);
        assertThat(drags + pairs).isZero();
    }

    @Test
    void aLongPressAndADragAfterIt() {
        h.source.touchDown(300, 200, 0, Buttons.LEFT);
        frames(40);
        counts(0, 0, 1, 0);
        h.source.touchDragged(400, 260, 0);
        frames(1);
        assertThat(g.dragging(a, b)).isTrue();
        assertThat(g.dragHeld()).isTrue();
        assertThat(a).isEqualTo(new Vector2(300f, 200f));
        assertThat(b).isEqualTo(new Vector2(400f, 260f));
        h.source.touchUp(400, 260, 0, Buttons.LEFT);
        frames(3);
        counts(0, 0, 1, 1);
    }

    @Test
    void aDragIsNoTapAndNoLongPress() {
        h.source.touchDown(300, 200, 0, Buttons.LEFT);
        frames(2);
        h.source.touchDragged(330, 200, 0);
        frames(60);
        assertThat(g.dragHeld()).isFalse();
        h.source.touchUp(300, 200, 0, Buttons.LEFT);
        frames(2);
        counts(0, 0, 0, 1);
        assertThat(drags).isEqualTo(60);
    }

    @Test
    void twoFingersPinchAndTurnAndNothingElse() {
        h.source.touchDown(300, 200, 0, Buttons.LEFT);
        frames(3);
        h.source.touchDown(500, 200, 1, Buttons.LEFT);
        frames(1);
        assertThat(g.pinch()).isEqualTo(1f);
        h.source.touchDragged(400, 100, 0);
        h.source.touchDragged(400, 500, 1);
        frames(1);
        assertThat(g.pinch()).isCloseTo(2f, within(1e-4f));
        assertThat(g.turn()).isCloseTo(90f, within(1e-3f));
        h.source.touchUp(400, 500, 1, Buttons.LEFT);
        frames(40);
        h.source.touchDragged(100, 100, 0);
        frames(2);
        h.source.touchUp(100, 100, 0, Buttons.LEFT);
        frames(2);
        counts(0, 0, 0, 0);
        assertThat(drags).isZero();
    }

    @Test
    void aFingerOnAButtonIsNothing() {
        boolean[] captured = {true};
        h.input.setCapture(new InputCapture() {
            @Override
            public boolean capturesPointer() {
                return captured[0];
            }

            @Override
            public boolean capturesKeyboard() {
                return false;
            }
        });
        h.source.touchDown(300, 200, 0, Buttons.LEFT);
        frames(40);
        captured[0] = false;
        h.source.touchDragged(500, 200, 0);
        frames(2);
        h.source.touchUp(500, 200, 0, Buttons.LEFT);
        frames(2);
        counts(0, 0, 0, 0);
        assertThat(drags + pairs).isZero();
    }
}
