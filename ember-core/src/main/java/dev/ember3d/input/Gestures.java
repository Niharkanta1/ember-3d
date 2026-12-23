package dev.ember3d.input;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import java.util.Objects;

/**
 * What the fingers are doing (F3-144), as values a game reads each frame: tap, long press, drag, pinch and turn. On the
 * desktop the left mouse button is one finger. Call {@link #update} once a frame, before reading. Fingers that began on
 * a button of the UI or on an on-screen control are left out. A finger does one of these at a time: once a second
 * finger comes, the first one is no tap and no drag any more until all are lifted. Places are window pixels, y down.
 */
@PublicApi
public final class Gestures {

    private static final int IDLE = 0;
    private static final int DOWN = 1;
    private static final int HELD = 2;
    private static final int DRAG = 3;
    private static final int TWO = 4;
    private static final int REST = 5;   // until all fingers are lifted

    private final Input input;
    private final Time time;
    private final TouchThresholds thresholds;
    private final float density;
    private final Vector2 start = new Vector2();
    private final Vector2 now = new Vector2();
    private final Vector2 centre = new Vector2();
    private final Vector2 other = new Vector2();
    private final Vector2 lastTap = new Vector2();
    private double lastTapTime = Double.NEGATIVE_INFINITY;
    private int state;
    private int finger;
    private int second;
    private double since;
    private boolean fromHeld;
    private boolean tapped;
    private boolean doubleTapped;
    private boolean held;
    private boolean dropped;
    private float pinch = 1f;
    private float turn;
    private float spread;
    private float angle;

    /** With the usual thresholds and this screen's density. */
    public Gestures(Input input, Time time) {
        this(input, time, TouchThresholds.DEFAULTS, Gdx.graphics == null ? 1f : Gdx.graphics.getDensity());
    }

    /** {@code density}: window pixels for one dp of the thresholds. */
    public Gestures(Input input, Time time, TouchThresholds thresholds, float density) {
        this.input = Objects.requireNonNull(input, "input");
        this.time = Objects.requireNonNull(time, "time");
        this.thresholds = Objects.requireNonNull(thresholds, "thresholds");
        this.density = density > 0f ? density : 1f;
    }

    /** Reads the fingers of this frame. */
    public void update() {
        tapped = false;
        doubleTapped = false;
        held = false;
        dropped = false;
        pinch = 1f;
        turn = 0f;
        int count = 0;
        int a = -1;
        int b = -1;
        int quick = -1;
        for (int p = 0; p < input.maxPointers(); p++) {
            if (input.pointerDown(p)) {
                count++;
                if (a < 0) {
                    a = p;
                } else if (b < 0) {
                    b = p;
                }
            } else if (input.pointerJustDown(p) && input.pointerJustUp(p)) {
                quick = p;
            }
        }
        double seconds = time.unscaledElapsed();
        if (state == DOWN || state == HELD || state == DRAG) {
            input.pointerScreen(finger, now);
            if (count < 2 && !input.pointerDown(finger)) {
                if (state == DOWN && now.dst(start) <= slop()) {
                    tap(seconds);
                }
                dropped = state == DRAG;
                state = count == 0 ? IDLE : REST;
            }
        }
        if (count == 0) {
            if (state == IDLE && quick >= 0 && !tapped && !dropped) {
                input.pointerScreen(quick, now);
                tap(seconds);
            }
            state = IDLE;
            return;
        }
        if (count >= 2) {
            two(a, b);
            return;
        }
        if (state == TWO) {
            state = REST;
        } else if (state == IDLE) {
            state = DOWN;
            finger = a;
            since = seconds;
            input.pointerScreen(a, start);
            now.set(start);
        } else if ((state == DOWN || state == HELD) && now.dst(start) > slop()) {
            fromHeld = state == HELD;
            state = DRAG;
        } else if (state == DOWN && seconds - since >= thresholds.longPressTime()) {
            state = HELD;
            held = true;
        }
    }

    private void two(int a, int b) {
        input.pointerScreen(a, now);
        input.pointerScreen(b, other);
        centre.set(now).add(other).scl(0.5f);
        float dx = other.x - now.x;
        float dy = other.y - now.y;
        float apart = Math.max(1f, (float) Math.sqrt(dx * dx + dy * dy));
        float direction = (float) Math.toDegrees(Math.atan2(dy, dx));
        if (state == TWO && finger == a && second == b) {
            pinch = apart / spread;
            turn = direction - angle;
            turn = turn > 180f ? turn - 360f : turn < -180f ? turn + 360f : turn;
        }
        state = TWO;
        finger = a;
        second = b;
        spread = apart;
        angle = direction;
    }

    private void tap(double seconds) {
        tapped = true;
        doubleTapped = seconds - lastTapTime <= thresholds.doubleTapTime() + thresholds.tapTime()
                && lastTap.dst(now) <= 3f * slop();
        lastTapTime = doubleTapped ? Double.NEGATIVE_INFINITY : seconds;
        lastTap.set(now);
    }

    private float slop() {
        return thresholds.tapSlop() * density;
    }

    /** True in the frame a finger was lifted that neither moved nor was held long; {@code out} is where. */
    public boolean tapped(Vector2 out) {
        if (tapped) {
            out.set(now);
        }
        return tapped;
    }

    /** True together with {@link #tapped} for the second of two quick taps at one place. */
    public boolean doubleTapped() {
        return doubleTapped;
    }

    /** True in the frame a finger has been still for long enough (a long press); {@code out} is where. */
    public boolean held(Vector2 out) {
        if (held) {
            out.set(now);
        }
        return held;
    }

    /** True while one finger drags; where it began and where it is. */
    public boolean dragging(Vector2 from, Vector2 to) {
        if (state != DRAG) {
            return false;
        }
        from.set(start);
        to.set(now);
        return true;
    }

    /** Whether the drag, going on or just {@link #dropped}, began with a long press. */
    public boolean dragHeld() {
        return fromHeld;
    }

    /** True in the frame the finger of a drag was lifted; not when a second finger ended the drag. */
    public boolean dropped(Vector2 from, Vector2 to) {
        if (dropped) {
            from.set(start);
            to.set(now);
        }
        return dropped;
    }

    /** True while two fingers are down; the place between them. */
    public boolean twoFingers(Vector2 middle) {
        if (state != TWO) {
            return false;
        }
        middle.set(centre);
        return true;
    }

    /** How the distance of two fingers changed since the last frame: 1 is not at all, 2 is twice as far apart. */
    public float pinch() {
        return pinch;
    }

    /** Degrees that two fingers turned since the last frame, clockwise on the screen. */
    public float turn() {
        return turn;
    }
}
