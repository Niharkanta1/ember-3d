package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Busy;
import dev.ember3d.kit.common.Intent;
import java.util.Objects;

/**
 * Walks every active {@link Walker} to its target at the fixed step (F3-100): finds ways through a {@link NavBackend}
 * and writes the entity's {@code Intent}. Add it after the brains and before the system that moves characters.
 *
 * <pre>{@code
 * world.addSystem(new BrainSystem(world));
 * world.addSystem(new WalkerSystem(world, new GridNavBackend(new PathFinder(grid)), events));
 * world.addSystem(new CharacterControllerSystem(world, events, characters));
 * }</pre>
 *
 * <p>At a jump it asks for one, held as long as it is in the air; the character's {@code Jump} must get high and far
 * enough. Off a drop it walks. At ladders, doors and links of the game's own it stands and sends {@link WalkerAtLink}.
 *
 * <p>Ways are looked for again at most every {@link Walker#replanSeconds} when the target or the ground has changed,
 * and every two seconds otherwise, {@link #plansPerStep} in a step, the longest waiting first.
 */
@PublicApi
public final class WalkerSystem extends EntitySystem {

    /** Points nearer than this are passed, metres; before a link it goes nearer. */
    private static final float PASSED = 0.35f;
    private static final float AT_LINK = 0.2f;
    /** Within this it goes on to the next point already when that can be walked to straight, metres. */
    private static final float LOOK_AHEAD = 1f;
    /** Nearer to the end than this it goes slower, metres. */
    private static final float SLOW = 0.4f;
    private static final float SLOWEST = 0.25f;
    /** It stays arrived while its target is no farther than this beyond the arrival distance, metres. */
    private static final float STAYS = 0.5f;
    /** A target or a link's end above or below by more is on another floor, metres. */
    private static final float SAME_FLOOR = 1.5f;
    private static final float LANDED = 0.7f;
    /** A target that moved less than this has not moved, metres. */
    private static final float MOVED = 0.25f;
    /** One that moved more than this is looked for almost at once, metres and seconds. */
    private static final float MOVED_FAR = 2f;
    private static final float SOON = 0.1f;
    /** Seconds after which a way is looked for again though nothing changed: it may have been pushed off it. */
    private static final float ANYWAY = 2f;
    /** Seconds after which a jump or a drop has failed. */
    private static final float LINK_SECONDS = 3f;
    /** Seconds after which it takes a link from where it is, when it does not get to its start. */
    private static final float APPROACH_SECONDS = 1f;
    /** Seconds after which it presses jump again when it has not left the ground. */
    private static final float PRESS_AGAIN = 0.5f;
    /** Its height changes by less in a step while it stands, metres; for so many steps, as at the top of a jump too. */
    private static final float STILL = 0.004f;
    private static final int STILL_STEPS = 4;
    /** Whether a corner can be left out is asked every so many steps, for all in the same one: a ray makes garbage. */
    private static final int LOOK_STEPS = 6;

    /** The most ways looked for in a step. */
    public int plansPerStep = 4;

    private final NavBackend backend;
    private final EventBus events;
    private Class<?> led;
    /** The walkers that want a way in this step. */
    private final IntArray waiting = new IntArray();
    private int steps;
    private final Vector3 here = new Vector3();
    private final Vector3 there = new Vector3();
    private final Vector3 after = new Vector3();

    /** @param events for {@link WalkerAtLink} */
    public WalkerSystem(World world, NavBackend backend, EventBus events) {
        super(Phase.FIXED, world.family(Walker.class, Transform.class));
        this.backend = Objects.requireNonNull(backend, "backend");
        this.events = Objects.requireNonNull(events, "events");
    }

    /**
     * Leaves the ways of walkers that also have this component to another system, such as kit-nav's crowd: it only takes
     * them over links ({@link Walker#takeLink}). Returns this.
     */
    public WalkerSystem leaveTo(Class<?> component) {
        led = component;
        return this;
    }

    @Override
    protected void process(int entity, float delta) {
        Walker w = world().get(entity, Walker.class);
        Intent in = world().get(entity, Intent.class);
        if (in == null) {
            throw new IllegalStateException("Entity " + entity + " \"" + world().name(entity)
                    + "\" has a Walker but no Intent, so nothing would move it; add one to its prefab");
        }
        if (w.active && w.targetEntity != World.NONE) {
            if (world().isAlive(w.targetEntity)) {
                world().transforms().getWorldPosition(w.targetEntity, w.target);
            } else {
                w.stop();
            }
        }
        if (!w.active) {
            if (w.driven) {
                w.driven = false;
                w.way.clear();
                w.at = WayKind.WALK;
                w.state = Walker.State.IDLE;
                stand(in);
                in.jumpHeld = false;
            }
            return;
        }
        w.driven = true;
        world().transforms().getWorldPosition(entity, here);
        if (w.onLink()) {
            cross(entity, w, in, delta);
            return;
        }
        if (led != null && world().has(entity, led)) {
            return;
        }
        in.jumpHeld = false;
        if (world().has(entity, Busy.class)) {   // it stands on its way; where it looks is up to who holds it
            in.moveX = 0f;
            in.moveZ = 0f;
            w.sincePlan = Float.MAX_VALUE;
            return;
        }
        w.sincePlan += delta;
        float dx = w.target.x - here.x;
        float dz = w.target.z - here.z;
        float away = (float) Math.sqrt(dx * dx + dz * dz);
        boolean floor = Math.abs(w.target.y - here.y) < SAME_FLOOR;
        if (floor && away <= w.arrivalDistance + (w.state == Walker.State.ARRIVED ? STAYS : 0f)) {
            w.state = Walker.State.ARRIVED;
            w.way.clear();
            w.sincePlan = Float.MAX_VALUE;   // off again at once when the target leaves
            stand(in);
            if (w.targetEntity != World.NONE && away > 1e-3f) {
                in.faceX = dx / away;
                in.faceZ = dz / away;
            }
            return;
        }
        if (w.state != Walker.State.NO_WAY) {
            w.state = Walker.State.WALKING;
        }
        if (due(w)) {
            waiting.add(entity);
        }
        walk(entity, w, in, delta);
    }

    private boolean due(Walker w) {
        float moved = w.target.dst2(w.planned);
        return w.sincePlan >= ANYWAY
                || w.sincePlan >= w.replanSeconds && (moved > MOVED * MOVED || w.version != backend.version())
                || w.sincePlan >= SOON && moved > MOVED_FAR * MOVED_FAR;
    }

    /** Looks for the ways waited for longest. */
    @Override
    protected void end() {
        steps++;
        for (int n = 0; n < plansPerStep && waiting.size > 0; n++) {
            int first = 0;
            for (int i = 1; i < waiting.size; i++) {
                if (since(waiting.get(i)) > since(waiting.get(first))) {
                    first = i;
                }
            }
            plan(waiting.removeIndex(first));
        }
        waiting.clear();
    }

    private float since(int entity) {
        return world().get(entity, Walker.class).sincePlan;
    }

    private void plan(int entity) {
        Walker w = world().get(entity, Walker.class);
        world().transforms().getWorldPosition(entity, here);
        w.sincePlan = 0f;
        w.planned.set(w.target);
        w.version = backend.version();
        w.next = 1;
        boolean found = backend.findWay(here, w.target, w.kind, w.way);
        if (found && w.way.partial()) {   // no way if it is as near as it can get already
            w.way.point(w.way.size() - 1, there);
            found = flat(there) > 2f * PASSED || Math.abs(there.y - here.y) > SAME_FLOOR;
        }
        w.state = found ? Walker.State.WALKING : Walker.State.NO_WAY;
        if (!found) {
            w.way.clear();
        }
    }

    /** Metres from here to a point, seen from above. */
    private float flat(Vector3 to) {
        float x = to.x - here.x;
        float z = to.z - here.z;
        return (float) Math.sqrt(x * x + z * z);
    }

    private void walk(int entity, Walker w, Intent in, float delta) {
        Way way = w.way;
        if (way.size() == 0) {
            stand(in);
            return;
        }
        float reach = Math.min(PASSED, w.arrivalDistance);
        for (; w.next < way.size(); w.next++) {
            if (way.kind(w.next) != WayKind.WALK) {
                way.point(w.next - 1, there);
                way.point(w.next, after);
                w.takeLink(way.kind(w.next), way.linkId(w.next), there, after);
                w.next++;
                cross(entity, w, in, delta);
                return;
            }
            way.point(w.next, there);
            float away = flat(there);
            boolean last = w.next == way.size() - 1;
            boolean link = !last && way.kind(w.next + 1) != WayKind.WALK;
            if (away > (last ? reach : link ? AT_LINK : PASSED) && (last || link || away > LOOK_AHEAD
                    || steps % LOOK_STEPS != 0 || !backend.walkableStraight(here, way.point(w.next + 1, after), w.kind))) {
                steer(in, there, away, last || link ? Math.max(SLOWEST, Math.min(1f, away / SLOW)) : 1f, w.speed);
                return;
            }
        }
        // At its end and not arrived: no nearer to the target, or that has moved since.
        way.clear();
        stand(in);
        if (w.planned.dst2(w.target) <= MOVED * MOVED) {
            w.state = Walker.State.NO_WAY;
        }
    }

    private void steer(Intent in, Vector3 to, float away, float part, float speed) {
        in.moveX = away > 1e-4f ? (to.x - here.x) / away * part * speed : 0f;
        in.moveZ = away > 1e-4f ? (to.z - here.z) / away * part * speed : 0f;
        in.faceX = 0f;
        in.faceZ = 0f;
    }

    private static void stand(Intent in) {
        in.moveX = 0f;
        in.moveZ = 0f;
        in.faceX = 0f;
        in.faceZ = 0f;
    }

    // ---- Links ---------------------------------------------------------------------------------------------------

    private void cross(int entity, Walker w, Intent in, float delta) {
        if (w.linkTime == 0f && w.at != WayKind.DROP && w.approach < APPROACH_SECONDS) {
            float off = flat(w.linkStart);
            if (off > AT_LINK) {
                w.approach += delta;
                steer(in, w.linkStart, off, Math.max(SLOWEST, Math.min(1f, off / SLOW)), 1f);
                return;
            }
            w.approach = APPROACH_SECONDS;
        }
        if (w.linkTime == 0f && !w.linkFree) {
            events.queue(new WalkerAtLink(entity, w.at, w.linkId, new Vector3(w.linkStart), new Vector3(w.linkEnd)));
        }
        boolean stands = Math.abs(here.y - w.lastY) < STILL;   // false for NaN
        w.still = stands ? w.still + 1 : 0;
        w.lastY = here.y;
        float away = flat(w.linkEnd);
        if (away < PASSED && Math.abs(here.y - w.linkEnd.y) < LANDED && w.still >= STILL_STEPS) {
            leave(w, in);
            return;
        }
        if (!w.linkFree) {
            stand(in);
            w.linkTime += delta;
            return;
        }
        if (!w.crossing) {   // opened by the game: its time starts now
            w.crossing = true;
            w.linkTime = 0f;
        }
        if (w.at == WayKind.JUMP) {
            boolean ground = Math.abs(here.y - w.linkStart.y) < LANDED && w.still >= STILL_STEPS;
            if (w.linkTime == 0f || ground && w.linkTime >= PRESS_AGAIN && w.linkTime % PRESS_AGAIN < delta) {
                in.jump = true;
            }
            in.jumpHeld = true;
        }
        w.linkTime += delta;
        if (w.linkTime > LINK_SECONDS) {   // fell short, or something is in the way
            leave(w, in);
            w.way.clear();
            w.sincePlan = Float.MAX_VALUE;
            return;
        }
        steer(in, w.linkEnd, away, away < 0.1f ? 0f : Math.max(SLOWEST, Math.min(1f, away / SLOW)), 1f);
    }

    private static void leave(Walker w, Intent in) {
        w.at = WayKind.WALK;
        in.jumpHeld = false;
        stand(in);
    }
}
