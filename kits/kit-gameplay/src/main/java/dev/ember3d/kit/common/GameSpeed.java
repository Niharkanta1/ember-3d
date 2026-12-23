package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/**
 * How fast the game goes (F3-149): paused, or 1, 2 or 3 times. It sets {@link Time#setTimeScale}, so everything in
 * fixed steps does the same at each speed, only in more steps a frame; the camera, menus and orders go on while it
 * is paused.
 *
 * <p>Call {@link #update} each frame. A device that cannot make so many steps would fall behind without a word; instead
 * the speed goes back by one, with {@link SpeedChanged#tooSlow}. One long frame, as when a map was loaded, is no
 * reason: it has to be too slow for two spans of two seconds in a row.
 */
@PublicApi
public final class GameSpeed {

    public static final int FASTEST = 3;
    /** Real seconds that are looked at, and the share of steps lost in them that is too much. */
    private static final float SPAN = 2f;
    private static final float LOST = 0.1f;

    private final Time time;
    private final EventBus events;
    private int speed = 1;
    private int before = 1;
    private float watched;
    private long dropped;
    private boolean late;

    public GameSpeed(Time time, EventBus events) {
        this.time = Objects.requireNonNull(time, "time");
        this.events = Objects.requireNonNull(events, "events");
        dropped = time.droppedFixedSteps();
        time.setTimeScale(1f);
    }

    /**
     * @param speed 0 to 3
     * @throws IllegalArgumentException for any other
     */
    public void set(int speed) {
        if (speed < 0 || speed > FASTEST) {
            throw new IllegalArgumentException("speed must be 0 to " + FASTEST + " (was " + speed + ")");
        }
        change(speed, false);
    }

    private void change(int to, boolean tooSlow) {
        watched = 0f;
        dropped = time.droppedFixedSteps();
        if (to == speed) {
            return;
        }
        before = speed > 0 ? speed : before;
        speed = to;
        time.setTimeScale(to);
        events.publish(new SpeedChanged(to, tooSlow));
    }

    /** 0 while paused. */
    public int speed() {
        return speed;
    }

    /** Pauses, or goes on as fast as before. */
    public void toggle() {
        set(speed == 0 ? before : 0);
    }

    /** Looks whether the device keeps up; once a frame. */
    public void update() {
        if (speed <= 1 || time.paused()) {
            watched = 0f;
            dropped = time.droppedFixedSteps();
            late = false;
            return;
        }
        watched += time.unscaledDelta();
        if (watched >= SPAN) {
            float lost = (time.droppedFixedSteps() - dropped) * time.fixedDelta() / (watched * speed);
            watched = 0f;
            dropped = time.droppedFixedSteps();
            boolean again = late;
            late = lost > LOST;
            if (late && again) {
                late = false;
                change(speed - 1, true);
            }
        }
    }
}
