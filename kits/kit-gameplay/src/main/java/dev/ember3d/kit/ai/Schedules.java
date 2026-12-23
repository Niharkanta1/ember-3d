package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Where everybody with a {@link Schedule} should be now (F3-136), a system. Add it after the {@link WorldClock} and
 * before the {@link BrainSystem}, whose {@link Brains#schedule} state takes them there.
 *
 * <pre>{@code
 * Schedules schedules = new Schedules(world(), context.assets(), clock, flags).nav(backend);
 * world().addSystem(schedules);
 * brains.state("day", Brains.schedule(schedules, null));
 * schedules.settle();      // in enter, when the map is loaded and the clock is set
 * }</pre>
 *
 * <p>A place is the spawn points of a tag, each for one person, or for as many as its property {@code seats} says, side
 * by side. Who finds them taken stands near, and takes one that gets free. Who should be at a place that this map does
 * not have is away: such an entity lives on with its {@code Schedule} and its {@code LevelNode} only, so nothing draws
 * it and nobody meets it, and gets everything back when it returns. Not for entities of an {@code EntityPool}.
 */
@PublicApi
public final class Schedules extends EntitySystem {

    private static final Log LOG = Log.get("ai");
    /** Metres from seat to seat, and the least between two people who stand. */
    private static final float APART = 0.9f;
    /** People near a place stand in circles so far from its middle, metres. */
    private static final float[] CIRCLES = {1.5f, 2.6f, 3.7f};
    /** What may be on the ground so far from where it was looked for, metres. */
    private static final float OFF = 0.4f;
    /** Steps after which it looks also when the clock stands: a flag may have changed. */
    private static final int LOOK_STEPS = 60;

    /** All spawn points of a tag. */
    static final class Place {
        /** The middle of the first one. */
        final Vector3 middle = new Vector3();
        final List<Vector3> seats = new ArrayList<>();
        final List<Vector3> facing = new ArrayList<>();
        final IntArray taken = new IntArray();
    }

    /** What an entity that is away and its children had, parents first. */
    static final class Away {
        final IntArray entities = new IntArray();
        final IntArray parents = new IntArray();
        final List<List<Object>> components = new ArrayList<>();
    }

    private final Assets assets;
    private final WorldClock clock;
    private final WorldFlags flags;
    private NavBackend nav;
    private Map<String, DayPlan> plans;
    private int generation;
    private Map<String, Place> places;
    private final IntArray waiting = new IntArray();
    /** Entities that are away, to clear up after one that was destroyed meanwhile. */
    private final IntArray gone = new IntArray();
    private final List<Away> kept = new ArrayList<>();
    private int lookedDay;
    private int lookedMinute = -1;
    private int steps;
    private boolean look;
    private final Vector3 scratch = new Vector3();
    private final Vector3 found = new Vector3();
    private final Vector3 ground = new Vector3();
    private final Vector3 beside = new Vector3();

    public Schedules(World world, Assets assets, WorldClock clock, WorldFlags flags) {
        super(Phase.FIXED, world.family(Schedule.class));
        this.assets = Objects.requireNonNull(assets, "assets");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.flags = Objects.requireNonNull(flags, "flags");
    }

    /** Has people who find a place taken stand only where one can walk to it; without this, walls are not known. */
    public Schedules nav(NavBackend nav) {
        this.nav = nav;
        return this;
    }

    /**
     * Puts everybody at once where the clock says, or away. Call it when a map has been loaded and after setting the
     * clock; not while a system runs.
     */
    public void settle() {
        places = null;
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            Schedule s = world().get(all.get(i), Schedule.class);
            free(s);
            s.due = null;
            s.since = Integer.MIN_VALUE;
        }
        waiting.clear();
        for (int i = 0; i < all.size; i++) {
            decide(all.get(i));
        }
        seat();
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            Schedule s = world().get(entity, Schedule.class);
            if (s.due == null || world().has(entity, Busy.class)) {
                continue;
            }
            s.leaving = false;
            if (!s.here) {
                if (s.away == null) {
                    sendAway(entity, s);
                }
                continue;
            }
            if (s.away != null) {
                comeBack(entity, s, s.placed ? s.spot : s.place.middle);
            } else if (s.placed) {
                world().get(entity, Transform.class).teleport(s.spot);
            }
            if (s.placed) {
                world().get(entity, Transform.class)
                        .setRotation(MathUtils.atan2(s.facing.x, s.facing.z) * MathUtils.radiansToDegrees, 0f, 0f)
                        .skipInterpolation();
                s.there = true;
                Walker walker = world().get(entity, Walker.class);
                if (walker != null) {
                    walker.stop();
                }
            }
        }
    }

    /**
     * The tag of the place where somebody should be now, also while they are still on their way; {@code ""} when that
     * is in another map, or they have nothing to do.
     */
    public String doing(int entity) {
        Schedule s = world().get(entity, Schedule.class);
        return s == null || s.due == null || !s.here ? "" : s.due.place();
    }

    @Override
    protected void begin() {
        look = clock.minute() != lookedMinute || clock.day() != lookedDay || ++steps >= LOOK_STEPS;
        if (look) {
            lookedMinute = clock.minute();
            lookedDay = clock.day();
            steps = 0;
            waiting.clear();
            if (plans != null && generation != assets.generation()) {
                reload();
            }
        }
        for (int i = gone.size - 1; i >= 0; i--) {
            if (!world().isAlive(gone.get(i))) {
                gone.removeIndex(i);
                Away away = kept.remove(i);
                for (int k = 1; k < away.entities.size; k++) {
                    world().destroy(away.entities.get(k));
                }
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        Schedule s = world().get(entity, Schedule.class);
        if (look || s.known == null) {
            decide(entity);
        }
    }

    @Override
    protected void end() {
        if (waiting.size > 0) {
            seat();
            waiting.clear();
        }
        IntArray all = family().entities();
        boolean came = false;   // one in a step: it is in the world only after this system
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            Schedule s = world().get(entity, Schedule.class);
            if (s.away != null && s.here) {
                came = came || arrive(entity, s);
            } else if (s.leaving && !s.here && s.away == null && !world().has(entity, Busy.class)) {
                sendAway(entity, s);
            }
        }
    }

    // ---- What is due ---------------------------------------------------------------------------------------------

    private void decide(int entity) {
        Schedule s = world().get(entity, Schedule.class);
        if (!Objects.equals(s.known, s.id == null ? "" : s.id)) {
            s.known = s.id == null ? "" : s.id;
            s.plan = plan(s.known, entity);
            free(s);
            s.due = null;
            s.since = Integer.MIN_VALUE;
        }
        if (s.plan == null) {
            return;
        }
        int since = s.plan.since(clock.day(), clock.minute(), flags);
        int entry = since == Integer.MIN_VALUE ? -1 : s.plan.entry(since, flags);
        DayPlan.Entry due = entry < 0 ? null : s.plan.entries[entry];
        if (due != s.due) {
            free(s);
            s.due = due;
            s.place = due == null || due.place().isEmpty() ? null : place(due.place());
            s.here = s.place != null;
            s.there = false;
            s.leaving = false;
            if (due != null && !s.here) {
                s.door = due.by();
            }
        }
        s.since = since;
        if (s.here && s.seat < 0) {
            waiting.add(entity);
        }
    }

    private DayPlan plan(String id, int entity) {
        if (plans == null) {
            plans = read();
            generation = assets.generation();
        }
        DayPlan plan = plans.get(id);
        if (plan == null) {
            LOG.warn("Entity " + entity + " \"" + world().name(entity) + "\" has the schedule \"" + id
                    + "\", which is in no file that is loaded (known: " + plans.keySet() + ")");
        }
        return plan;
    }

    private void reload() {
        generation = assets.generation();
        try {
            plans = read();
        } catch (IllegalArgumentException e) {
            LOG.warn("Schedules stay as they were:\n" + e.getMessage());
            return;
        }
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            world().get(all.get(i), Schedule.class).known = null;
        }
    }

    private Map<String, DayPlan> read() {
        Map<String, DayPlan> out = new HashMap<>();
        for (String id : assets.ids()) {
            if (!"json".equals(assets.type(id)) || !assets.isLoaded(id)) {
                continue;
            }
            JsonValue json = assets.get(id, JsonValue.class);
            if (DayPlan.isDayPlan(json)) {
                DayPlan plan = DayPlan.parse(json, id);
                if (out.put(plan.id(), plan) != null) {
                    throw new IllegalArgumentException(id + ": the schedule \"" + plan.id()
                            + "\" is in another file too");
                }
            }
        }
        return out;
    }

    // ---- Places --------------------------------------------------------------------------------------------------

    /** The place of a tag in this map, or null. */
    Place place(String tag) {
        if (places == null) {
            places = new HashMap<>();
            IntArray all = new IntArray();
            world().entities(all);
            for (int i = 0; i < all.size; i++) {
                SpawnPoint spawn = world().get(all.get(i), SpawnPoint.class);
                if (spawn != null && spawn.tag != null) {
                    add(all.get(i), places.computeIfAbsent(spawn.tag, t -> new Place()));
                }
            }
        }
        return places.get(tag);
    }

    private void add(int spawn, Place to) {
        Vector3 at = world().transforms().getWorldPosition(spawn, new Vector3());
        Vector3 facing = world().transforms().getWorldForward(spawn, new Vector3());
        facing.y = 0f;
        if (facing.isZero(1e-4f)) {
            facing.set(0f, 0f, 1f);
        }
        facing.nor();
        if (to.seats.isEmpty()) {
            to.middle.set(at);
        }
        int seats = seats(spawn);
        for (int i = 0; i < seats; i++) {
            float aside = (i - (seats - 1) / 2f) * APART;
            to.seats.add(new Vector3(at).add(facing.z * aside, 0f, -facing.x * aside));
            to.facing.add(facing);
            to.taken.add(World.NONE);
        }
    }

    private int seats(int spawn) {
        LevelNode node = world().get(spawn, LevelNode.class);
        JsonValue words = node == null || node.properties == null ? null : new JsonReader().parse(node.properties);
        JsonValue seats = words == null || !words.isObject() ? null : words.get("seats");
        if (seats == null) {
            return 1;
        }
        try {
            return Math.max(0, seats.asInt());
        } catch (RuntimeException e) {
            LOG.warn("The spawn point \"" + node.node + "\" has seats that are no number; it takes one");
            return 1;
        }
    }

    private void free(Schedule s) {
        if (s.place != null && s.seat >= 0 && s.seat < s.place.taken.size) {
            s.place.taken.set(s.seat, World.NONE);
        }
        s.seat = -1;
        s.placed = false;
    }

    /** Gives those who wait a seat, whoever is due longest first, or a place near. */
    private void seat() {
        for (int i = 1; i < waiting.size; i++) {   // few, and most often in order
            for (int k = i; k > 0 && before(waiting.get(k), waiting.get(k - 1)); k--) {
                waiting.swap(k, k - 1);
            }
        }
        for (int i = 0; i < waiting.size; i++) {
            int entity = waiting.get(i);
            Schedule s = world().get(entity, Schedule.class);
            int seat = freeSeat(s.place);
            if (seat >= 0) {
                s.place.taken.set(seat, entity);
                s.seat = seat;
                s.spot.set(s.place.seats.get(seat));
                s.facing.set(s.place.facing.get(seat));
                s.placed = true;
                s.there = false;
            } else if (!s.placed && near(entity, s.place.middle, s.spot)) {
                s.facing.set(s.place.middle).sub(s.spot);
                s.facing.y = 0f;
                s.facing.nor();
                s.placed = true;
                s.there = false;
            }
        }
    }

    private boolean before(int a, int b) {
        int sinceA = world().get(a, Schedule.class).since;
        int sinceB = world().get(b, Schedule.class).since;
        return sinceA < sinceB || sinceA == sinceB && a < b;
    }

    private int freeSeat(Place place) {
        for (int i = 0; i < place.taken.size; i++) {
            int by = place.taken.get(i);
            if (by == World.NONE || !world().isAlive(by) || !world().has(by, Schedule.class)) {
                return i;
            }
        }
        return -1;
    }

    /** A place to stand around another, where nobody is or will be. */
    private boolean near(int entity, Vector3 middle, Vector3 out) {
        Walker walker = world().get(entity, Walker.class);
        int kind = walker == null ? 0 : walker.kind;
        boolean known = nav != null && nav.nearestWalkable(middle, kind, ground);
        for (int c = 0; c < CIRCLES.length; c++) {
            int count = (int) (MathUtils.PI2 * CIRCLES[c] / (APART * 1.2f));
            for (int i = 0; i < count; i++) {
                float angle = MathUtils.PI2 * i / count;
                scratch.set(middle).add(MathUtils.sin(angle) * CIRCLES[c], 0f, MathUtils.cos(angle) * CIRCLES[c]);
                if (known) {
                    if (!nav.nearestWalkable(scratch, kind, found) || flat(found, scratch) > OFF
                            || !nav.walkableStraight(ground, found, kind)) {
                        continue;
                    }
                    scratch.set(found);
                }
                if (isFree(entity, scratch)) {
                    out.set(scratch);
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether nobody else will stand there, and no seat is there. */
    private boolean isFree(int entity, Vector3 at) {
        for (Place place : places.values()) {
            for (int i = 0; i < place.seats.size(); i++) {
                if (flat(place.seats.get(i), at) < APART) {
                    return false;
                }
            }
        }
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            Schedule other = world().get(all.get(i), Schedule.class);
            if (all.get(i) != entity && other.placed && flat(other.spot, at) < APART) {
                return false;
            }
        }
        return true;
    }

    static float flat(Vector3 a, Vector3 b) {
        float x = a.x - b.x;
        float z = a.z - b.z;
        return (float) Math.sqrt(x * x + z * z);
    }

    // ---- Away ----------------------------------------------------------------------------------------------------

    /** Brings somebody back by the door they left by, or beside one whose place that is, when nobody is in the way. */
    private boolean arrive(int entity, Schedule s) {
        Place door = s.door.isEmpty() ? null : place(s.door);
        Vector3 at = door != null ? door.middle : s.placed ? s.spot : s.place.middle;
        int inWay = inWay(entity, at);
        if (inWay != World.NONE && world().get(inWay, Schedule.class).there && near(entity, at, beside)) {
            at = beside;
            inWay = inWay(entity, at);
        }
        if (inWay != World.NONE) {
            return false;   // the next step will do
        }
        comeBack(entity, s, at);
        return true;
    }

    private int inWay(int entity, Vector3 at) {
        IntArray all = family().entities();
        for (int i = 0; i < all.size; i++) {
            int other = all.get(i);
            Transform t = other == entity ? null : world().get(other, Transform.class);
            if (t != null && flat(t.position, at) < APART && Math.abs(t.position.y - at.y) < 1.5f) {
                return other;
            }
        }
        return World.NONE;
    }

    private void comeBack(int entity, Schedule s, Vector3 at) {
        Away away = s.away;
        s.away = null;
        int index = gone.indexOf(entity);
        gone.removeIndex(index);
        kept.remove(index);
        List<Object> own = away.components.get(0);
        for (int i = 0; i < own.size(); i++) {
            if (own.get(i) instanceof Transform t) {
                t.teleport(at);
            } else if (own.get(i) instanceof Walker w) {
                w.stop();
            }
        }
        for (int e = 0; e < away.entities.size; e++) {
            int each = away.entities.get(e);
            if (!world().isAlive(each)) {
                continue;
            }
            List<Object> components = away.components.get(e);
            for (int i = 0; i < components.size(); i++) {
                world().add(each, components.get(i));
            }
            if (away.parents.get(e) != World.NONE) {
                world().transforms().attach(each, away.parents.get(e));
            }
        }
    }

    private void sendAway(int entity, Schedule s) {
        s.leaving = false;
        s.there = false;
        Away away = new Away();
        away.entities.add(entity);
        away.parents.add(World.NONE);
        for (int i = 0; i < away.entities.size; i++) {   // grows by the children
            int parent = away.entities.get(i);
            int before = away.entities.size;
            world().transforms().getChildren(parent, away.entities);
            for (int k = before; k < away.entities.size; k++) {
                away.parents.add(parent);
            }
        }
        for (int i = 0; i < away.entities.size; i++) {
            List<Object> components = new ArrayList<>();
            world().components(away.entities.get(i), components);
            if (i == 0) {
                components.removeIf(c -> c instanceof Schedule || c instanceof LevelNode);
            }
            away.components.add(components);
        }
        for (int i = away.entities.size - 1; i >= 0; i--) {   // children before their parents, so none is moved
            for (Object each : away.components.get(i)) {
                world().remove(away.entities.get(i), each.getClass());
            }
        }
        s.away = away;
        gone.add(entity);
        kept.add(away);
    }
}
