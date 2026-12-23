package dev.ember3d.kit.dialogue;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.CameraProbe;
import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Shows the conversations of {@link Talks} (F3-133): takes the camera to the two, looks at whoever speaks, and brings
 * it back to where the game has it. Add it after the game's camera system:
 * <pre>{@code
 * world().addSystem(new TalkCamera(world(), talks, camera, context.time(), probe)
 *         .free(() -> rig.enabled = false, () -> rig.enabled = true));
 * }</pre>
 * The first line is seen from the side, the others past the listener at the speaker, unless the line has a tag, such as
 * {@code #shot:close} ({@link TalkShot}). The camera stays on one side of the two. Where a wall is in the way it comes
 * nearer, or takes the shot with the most room.
 */
@PublicApi
public final class TalkCamera extends EntitySystem {

    private static final Log LOG = Log.get("kit.dialogue");
    private static final TalkShot[] SHOTS = TalkShot.values();

    /** Closer than this together they have no direction to each other, metres. */
    private static final float TOGETHER = 0.1f;
    /** The size of the ball that must have room, metres. */
    private static final float RADIUS = 0.12f;
    /** Who listens is no wall: what is hit so near to them is behind them, metres. */
    private static final float LISTENER = 1f;
    /** With less of its way than this free, a shot gives way to one with more. */
    private static final float ROOM = 0.7f;
    /** How far behind the listener, metres, and how far above their eyes. */
    private static final float BEHIND = 1.5f;
    private static final float ABOVE = 0.12f;
    /** The look at the speaker passes the listener so far beside their middle, metres, until the camera is so far. */
    private static final float BY = 0.75f;
    private static final float MOST_ASIDE = 1.6f;
    /** How far from the speaker's face, metres, and how far beside the listener's look, degrees. */
    private static final float CLOSE = 1.9f;
    private static final float ASIDE = 24f;
    /** So far beside the listener the look at a face must pass, metres. */
    private static final float PAST = 0.8f;
    /** Around both, metres, and how much farther off the wide shot is, and how far down it looks, degrees. */
    private static final float AROUND = 0.7f;
    private static final float WIDER = 1.9f;
    private static final float DOWN = 16f;

    /** Seconds to go to the first shot, back again, and from shot to shot; 0 is a cut. */
    public float inSeconds = 0.6f;
    public float outSeconds = 0.6f;
    public float betweenSeconds;
    /** Up and down, degrees. */
    public float fieldOfView = 40f;
    /** Metres above the feet, for all whose {@link Talker} says nothing else. */
    public float eyeHeight = 1.55f;
    /** Metres that the camera is beside the listener, at least; more when the two stand close together. */
    public float side = 0.8f;
    /** What the camera cannot see through, as layers of the probe. Leave out those of characters. */
    public int probeMask = ~0;

    private final Talks talks;
    private final PerspectiveCamera camera;
    private final Time time;
    private final CameraProbe probe;
    private final Set<String> warned = new HashSet<>();
    private Runnable off = () -> { };
    private Runnable on = () -> { };

    private Talk talk;
    private int line;
    private TalkShot shot = TalkShot.BOTH;
    private int speaker;
    private int listener;
    /** 1 or -1: the side of the line from the actor to the other on which the camera is. */
    private float hand;
    /** On its way back to the game's camera. */
    private boolean leaving;
    private float moved;
    private float moveSeconds;

    /** Where the game has the camera, where a glide began, where it goes, and what was written last. */
    private final Pose game = new Pose();
    private final Pose from = new Pose();
    private final Pose to = new Pose();
    private final Pose shown = new Pose();
    private boolean wrote;

    private final Vector3 seen = new Vector3();
    private final Vector3 near = new Vector3();
    private final Vector3 along = new Vector3();
    private final Vector3 across = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 point = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 look = new Vector3();

    private static final class Pose {
        final Vector3 position = new Vector3();
        final Quaternion rotation = new Quaternion();
        float fieldOfView;

        void set(Pose other) {
            position.set(other.position);
            rotation.set(other.rotation);
            fieldOfView = other.fieldOfView;
        }
    }

    /**
     * @param time for the seconds of a frame, and where moving things are drawn
     * @param probe finds walls; null: the camera looks through everything
     */
    public TalkCamera(World world, Talks talks, PerspectiveCamera camera, Time time, CameraProbe probe) {
        super(Phase.LATE, world.family(Talker.class));
        this.talks = Objects.requireNonNull(talks, "talks");
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.probe = probe;
    }

    /** What switches the game's camera rig off when a conversation begins, and on when it is over. Returns this. */
    public TalkCamera free(Runnable off, Runnable on) {
        this.off = Objects.requireNonNull(off, "off");
        this.on = Objects.requireNonNull(on, "on");
        return this;
    }

    /** The shot that is shown or was shown last. */
    public TalkShot shot() {
        return shot;
    }

    @Override
    protected void process(int entity, float delta) {
        // all work is done once a frame
    }

    @Override
    protected void end() {
        Talk now = talks.current();
        if (now == null && talk == null && !leaving) {
            return;
        }
        if (!wrote || differs()) {   // somebody else moved the camera: the game's rig, or nobody took it yet
            read(game);
        }
        if (now != talk) {
            change(now);
        }
        moved += time.delta();
        if (talk != null) {
            if (talk.lines() != line) {
                line = talk.lines();
                cut();
            }
            if (world().isAlive(speaker) && world().isAlive(listener)) {
                stand();
                place(shot, room(shot));
            }
            write(to);
        } else if (moved >= moveSeconds) {
            leaving = false;
            apply(game);
            wrote = false;
        } else {
            write(game);
        }
    }

    @Override
    protected void removed() {
        if (talk != null) {
            on.run();
        }
        talk = null;
        leaving = false;
        wrote = false;
    }

    private void change(Talk now) {
        if (talk == null) {
            from.set(leaving ? shown : game);
            off.run();
            leaving = false;
            moveSeconds = inSeconds;
        } else {
            from.set(shown);
            if (now == null) {
                on.run();
                leaving = true;
                moveSeconds = outSeconds;
            }
        }
        moved = 0f;
        talk = now;
        if (now != null) {
            line = -1;
            hand = 0f;
        }
    }

    /** Chooses the shot of a new line. */
    private void cut() {
        boolean first = hand == 0f;
        int says = talk.speaking();
        speaker = says == World.NONE ? talk.other() : says;
        listener = speaker == talk.actor() ? talk.other() : talk.actor();
        stand();
        if (first) {
            hand = 1f;
            stand();
            // The side that the game's camera is on, unless there is no room.
            hand = point.set(game.position).sub(seen).dot(across) >= 0f ? 1f : -1f;
            stand();
            float here = room(TalkShot.BOTH);
            if (here < ROOM) {
                hand = -hand;
                stand();
                if (room(TalkShot.BOTH) <= here) {
                    hand = -hand;
                    stand();
                }
            }
        } else if (moved > 0f) {
            from.set(shown);
            moved = 0f;
            moveSeconds = betweenSeconds;
        }
        TalkShot wanted = asked();
        if (wanted == null) {
            wanted = first || says == World.NONE ? TalkShot.BOTH : TalkShot.SHOULDER;
        }
        float most = room(wanted);
        shot = wanted;
        for (int i = 0; i < SHOTS.length && most < ROOM; i++) {
            float free = room(SHOTS[i]);
            if (free > most + 0.05f) {
                most = free;
                shot = SHOTS[i];
            }
        }
    }

    private TalkShot asked() {
        String tag = talk.tag("shot");
        if (tag == null) {
            return null;
        }
        for (TalkShot each : SHOTS) {
            if (each.name().equalsIgnoreCase(tag)) {
                return each;
            }
        }
        if (warned.add(tag)) {
            LOG.warn("The story " + talk.story.name() + " asks for #shot:" + tag + "; there are shoulder, close, both "
                    + "and wide");
        }
        return null;
    }

    // ---- Where the camera stands ----

    /** The eyes of both, the way from the speaker to the listener, and the way across it to the camera's side. */
    private void stand() {
        eyes(speaker, seen);
        eyes(listener, near);
        along.set(near.x - seen.x, 0f, near.z - seen.z);
        if (along.len2() < TOGETHER * TOGETHER) {   // somebody talks to a thing they stand on, say
            Transform own = world().get(speaker, Transform.class);
            along.set(0f, 0f, 1f);
            if (own != null) {
                own.getForward(along);
                along.y = 0f;
            }
            if (along.isZero(1e-3f)) {
                along.set(0f, 0f, 1f);
            }
        }
        along.nor();
        float turn = speaker == talk.actor() ? hand : -hand;
        across.set(-along.z * turn, 0f, along.x * turn);
    }

    private void eyes(int entity, Vector3 out) {
        world().transforms().getInterpolatedWorldPosition(entity, time.alpha(), out);
        Talker talker = world().get(entity, Talker.class);
        out.y += talker != null && talker.eyeHeight > 0f ? talker.eyeHeight : eyeHeight;
    }

    private float halfHeight() {
        return (float) Math.tan(Math.toRadians(MathUtils.clamp(fieldOfView, 5f, 120f)) / 2.0);
    }

    private float halfWidth() {
        return camera.viewportHeight > 0f ? halfHeight() * camera.viewportWidth / camera.viewportHeight : halfHeight();
    }

    /** From the speaker's eyes to the camera, with nothing in the way; into {@link #way}. */
    private void way(TalkShot of) {
        float apart = (float) Math.sqrt(Vector3.dst2(seen.x, 0f, seen.z, near.x, 0f, near.z));
        if (of == TalkShot.SHOULDER) {
            way.set(near).sub(seen).mulAdd(along, BEHIND)
                    .mulAdd(across, Math.max(side,
                            Math.min(MOST_ASIDE, BY * (apart + BEHIND) / Math.max(apart, 0.1f))));
            way.y += ABOVE;
        } else if (of == TalkShot.CLOSE) {
            float angle = Math.max(ASIDE, Math.min(60f, MathUtils.atan2(PAST, Math.max(apart, 0.1f))
                    * MathUtils.radiansToDegrees));
            way.set(along).scl(MathUtils.cosDeg(angle)).mulAdd(across, MathUtils.sinDeg(angle)).scl(CLOSE);
        } else {
            // Both in the middle half of the picture, or with room around them; up and down on a stair too.
            float height = Math.abs(near.y - seen.y);
            float off = Math.max(Math.max(apart / 2f + AROUND, apart * 1.15f) / halfWidth(),
                    Math.max(height * 1.15f, AROUND) / halfHeight());
            way.set(near).sub(seen).scl(0.5f);
            if (of == TalkShot.BOTH) {
                way.mulAdd(across, off);
            } else {
                way.mulAdd(across, off * WIDER * MathUtils.cosDeg(DOWN));
                way.y += off * WIDER * MathUtils.sinDeg(DOWN);
            }
        }
    }

    /** How much of the way to the camera is free, 0 to 1; {@link #way} is it. */
    private float room(TalkShot of) {
        way(of);
        float length = way.len();
        if (probe == null || length < 1e-3f) {
            return 1f;
        }
        look.set(way).scl(1f / length);
        float free = probe.free(seen, look, length, RADIUS, probeMask, speaker);
        if (free < length) {
            point.set(seen).mulAdd(look, free);
            float x = point.x - near.x;
            float z = point.z - near.z;
            if (x * x + z * z < LISTENER * LISTENER) {
                free += probe.free(point, look, length - free, RADIUS, probeMask, listener);
            }
        }
        return Math.min(1f, free / length);
    }

    /** The pose of a shot, on the part of its way that is free, into {@link #to}. */
    private void place(TalkShot of, float free) {
        way(of);
        to.fieldOfView = fieldOfView;
        to.position.set(seen).mulAdd(way, free);
        boolean both = of == TalkShot.BOTH || of == TalkShot.WIDE;
        if (both && free > 0.99f) {
            look.set(near).add(seen).scl(0.5f).sub(to.position);
            turn(look, to.rotation);
            return;
        }
        // At the speaker, a little off the middle on the side they look away from, and above it.
        look.set(seen).sub(to.position);
        turn(look, to.rotation);
        right.set(Vector3.X);
        to.rotation.transform(right);
        up.set(Vector3.Y);
        to.rotation.transform(up);
        float aside = of == TalkShot.CLOSE ? 0.12f : 0.25f;
        float distance = look.len();
        look.mulAdd(right, Math.signum(along.dot(right)) * aside * halfWidth() * distance)
                .mulAdd(up, -0.12f * halfHeight() * distance);
        turn(look, to.rotation);
    }

    private void turn(Vector3 direction, Quaternion out) {
        point.set(direction).nor();
        right.set(point).crs(Vector3.Y);
        if (right.isZero(1e-4f)) {
            right.set(Vector3.X);
        }
        right.nor();
        up.set(right).crs(point);
        out.setFromAxes(right.x, up.x, -point.x, right.y, up.y, -point.y, right.z, up.z, -point.z).nor();
    }

    // ---- The camera ----

    private void read(Pose out) {
        out.position.set(camera.position);
        right.set(camera.direction).crs(camera.up).nor();
        up.set(right).crs(camera.direction).nor();
        point.set(camera.direction).nor();
        out.rotation.setFromAxes(right.x, up.x, -point.x, right.y, up.y, -point.y, right.z, up.z, -point.z).nor();
        out.fieldOfView = camera.fieldOfView;
    }

    private boolean differs() {
        look.set(0f, 0f, -1f);
        shown.rotation.transform(look);
        return !camera.position.epsilonEquals(shown.position, 1e-4f) || !camera.direction.epsilonEquals(look, 1e-4f)
                || Math.abs(camera.fieldOfView - shown.fieldOfView) > 1e-3f;
    }

    /** Shows a pose, or the part of the glide to it that is done. */
    private void write(Pose goal) {
        if (moved < moveSeconds) {
            float t = MathUtils.clamp(moved / moveSeconds, 0f, 1f);
            t = t * t * (3f - 2f * t);
            shown.position.set(from.position).lerp(goal.position, t);
            shown.rotation.set(from.rotation).slerp(goal.rotation, t);
            shown.fieldOfView = MathUtils.lerp(from.fieldOfView, goal.fieldOfView, t);
        } else {
            shown.set(goal);
        }
        apply(shown);
        wrote = true;
    }

    private void apply(Pose pose) {
        camera.position.set(pose.position);
        camera.direction.set(0f, 0f, -1f);
        pose.rotation.transform(camera.direction);
        camera.up.set(0f, 1f, 0f);
        pose.rotation.transform(camera.up);
        camera.fieldOfView = pose.fieldOfView;
        camera.update();
    }
}
