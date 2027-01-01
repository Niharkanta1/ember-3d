package dev.ember3d.demo.wilds;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.util.Locale;

/** Plays by itself: twice round the road, on foot to all beacons, or to and fro over the same edges. */
final class Run {

    private static final float ROUNDS = 2f;
    private static final float NEAR = 1.6f;
    private static final float FOE_NEAR = 11f;
    /** So long without a step nearer, and it is over. */
    private static final float STUCK = 25f;
    private static final float FAR_SPEED = 25f;
    private static final float FAR_SECONDS = 128f;
    /** To and fro between two places with four edges between them. */
    private static final Vector3 FAR_FROM = new Vector3(-90f, 0f, 262f);
    private static final Vector3 FAR_TO = new Vector3(200f, 0f, 160f);

    private final World world;
    private final Wilds wilds;
    final String kind;
    /** Metres under the ground at worst; more than half a metre is a fall. */
    float under;
    int falls;
    int most;
    private float seconds;
    private float metres;
    private final Vector3 last = new Vector3();
    private RoadDriver driver;
    private int step;
    private float nearest = Float.MAX_VALUE;
    private float since;
    private boolean below;
    /** Why it did not come to its end; null when it did, or goes on. */
    String failed;

    Run(World world, Wilds wilds, String kind) {
        this.world = world;
        this.wilds = wilds;
        this.kind = kind;
        last.set(wilds.here());
        switch (kind) {
            case "drive" -> {
                wilds.getIn();
                driver = new RoadDriver(wilds.places.road, wilds.places.nearestOnRoad(wilds.at(wilds.car)));
            }
            case "walk" -> world.add(wilds.player, new Walker());
            case "far" -> {
                world.destroy(wilds.player);
                wilds.player = World.NONE;
                wilds.watcher = new Vector3(FAR_FROM);
            }
            default -> throw new IllegalArgumentException("No run '" + kind + "': drive, walk or far");
        }
    }

    /** Each frame, after the land; true when it is over. */
    boolean update(float delta) {
        seconds += delta;
        since += delta;
        most = Math.max(most, wilds.pieces.loaded());
        boolean over = failed != null || switch (kind) {
            case "drive" -> drive();
            case "walk" -> walk();
            default -> far();
        };
        Vector3 here = wilds.watcher != null ? wilds.watcher : wilds.here();
        metres += (float) Math.sqrt(Places.flat2(here, last));
        last.set(here);
        if (wilds.watcher == null) {
            float deep = wilds.land.heightAt(here.x, here.z) - here.y;
            under = Math.max(under, deep);
            falls += deep > 0.5f && !below ? 1 : 0;
            below = deep > 0.5f;
        }
        return over;
    }

    private boolean drive() {
        int before = driver.passed;
        driver.drive(world, wilds.car);
        if (driver.passed != before) {
            since = 0f;
        }
        return driver.rounds() >= ROUNDS || stuck();
    }

    private boolean far() {
        Vector3 w = wilds.watcher;
        float length = FAR_FROM.dst(FAR_TO);
        float along = seconds * FAR_SPEED % (2f * length);
        w.set(FAR_FROM).lerp(FAR_TO, (along > length ? 2f * length - along : along) / length);
        w.y = wilds.land.heightAt(w.x, w.z);
        return seconds > FAR_SECONDS;
    }

    private boolean walk() {
        if (wilds.fell()) {
            failed = "fell in a fight";
            return true;
        }
        if (fights()) {
            since = 0f;
            return false;
        }
        Places.Step to = wilds.places.walk.get(step);
        Vector3 here = wilds.here();
        float away = (float) Math.sqrt(Places.flat2(here, to.at()));
        if (away < nearest - 0.5f) {
            nearest = away;
            since = 0f;
        }
        if (away < (to.beacon() == null ? NEAR : 2.2f)) {
            if (to.beacon() != null) {
                wilds.use(wilds.find("beacon-" + to.beacon()));
            }
            step++;
            nearest = Float.MAX_VALUE;
            since = 0f;
            if (step == wilds.places.walk.size()) {
                Brains.stop(world, wilds.player);
                return true;
            }
            return false;
        }
        Brains.goTo(world, wilds.player, to.at());
        return stuck();
    }

    private boolean stuck() {
        if (since > STUCK) {
            Vector3 here = wilds.here();
            failed = String.format(Locale.ROOT, "stuck at %.0f, %.0f, step %d", here.x, here.z, step);
        }
        return failed != null;
    }

    /** Fights whoever is after the player and near. */
    private boolean fights() {
        Vector3 here = wilds.here();
        int foe = World.NONE;
        float best = FOE_NEAR;
        for (int i = 0; i < wilds.foes.alive.size; i++) {
            int each = wilds.foes.alive.get(i);
            float far = wilds.at(each).dst(here);
            if (world.get(each, Senses.class).aware && far < best) {
                best = far;
                foe = each;
            }
        }
        if (foe == World.NONE) {
            return false;
        }
        Health h = world.get(wilds.player, Health.class);
        h.invulnerableLeft = Math.max(h.invulnerableLeft, h.current < h.max / 2 ? 1f : 0f);   // the run has to end
        Fighter f = world.get(wilds.player, Fighter.class);
        Vector3 there = wilds.at(foe);
        if (Math.sqrt(Places.flat2(here, there)) > f.reach + 0.5f) {
            Brains.goTo(world, wilds.player, there);
            return true;
        }
        Brains.stop(world, wilds.player);
        Intent in = world.get(wilds.player, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.faceX = there.x - here.x;
        in.faceZ = there.z - here.z;
        f.strike = true;
        return true;
    }

    /** What it saw, for its report. */
    String line() {
        return String.format(Locale.ROOT, "%s: %s after %.0f s and %.0f m, %d of %d beacons lit, %d foes left, "
                + "%d pieces at most, %d gaps, %d falls, %.2f m under the ground at worst", kind,
                failed == null ? "ended" : failed, seconds, metres, wilds.lit(), wilds.places.beacons.size(),
                wilds.foes.alive.size, most, wilds.gaps, falls, under);
    }
}
