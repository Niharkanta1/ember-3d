package dev.ember3d.kit.common;

import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Environments;
import dev.ember3d.save.SaveData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The time in the game's world (F3-136), a system: a day, from 1, and an hour, from 0 to 24. It begins on day 1 at 8
 * and stands still while the game is paused. {@link HourBegan} says when an hour begins.
 *
 * <pre>{@code
 * WorldClock clock = new WorldClock(world(), context.time(), context.events());
 * world().addSystem(clock);
 * clock.light(context.renderer().environment(), 6f, "env.day", 20f)
 *      .light(context.renderer().environment(), 19f, "env.night", 30f);
 * clock.set(1, 17.5f);
 * }</pre>
 */
@PublicApi
public final class WorldClock extends EntitySystem {

    private static final int DAY = 24 * 60;

    /** Game minutes in a real second; 1 makes a day of 24 minutes. Nothing above 0 stops the clock. */
    public float minutesPerSecond = 1f;
    /** Whether it goes. */
    public boolean running = true;

    private record Light(Environments environments, float from, String environment, float seconds) {
    }

    private final Time time;
    private final EventBus events;
    private final List<Light> lights = new ArrayList<>();
    private int day = 1;
    /** Minutes since midnight, below {@link #DAY}. */
    private double minutes = 8 * 60;
    private Light shown;

    public WorldClock(World world, Time time, EventBus events) {
        super(Phase.FIXED, world.family(WorldClock.class));   // it works on no entities
        this.time = Objects.requireNonNull(time, "time");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** From 1. */
    public int day() {
        return day;
    }

    /** From 0 to below 24, with fractions: 18.5 is half past six in the evening. */
    public float hour() {
        return Math.min((float) (minutes / 60), Math.nextDown(24f));
    }

    /** Whole minutes since midnight, 0 to 1439. */
    public int minute() {
        return (int) minutes;
    }

    /**
     * Sets the time, forwards or back; the light changes at once and no {@link HourBegan} is sent. Follow it with
     * {@code Schedules.settle} if people should be where they belong at once too.
     *
     * @param day from 1
     * @param hour from 0; 24 and more are hours of a later day
     */
    public void set(int day, float hour) {
        if (day < 1 || !(hour >= 0f) || hour > 24_000f) {
            throw new IllegalArgumentException("A clock needs a day from 1 and an hour from 0 (was day " + day
                    + ", hour " + hour + ")");
        }
        double all = (double) hour * 60;
        this.day = day + (int) (all / DAY);
        minutes = all % DAY;
        shown = null;
    }

    /**
     * Has the light change when it is so late: the last of these before the current hour is shown, over midnight too.
     *
     * @param fromHour 0 to below 24
     * @param seconds real seconds the change takes while the clock runs; the first one and one after {@link #set} are
     *     there at once
     */
    public WorldClock light(Environments environments, float fromHour, String environment, float seconds) {
        if (!(fromHour >= 0f && fromHour < 24f) || !(seconds >= 0f)) {
            throw new IllegalArgumentException("Light needs an hour from 0 to below 24 and 0 or more seconds (was hour "
                    + fromHour + ", " + seconds + " s)");
        }
        lights.add(new Light(Objects.requireNonNull(environments, "environments"), fromHour,
                Objects.requireNonNull(environment, "environment"), seconds));
        lights.sort(Comparator.comparingDouble(Light::from));
        shown = null;
        return this;
    }

    @Override
    protected void begin() {
        float delta = time.fixedDelta();
        if (running && minutesPerSecond > 0f && delta > 0f) {
            int hour = (int) (minutes / 60);
            minutes += (double) minutesPerSecond * delta;
            for (int now = (int) (minutes / 60); hour < now;) {
                hour++;
                if (hour == 24) {
                    hour = 0;
                    now -= 24;
                    day++;
                    minutes -= DAY;
                }
                events.queue(new HourBegan(day, hour));
            }
        }
        light();
    }

    private void light() {
        if (lights.isEmpty()) {
            return;
        }
        float hour = hour();
        Light now = lights.get(lights.size() - 1);
        for (int i = 0; i < lights.size() && lights.get(i).from <= hour; i++) {
            now = lights.get(i);
        }
        if (now != shown) {
            now.environments.show(now.environment, shown == null ? 0f : now.seconds);
            shown = now;
        }
    }

    @Override
    protected void process(int entity, float delta) {
    }

    /** Writes the time, the speed and whether it runs. */
    public void save(SaveData into) {
        into.set("day", day).set("minutes", (float) minutes).set("speed", minutesPerSecond).set("running", running);
    }

    /** Goes to what {@link #save} wrote; what is missing stays as it is. */
    public void load(SaveData from) {
        set(Math.max(1, from.getInt("day", day)), Math.max(0f, from.getFloat("minutes", (float) minutes)) / 60f);
        minutesPerSecond = from.getFloat("speed", minutesPerSecond);
        running = from.getBool("running", running);
    }
}
