package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Sends a character somewhere (F3-100): with an {@code Intent} and a {@link WalkerSystem} it finds its way to
 * {@link #target} and walks it, on a grid or a navmesh.
 *
 * <pre>{@code
 * Walker walker = world.get(guard, Walker.class);
 * walker.goTo(post);          // or walker.follow(player)
 * if (walker.state == Walker.State.ARRIVED) { ... }
 * }</pre>
 *
 * <p>While it is not {@link #active}, something else may write the entity's {@code Intent}. A {@code Swarm} on the same
 * entity must be inactive meanwhile, and its system run before the walkers'.
 */
@PublicApi
public final class Walker {

    public enum State {
        /** It is not sent anywhere. */
        IDLE,
        WALKING,
        /** It stands at its target, and walks on when that moves away. */
        ARRIVED,
        /** It cannot get there, or no nearer, and stands. It looks again now and then. */
        NO_WAY
    }

    /** Whether it is sent somewhere; {@link #goTo}, {@link #follow} and {@link #stop} switch it. */
    public boolean active;
    /** Where to, metres. With a {@link #targetEntity} the system writes where that is. */
    public final Vector3 target = new Vector3();
    /** The entity it follows, or {@link World#NONE}. */
    public int targetEntity = World.NONE;
    /** What it can do: the backend's agent or filter with this number. */
    public int kind;
    /** The share of the character's top speed it walks at, 0 to 1. */
    public float speed = 1f;
    /** It has arrived this near to its target, metres. */
    public float arrivalDistance = 0.6f;
    /** The least seconds between two searches for its way while its target or the ground changes. */
    public float replanSeconds = 0.5f;

    // ---- state, written by the systems ----
    public State state = State.IDLE;
    /** How it goes now: on foot, or over a link. */
    public WayKind at = WayKind.WALK;

    /** Its way, and the point it walks to. */
    final Way way = new Way();
    int next;
    /** Seconds since its way was looked for; endless before the first time. */
    float sincePlan = Float.MAX_VALUE;
    final Vector3 planned = new Vector3();
    int version;
    /** The system steers it, and has to let go of it when it stops. */
    boolean driven;

    final Vector3 linkStart = new Vector3();
    final Vector3 linkEnd = new Vector3();
    int linkId;
    float linkTime;
    /** Seconds it has walked to the link's start. */
    float approach;
    /** It may cross; the time counts from when that began. */
    boolean linkFree;
    boolean crossing;
    float lastY;
    int still;

    /** For {@link Brains}: where its round is, seconds it still rests, and where it wanders. */
    int leg;
    float rest;
    final Vector3 home = new Vector3();

    /** Sends it to a point; may be called every step. */
    public void goTo(Vector3 point) {
        if (!active || targetEntity != World.NONE || !target.equals(point)) {
            begin(World.NONE);
            target.set(point);
        }
    }

    /** Has it follow an entity, until {@link #stop} or the entity is gone; may be called every step. */
    public void follow(int entity) {
        if (!active || targetEntity != entity) {
            begin(entity);
        }
    }

    private void begin(int entity) {
        if (!active) {
            sincePlan = Float.MAX_VALUE;
        }
        active = true;
        targetEntity = entity;
        state = State.WALKING;
    }

    /** Has it stand where it is. */
    public void stop() {
        active = false;
        targetEntity = World.NONE;
        state = State.IDLE;
    }

    /** Whether it is on a link, or waits at one for the game. */
    public boolean onLink() {
        return at != WayKind.WALK;
    }

    /**
     * Opens the ladder, the door or the link of the game's own that it waits at ({@link WalkerAtLink}): it walks
     * straight to the other end. One the game moves there itself walks on without this.
     */
    public void finishLink() {
        linkFree = true;
    }

    /**
     * Has it take a link now, in place of its way: for systems that steer walkers themselves, such as kit-nav's crowd.
     * It is over when {@link #onLink} is false again.
     */
    public void takeLink(WayKind kind, int linkId, Vector3 start, Vector3 end) {
        at = kind;
        this.linkId = linkId;
        linkStart.set(start);
        linkEnd.set(end);
        linkTime = 0f;
        approach = 0f;
        linkFree = kind == WayKind.JUMP || kind == WayKind.DROP;
        crossing = linkFree;
        still = 0;
        lastY = Float.NaN;
    }
}
