package dev.ember3d.kit.cover;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.combat.ShoulderAim;

/**
 * A character that takes cover (F3-162), a component of the player beside a {@code CharacterController};
 * {@link CoverMoverSystem} moves it. {@link #action} takes the cover that one looks at and leaves it again; there it
 * moves along the edge, leans out or rises to shoot, runs on to the next cover and vaults over a low one. With a
 * {@code ShoulderCamera} on the character, the camera goes to the open side. Seconds and metres.
 */
@PublicApi
public final class CoverMover {

    public enum State {
        NONE,
        /** On the last steps to the cover, or round a corner. */
        ENTERING,
        /** Behind it, hidden. */
        IN,
        /** Out at its end or above it, to shoot. */
        LEANING,
        /** On the way to another cover. */
        RUNNING,
        VAULTING
    }

    /** An action in {@code input.json}: pressed it takes cover, runs to the next one it looks at, or leaves. */
    public String action = "cover";
    /** Another one that vaults over low cover; it may be missing. */
    public String vaultAction = "jump";
    /** The 2D axis that moves along the edge. */
    public String moveAxis = "move";
    /** Whether it is in cover only as long as the action is held; else pressing again leaves. */
    public boolean hold;
    /** So far away it takes a cover at once. */
    public float reach = 2.2f;
    /** So far away it runs to one, with the action held for {@link #runAfter}. */
    public float runReach = 12f;
    public float runAfter = 0.25f;
    /** Metres a second: along an edge, on the last steps and round corners, and on the run. */
    public float speed = 2f;
    public float enterSpeed = 5f;
    public float runSpeed = 6f;
    /** Pushing away from the cover for so long leaves it. */
    public float leaveAfter = 0.2f;
    /** Pushing on at an end for so long goes round the corner. */
    public float cornerAfter = 0.25f;
    /** To lean out or to rise. */
    public float leanSeconds = 0.18f;
    /** How far the body goes out past the place where it is hidden, and the angle that it leans at. */
    public float leanOut = 0.28f;
    public float leanDegrees = 22f;
    /** Shots lower than this do nothing to one who leans out of high cover, with {@code HitParts} on it. */
    public float coveredBelow = 0.9f;
    public float vaultSeconds = 0.65f;
    /** The deepest cover that it vaults over. */
    public float vaultDepth = 1.4f;

    // ---- control: read from the axis and actions, or written by the game when they are null ----
    /** Along the edge, from -1 to 1, to the right as one looks at the cover. */
    public float along;
    /** Comes out to aim, by the game. */
    public boolean aiming;
    /** Shoots without looking out, by the game: the weapon alone goes out, see {@link #blind}. */
    public boolean blind;

    // ---- state, written by the system ----
    State state = State.NONE;
    CoverEdge edge;
    /** Metres from the edge's left end. */
    float place;
    /** Of leaning, from 0 to 1. */
    float out;
    /** The end that is leaned out at: -1 left, 1 right, 0 above. */
    int over;
    /** The end that the camera and the weapon are for. */
    int side = 1;
    /** Asked for since the last step. */
    boolean asksEnter;
    boolean asksLeave;
    boolean asksVault;
    boolean asksRun;
    final Vector3 look = new Vector3(0f, 0f, 1f);
    float held;
    boolean heldDone;
    float pushes;
    /** How much the stick pushes away from the cover. */
    float away;
    float corners;
    float misses;
    float moves;
    float time;
    final Vector3 way = new Vector3();
    final Vector3 to = new Vector3();
    /** On the way round an outer corner: first here. */
    boolean turning;
    final Vector3 turn = new Vector3();
    float top;
    /** The press that took this cover is still held: letting go does not leave it. */
    boolean tookNow;

    public State state() {
        return state;
    }

    /** The cover it is at or on its way to, or null. */
    public CoverEdge edge() {
        return state == State.NONE ? null : edge;
    }

    /** It is hidden, or out to shoot, and not on its way. */
    public boolean covered() {
        return state == State.IN || state == State.LEANING;
    }

    /** How far it is out, from 0 to 1. */
    public float out() {
        return out;
    }

    /** The end of the cover that it uses: -1 the left one, 1 the right one. */
    public int side() {
        return side;
    }

    /** Asks to run to the cover in the way of a look, up to {@link #runReach} away. */
    public void runTo(Vector3 look) {
        this.look.set(look);
        asksRun = true;
    }

    /** Asks to vault over the low cover that it is behind. */
    public void vault() {
        asksVault = true;
    }

    /** Sets where the one behind it looks, when the game has no {@link CoverControlsSystem}. */
    public void look(Vector3 look) {
        this.look.set(look);
    }

    /** Leaves the cover in the next step, wherever it is on its way. */
    public void leave() {
        asksLeave = true;
    }

    /**
     * Asks to take the cover in the way of a look, at the next step of the {@link CoverMoverSystem}.
     *
     * @return false if it is in cover already
     */
    public boolean tryEnter(Vector3 look) {
        this.look.set(look);
        asksEnter = state == State.NONE;
        return asksEnter;
    }

    /**
     * Whether a shot may leave now: not while it is on its way, and out of cover only when it is all the way out and
     * the shot does not end in the cover itself.
     *
     * @param aim of this frame; null when the game has none
     */
    public boolean mayFire(ShoulderAim aim) {
        return switch (state) {
            case NONE -> true;
            case LEANING -> out > 0.9f && (aim == null || !own(aim));
            case IN -> blind && (edge.kind == CoverKind.LOW || edge.openTo || edge.openFrom)
                    && (aim == null || !own(aim));
            default -> false;
        };
    }

    /**
     * Where a shot without looking out starts (see {@link #blind}): above low cover, or past the end of high cover.
     *
     * @return false if there is no open end near, or it is not hidden now
     */
    public boolean blindGun(Vector3 out) {
        if (state != State.IN) {
            return false;
        }
        edge.at(place, out);
        if (edge.kind == CoverKind.LOW) {
            out.add(edge.normal.x * -0.15f, 1.35f, edge.normal.z * -0.15f);
            return true;
        }
        boolean right = edge.openTo && edge.length() - place < 0.5f;
        if (!right && !(edge.openFrom && place < 0.5f)) {
            return false;
        }
        out.set(right ? edge.to : edge.from).add(edge.normal.z * (right ? 0.6f : -0.6f), 1.25f,
                edge.normal.x * (right ? -0.6f : 0.6f));
        return true;
    }

    /** The shot would end in the cover, so near that one meant to shoot past it. */
    private boolean own(ShoulderAim aim) {
        return aim.gun.dst(aim.place) < 2f && edge.isOn(aim.place);
    }
}
