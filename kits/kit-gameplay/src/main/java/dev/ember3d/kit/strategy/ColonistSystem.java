package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.save.SaveData;
import java.util.Objects;

/**
 * Lets every {@link Colonist} live (F3-149), in fixed steps: needs fall with the hours of the {@link WorldClock};
 * who is hungry eats from the stores, who is tired goes to bed, and everybody else takes the best job of the
 * {@link JobBoard}. Add it after the board and before {@link GroupMoveSystem}. It uses no chance, so the same steps
 * end the same.
 */
@PublicApi
public final class ColonistSystem extends EntitySystem {

    private static final float REACH = 1.2f;
    private static final float CROWD = 2f;
    /** Real seconds over a meal, and a slice of building before looking for something more urgent. */
    private static final float MEAL = 3f;
    private static final float SHIFT = 15f;
    /** So many choose their next work in one step. */
    private static final int CHOICES = 4;

    /** How fast the needs fall in an hour of the game. */
    public float foodPerHour = 0.04f;
    public float restPerHour = 0.05f;
    public float joyPerHour = 0.03f;
    /** Below these they see to themselves before they work. */
    public float hungry = 0.4f;
    public float tired = 0.25f;
    public float bored = 0.25f;
    /** They sleep from this hour if they are at all tired, and get up when rested. */
    public float bedtime = 22f;
    /** Hours without food until somebody leaves. */
    public float leaveAfter = 48f;
    /** How fast everybody works, 1 for the usual: more with good tools. */
    public float hands = 1f;

    private final JobBoard board;
    private final Buildings buildings;
    private final GroupMoveSystem moving;
    private final WorldClock clock;
    private final EventBus events;
    private final Family comforts;
    private final Vector2 spot = new Vector2();
    private final Vector3 at = new Vector3();
    private final Array<Notice> notices = new Array<>();
    private int step;
    private int choices;

    public ColonistSystem(World world, JobBoard board, Buildings buildings, GroupMoveSystem moving, WorldClock clock,
            EventBus events) {
        super(Phase.FIXED, world.family(Colonist.class, Unit.class, Transform.class));
        this.board = Objects.requireNonNull(board, "board");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.moving = Objects.requireNonNull(moving, "moving");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.events = Objects.requireNonNull(events, "events");
        comforts = world.family(Comfort.class, Transform.class);
        events.on(Died.class, d -> dropLoad(d.entity()));
    }

    /** What the player should know now, renewed once a second. */
    public Array<Notice> notices() {
        return notices;
    }

    /**
     * Writes how somebody is and what they carry. Their work is not written: after {@link #load} they look for some
     * again, and only what they had done of one piece is lost.
     */
    public void save(int colonist, SaveData into) {
        Colonist c = world().get(colonist, Colonist.class);
        into.set("food", c.food).set("rest", c.rest).set("joy", c.joy).set("starving", c.starving)
                .set("skills", c.skills);
        if (c.carried > 0) {
            into.set("kind", c.kind).set("carried", c.carried);
        }
        if (c.state == Colonist.State.SLEEPING || c.state == Colonist.State.RESTING) {
            into.set("state", c.state.name());
        }
    }

    /** Makes somebody new as {@link #save} wrote. Who slept looks for a bed again, and buildings must be there. */
    public void load(int colonist, SaveData from) {
        Colonist c = world().get(colonist, Colonist.class);
        c.food = from.getFloat("food", 1f);
        c.rest = from.getFloat("rest", 1f);
        c.joy = from.getFloat("joy", 1f);
        c.starving = from.getFloat("starving", 0f);
        c.skills = from.getString("skills", "");
        c.kind = from.getString("kind", "");
        c.carried = Math.max(0, from.getInt("carried", 0));
        String state = from.getString("state", "");
        if (state.equals("SLEEPING") || state.equals("RESTING")) {
            c.state = Colonist.State.valueOf(state);
            Vector3 p = world().get(colonist, Transform.class).position;
            c.comfort = find(state.equals("SLEEPING") ? Comfort.Need.REST : Comfort.Need.JOY, p.x, p.z);
            if (c.comfort == World.NONE && c.state == Colonist.State.RESTING) {
                c.state = Colonist.State.IDLE;
            }
        }
    }

    private void dropLoad(int e) {
        Colonist c = world().isAlive(e) ? world().get(e, Colonist.class) : null;
        if (c != null && c.carried > 0) {
            Transform t = world().get(e, Transform.class);
            board.drop(c.kind, c.carried, t.position.x, t.position.y, t.position.z);
            c.carried = 0;
        }
    }

    @Override
    protected void begin() {
        step++;
        choices = 0;
        IntArray all = comforts.entities();
        for (int i = 0; i < all.size; i++) {
            world().get(all.get(i), Comfort.class).used = 0;
        }
        IntArray who = family().entities();
        for (int i = 0; i < who.size; i++) {
            Colonist c = world().get(who.get(i), Colonist.class);
            Comfort used = c.comfort == World.NONE || !world().isAlive(c.comfort) ? null
                    : world().get(c.comfort, Comfort.class);
            if (used != null) {
                used.used++;
            }
        }
    }

    @Override
    protected void process(int e, float delta) {
        Colonist c = world().get(e, Colonist.class);
        Health h = world().get(e, Health.class);
        if (h != null && h.dead) {
            return;
        }
        float hours = clock.running ? clock.minutesPerSecond * delta / 60f : 0f;
        boolean sleeps = c.state == Colonist.State.SLEEPING;
        c.food = Math.max(0f, c.food - foodPerHour * hours * (sleeps ? 0.5f : 1f));
        c.rest = Math.max(0f, c.rest - (sleeps ? 0f : restPerHour * hours));
        c.joy = Math.max(0f, c.joy - (c.state == Colonist.State.RESTING ? 0f : joyPerHour * hours));
        c.starving = c.food <= 0f ? c.starving + hours : 0f;
        world().get(e, Unit.class).pace = c.weak() ? 0.5f : 1f;
        if (c.starving >= leaveAfter) {
            leave(e, c);
            return;
        }
        Transform t = world().get(e, Transform.class);
        float x = t.position.x;
        float z = t.position.z;
        if (c.job != null && c.job.over) {   // withdrawn, or its place is gone
            endJob(e, c);
        }
        if (c.job != null) {
            work(e, c, x, z, delta);
            return;
        }
        if (c.carried > 0) {   // whatever it was for, it goes to a store
            store(e, c, x, z);
            return;
        }
        switch (c.state) {
            case EATING -> eat(e, c, x, z, delta);
            case SLEEPING, RESTING -> comfort(e, c, x, z, hours);
            default -> choose(e, c, x, z, delta);
        }
    }

    private void leave(int e, Colonist c) {
        if (c.job != null) {
            board.free(c.job, false);
        }
        dropLoad(e);
        events.publish(new ColonistLeft(e, world().name(e)));
        world().destroy(e);
    }

    // ------------------------------------------------------------------------------------------------
    // Needs
    // ------------------------------------------------------------------------------------------------

    private void choose(int e, Colonist c, float x, float z, float delta) {
        c.think -= delta;
        c.idle += delta;
        if (c.think > 0f || choices >= CHOICES) {
            return;
        }
        choices++;
        c.step = 0;
        c.worked = 0f;
        if (c.food < hungry && meal() != null && buildings.store(board.team(), meal(), x, z) != World.NONE) {
            c.state = Colonist.State.EATING;
            return;
        }
        float hour = clock.hour();
        boolean night = hour >= bedtime || hour < 5f;
        if (c.rest < tired || night && c.rest < 0.7f) {
            c.state = Colonist.State.SLEEPING;
            c.comfort = find(Comfort.Need.REST, x, z);
            return;
        }
        if (c.joy < bored) {
            c.comfort = find(Comfort.Need.JOY, x, z);
            if (c.comfort != World.NONE) {
                c.state = Colonist.State.RESTING;
                return;
            }
        }
        c.job = board.take(e, c, x, z);
        if (c.job != null) {
            c.idle = 0f;
        } else {
            c.think = 0.5f;
            stop(e, c);
        }
    }

    /** What is eaten next: the best there is. */
    private String meal() {
        String best = null;
        for (int i = 0; i < board.types().resources().size(); i++) {
            String good = board.types().resources().get(i);
            if (board.types().food(good) > 0f && board.stock().get(good) > 0
                    && (best == null || board.types().food(good) > board.types().food(best))) {
                best = good;
            }
        }
        return best;
    }

    private void eat(int e, Colonist c, float x, float z, float delta) {
        c.idle = 0f;
        if (c.step == 0) {
            String meal = meal();
            int store = meal == null ? World.NONE : buildings.store(board.team(), meal, x, z);
            if (store == World.NONE) {
                rest(e, c);
            } else if (reached(e, c, store, x, z) && board.stock().tryPay(Price.of(meal, 1))) {
                c.step = 1;
                c.worked = 0f;
                c.food = Math.min(1f, c.food + board.types().food(meal));
            } else if (moving.failed(e)) {
                rest(e, c);
            }
            return;
        }
        c.worked += delta;
        if (c.worked >= MEAL) {
            c.step = 0;
            if (c.food > 0.75f) {   // else another one
                rest(e, c);
            }
        }
    }

    private int find(Comfort.Need need, float x, float z) {
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        IntArray all = comforts.entities();
        for (int i = 0; i < all.size; i++) {
            int o = all.get(i);
            Comfort f = world().get(o, Comfort.class);
            if (f.need != need || f.used >= f.places || !world().isAlive(o)
                    || world().has(o, Building.class) && !buildings.finished(o)) {
                continue;
            }
            world().transforms().getWorldPosition(o, at);
            float d = (at.x - x) * (at.x - x) + (at.z - z) * (at.z - z);
            if (d < least) {
                least = d;
                best = o;
            }
        }
        if (best != World.NONE) {
            world().get(best, Comfort.class).used++;
        }
        return best;
    }

    private void comfort(int e, Colonist c, float x, float z, float hours) {
        boolean sleeps = c.state == Colonist.State.SLEEPING;
        c.idle = 0f;
        if (c.food <= 0.1f && meal() != null) {
            rest(e, c);
            return;
        }
        float perHour = 0.07f;   // on the ground
        if (c.comfort != World.NONE) {
            if (!world().isAlive(c.comfort) || moving.failed(e)) {
                c.comfort = World.NONE;
                if (!sleeps) {
                    rest(e, c);
                    return;
                }
            } else if (!reached(e, c, c.comfort, x, z)) {
                if (sleeps) {   // not asleep yet
                    c.rest = Math.max(0f, c.rest - restPerHour * hours);
                }
                return;
            } else {
                perHour = world().get(c.comfort, Comfort.class).perHour;
            }
        }
        if (c.comfort == World.NONE) {
            moving.stand(e, Float.NaN, Float.NaN);
            c.walking = true;
        }
        if (sleeps) {
            c.rest = Math.min(1f, c.rest + perHour * hours);
        } else {
            c.joy = Math.min(1f, c.joy + perHour * hours);
        }
        if ((sleeps ? c.rest : c.joy) >= 0.98f) {
            rest(e, c);
        }
    }

    /** Ends what it did for itself. */
    private void rest(int e, Colonist c) {
        c.state = Colonist.State.IDLE;
        c.comfort = World.NONE;
        c.step = 0;
        c.worked = 0f;
        c.think = 0f;
        stop(e, c);
    }

    // ------------------------------------------------------------------------------------------------
    // Work
    // ------------------------------------------------------------------------------------------------

    private float hands(Colonist c, String kind) {
        return hands * c.skill(kind) * (0.7f + 0.5f * c.mood()) * (c.weak() ? 0.5f : 1f);
    }

    private void work(int e, Colonist c, float x, float z, float delta) {
        Job job = c.job;
        int place = job.place.entity(world());
        if (place == World.NONE) {
            endJob(e, c);
            return;
        }
        switch (job.role) {
            case MAKE, POSTED -> {
                if (reached(e, c, place, x, z)) {
                    c.state = Colonist.State.WORKING;
                    c.worked += delta * hands(c, job.kind);
                    if (c.worked >= job.seconds) {
                        finish(e, c);
                    }
                }
            }
            case SITE -> {
                if (buildings.finished(place)) {
                    finish(e, c);
                } else if (reached(e, c, place, x, z)) {
                    c.state = Colonist.State.WORKING;
                    buildings.work(place, delta * hands(c, job.kind));
                    c.worked += delta;
                    if (c.worked >= SHIFT) {   // something else may matter more by now
                        board.free(job, false);
                        endJob(e, c);
                    }
                }
            }
            case NODE -> gather(e, c, job, place, x, z, delta);
            default -> carry(e, c, job, place, x, z);
        }
        if (c.job != null && c.walking && moving.failed(e)) {
            board.free(job, true);
            endJob(e, c);
        }
    }

    private void gather(int e, Colonist c, Job job, int place, float x, float z, float delta) {
        ResourceNode node = world().get(place, ResourceNode.class);
        if (node.left <= 0 || c.carried >= c.most) {
            finish(e, c);   // what it carries goes to a store next
        } else if (reached(e, c, place, x, z)) {
            c.state = Colonist.State.WORKING;
            c.worked += delta * hands(c, job.kind);
            if (c.worked >= 1f) {
                c.worked -= 1f;
                c.kind = node.kind;
                c.carried++;
                node.left--;
                if (node.left <= 0 && node.vanishes) {
                    world().destroy(place);
                }
            }
        }
    }

    private void carry(int e, Colonist c, Job job, int place, float x, float z) {
        if (job.role == Job.Role.BRING) {   // from a store to a workplace
            if (c.carried == 0) {
                int store = buildings.store(board.team(), job.good, x, z);
                int there = Math.min(job.amount, board.stock().get(job.good));
                if (store == World.NONE || there == 0) {
                    board.free(job, true);
                    endJob(e, c);
                } else if (reached(e, c, store, x, z)) {
                    board.stock().tryPay(Price.of(job.good, there));
                    c.kind = job.good;
                    c.carried = there;
                }
            } else {
                c.state = Colonist.State.CARRYING;
                if (reached(e, c, place, x, z)) {
                    Workplace w = world().get(place, Workplace.class);
                    w.coming.getAndIncrement(job.good, 0, -job.amount);
                    w.in.getAndIncrement(job.good, 0, c.carried);
                    c.carried = 0;
                    finish(e, c);
                }
            }
        } else if (reached(e, c, place, x, z)) {   // from a workplace or a heap; the store comes after the job
            c.kind = job.good;
            if (job.role == Job.Role.FETCH) {
                c.carried = board.pickUp(job);
            } else {
                Heap heap = world().get(place, Heap.class);
                c.carried = Math.min(c.most, heap.amount);
                heap.amount -= c.carried;
                if (heap.amount <= 0) {
                    world().destroy(place);
                }
            }
            finish(e, c);
        }
    }

    /** Brings what it carries to the nearest store; without one, or one with room, it puts it down. */
    private void store(int e, Colonist c, float x, float z) {
        int store = buildings.store(board.team(), c.kind, x, z);
        boolean none = store == World.NONE || board.stock().limit(c.kind) <= board.stock().get(c.kind);
        if (none || c.walking && moving.failed(e)) {
            dropLoad(e);
            rest(e, c);
            return;
        }
        c.state = Colonist.State.CARRYING;
        if (reached(e, c, store, x, z)) {
            c.carried -= board.stock().add(c.kind, c.carried);
            if (c.carried == 0) {
                rest(e, c);
            }
        }
    }

    private void finish(int e, Colonist c) {
        board.done(c.job, e);
        endJob(e, c);
    }

    private void endJob(int e, Colonist c) {
        c.job = null;
        rest(e, c);
    }

    /** Walks to a building, or to anything else, and says whether it is there. */
    private boolean reached(int e, Colonist c, int place, float x, float z) {
        world().transforms().getWorldPosition(place, at);
        boolean building = buildings.type(place) != null;
        ResourceNode node = world().get(place, ResourceNode.class);
        float near = (node == null ? 0f : node.radius) + REACH;
        float gap = building ? buildings.gap(place, x, z) - REACH
                : (float) Math.sqrt((at.x - x) * (at.x - x) + (at.z - z) * (at.z - z)) - near;
        c.walking = true;
        boolean behind = c.goal == place && gap < CROWD && moving.arrived(e);   // others stand in front
        c.goal = place;
        world().get(e, Unit.class).aside = gap <= 0f || behind;   // else whoever works in a lane closes it
        if (gap <= 0f || behind) {
            moving.stand(e, at.x, at.z);
            return true;
        }
        if (building && buildings.beside(place, x, z, spot)) {
            moving.walk(e, spot.x, spot.y, 0.4f);
        } else {
            moving.walk(e, at.x, at.z, near - 0.1f);
        }
        if (c.state == Colonist.State.IDLE || c.state == Colonist.State.WORKING) {
            c.state = Colonist.State.WALKING;
        }
        return false;
    }

    private void stop(int e, Colonist c) {
        if (c.walking) {
            c.walking = false;
            c.goal = World.NONE;
            world().get(e, Unit.class).aside = false;
            moving.release(e);
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Notices
    // ------------------------------------------------------------------------------------------------

    @Override
    protected void end() {
        if (step % 60 != 0) {
            return;
        }
        notices.clear();
        IntArray who = family().entities();
        float x = 0f;
        float z = 0f;
        for (int i = 0; i < who.size; i++) {
            int e = who.get(i);
            Colonist c = world().get(e, Colonist.class);
            Transform t = world().get(e, Transform.class);
            x += t.position.x / who.size;
            z += t.position.z / who.size;
            if (c.food < 0.15f && meal() == null) {
                notice(Notice.Kind.HUNGRY, e, t.position);
            }
            if (c.state == Colonist.State.SLEEPING && c.comfort == World.NONE) {
                notice(Notice.Kind.NO_BED, e, t.position);
            }
            if (c.idle > 10f) {
                notice(Notice.Kind.NO_WORK, e, t.position);
            }
        }
        if (who.size > 0 && board.foodLeft() < who.size * foodPerHour * 12f) {
            notices.add(new Notice(Notice.Kind.FOOD_LOW, World.NONE, x, z));
        }
        board.notices(this);
    }

    void notice(Notice.Kind kind, int e, Vector3 where) {
        notices.add(new Notice(kind, e, where.x, where.z));
    }
}
